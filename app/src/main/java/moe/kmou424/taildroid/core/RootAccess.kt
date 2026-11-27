package moe.kmou424.taildroid.core

import android.content.Context
import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import moe.kmou424.taildroid.BuildConfig
import java.util.concurrent.atomic.AtomicReference
import java.util.zip.ZipFile
import kotlin.concurrent.thread

class RootUnavailable : Exception()

class LibsuRunner : CommandRunner {
    override suspend fun execute(command: String): CommandResult =
        withContext(Dispatchers.IO) {
            val shell = Shell.getShell()
            if (!shell.isRoot) throw RootUnavailable()
            val out = mutableListOf<String>()
            val err = mutableListOf<String>()
            val result =
                shell
                    .newJob()
                    .add(command)
                    .to(out, err)
                    .exec()
            CommandResult(out.joinToString("\n"), err.joinToString("\n"), result.code)
        }
}

class CancellableRootRunner : StreamingCommandRunner {
    override suspend fun execute(command: String): CommandResult = executeUntil(command) { false }

    override suspend fun executeUntil(
        command: String,
        stopOnStdout: (String) -> Boolean,
    ): CommandResult =
        suspendCancellableCoroutine { continuation ->
            // The caller can resume on cancellation even if the root process stops responding.
            Dispatchers.IO.dispatch(continuation.context) {
                if (!continuation.isActive) return@dispatch
                val result =
                    runCatching {
                        if (!Shell.getShell().isRoot) throw RootUnavailable()
                        if (!continuation.isActive) return@dispatch
                        val process =
                            ProcessBuilder(
                                "su",
                                "-c",
                                ShellEscaper.command("/system/bin/sh", "-c", WRAPPER, "taildrop", "/system/bin/sh", "-c", "exec $command"),
                            ).start()
                        continuation.invokeOnCancellation { runCatching { process.outputStream.close() } }
                        val errRef = AtomicReference("")
                        val errThread =
                            thread(isDaemon = true, name = "taildroid-stderr") {
                                errRef.set(
                                    runCatching {
                                        process.errorStream.bufferedReader().use { it.readText().trimEnd('\r', '\n') }
                                    }.getOrDefault(""),
                                )
                            }
                        val outBuilder = StringBuilder()
                        var stoppedEarly = false
                        process.outputStream.use { control ->
                            process.inputStream.bufferedReader().use { reader ->
                                while (true) {
                                    val line = reader.readLine() ?: break
                                    if (outBuilder.isNotEmpty()) outBuilder.append('\n')
                                    outBuilder.append(line)
                                    if (stopOnStdout(outBuilder.toString())) {
                                        stoppedEarly = true
                                        runCatching { control.close() }
                                        break
                                    }
                                }
                            }
                        }
                        val exitCode = process.waitFor()
                        errThread.join(2_000)
                        CommandResult(outBuilder.toString(), errRef.get(), if (stoppedEarly) 0 else exitCode)
                    }
                continuation.resumeWith(result)
            }
        }

    private companion object {
        // EOF on the private control pipe interrupts the CLI without signaling the daemon.
        const val WRAPPER = """exec 3<&0; "${'$'}@" </dev/null & child=${'$'}!;
            (read -r cancel <&3; if kill -TERM "${'$'}child" 2>/dev/null; then
                sleep 1; kill -KILL "${'$'}child" 2>/dev/null; fi) & watcher=${'$'}!;
            wait "${'$'}child"; status=${'$'}?; kill "${'$'}watcher" 2>/dev/null; exit "${'$'}status" """
    }
}

class ModuleSelfInstaller(
    context: Context,
    private val runner: CommandRunner,
) {
    private val source = context.applicationInfo.sourceDir

    suspend fun available(): Boolean =
        withContext(Dispatchers.IO) {
            synchronized(availability) {
                availability.getOrPut(source) {
                    BuildConfig.ALLOW_SELF_MODULE_INSTALL &&
                        runCatching {
                            ZipFile(source).use {
                                it.getEntry("module.prop") != null &&
                                    it.getEntry("META-INF/com/google/android/update-binary") != null
                            }
                        }.getOrDefault(false)
                }
            }
        }

    suspend fun install(installed: ModuleStatus?): String {
        check(available())
        check(installed?.moduleVersionCode != BuildConfig.VERSION_CODE)
        val manager =
            managers.firstOrNull { (path, _) ->
                runner.execute(ShellEscaper.command("/system/bin/test", "-x", path)).code == 0
            } ?: throw ManagerUnavailable()
        return runner.run(manager.first, *manager.second.toTypedArray(), source)
    }

    private val managers =
        listOf(
            "/data/adb/ksud" to listOf("module", "install"),
            "/data/adb/ap/bin/apd" to listOf("module", "install"),
            "/data/adb/apd" to listOf("module", "install"),
            "/data/adb/magisk/magisk" to listOf("--install-module"),
            "/system/bin/magisk" to listOf("--install-module"),
            "/sbin/magisk" to listOf("--install-module"),
            "/debug_ramdisk/magisk" to listOf("--install-module"),
        )

    private companion object {
        val availability = mutableMapOf<String, Boolean>()
    }
}

class ManagerUnavailable : Exception()
