package moe.kmou424.taildroid.core

import android.content.Context
import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import moe.kmou424.taildroid.BuildConfig
import java.io.InputStream
import java.util.concurrent.CountDownLatch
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
                        awaitCommandOutput(process, stopOnStdout)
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

internal fun awaitCommandOutput(
    process: Process,
    stopOnOutput: (String) -> Boolean,
): CommandResult {
    val ready = CountDownLatch(1)
    val lock = Any()
    val out = StringBuilder()
    val err = StringBuilder()
    var openStreams = 2
    var stoppedEarly = false
    var failure: Throwable? = null

    fun watch(
        name: String,
        stream: InputStream,
        buffer: StringBuilder,
    ) = thread(isDaemon = true, name = "taildroid-$name") {
        try {
            stream.bufferedReader().use { reader ->
                while (true) {
                    val line = reader.readLine() ?: break
                    val stop =
                        synchronized(lock) {
                            if (stoppedEarly || failure != null) {
                                true
                            } else {
                                buffer.appendLine(line)
                                // Keep stdout and stderr separate so stderr cannot split a JSON object on stdout.
                                stoppedEarly = stopOnOutput(buffer.toString())
                                if (stoppedEarly) ready.countDown()
                                stoppedEarly
                            }
                        }
                    if (stop) break
                }
            }
        } catch (error: Throwable) {
            synchronized(lock) {
                if (!stoppedEarly && failure == null) failure = error
                ready.countDown()
            }
        } finally {
            synchronized(lock) {
                if (--openStreams == 0) ready.countDown()
            }
        }
    }

    process.outputStream.use {
        watch("stdout", process.inputStream, out)
        watch("stderr", process.errorStream, err)
        ready.await()
    }
    val capture =
        synchronized(lock) {
            failure?.let { throw it }
            CommandResult(out.toString().trimEnd('\r', '\n'), err.toString().trimEnd('\r', '\n'), 0)
        }
    return if (stoppedEarly) capture else capture.copy(code = process.waitFor())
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
