package moe.kmou424.taildroid.core

import android.content.Context
import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import moe.kmou424.taildroid.BuildConfig
import java.io.InputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.zip.ZipFile
import kotlin.concurrent.thread

class RootUnavailable : Exception()

internal data class AndroidUser(
    val id: Int,
    val name: String,
)

internal data class AndroidPackageUid(
    val packageName: String,
    val uid: Int,
)

private val userInfoPattern = Regex("""UserInfo\{([0-9]+):([^}]*):[0-9a-fA-F]+}""")
private val packageUidPattern = Regex("""package:(\S+)\s+uid:([0-9]+)""")

internal fun parseAndroidUsers(output: String): List<AndroidUser> =
    output
        .lineSequence()
        .mapNotNull { line ->
            val (id, name) = userInfoPattern.find(line)?.destructured ?: return@mapNotNull null
            id.toIntOrNull()?.let { AndroidUser(it, name) }
        }.distinctBy { it.id }
        .toList()

internal fun parseAndroidPackageUids(output: String): List<AndroidPackageUid> =
    output
        .lineSequence()
        .mapNotNull { line ->
            val (packageName, uid) = packageUidPattern.matchEntire(line.trim())?.destructured ?: return@mapNotNull null
            uid.toIntOrNull()?.let { AndroidPackageUid(packageName, it) }
        }.distinctBy { it.packageName }
        .toList()

internal suspend fun CommandRunner.listAndroidPackages(): Map<AndroidUser, List<AndroidPackageUid>>? {
    val users = parseAndroidUsers(run("/system/bin/pm", "list", "users"))
    if (users.isEmpty()) return null
    return users.associateWith {
        parseAndroidPackageUids(run("/system/bin/pm", "list", "packages", "--user", it.id.toString(), "-U"))
    }
}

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
                        val signal = CommandOutputSignal()
                        continuation.invokeOnCancellation { signal.cancel() }
                        awaitCommandOutput(process, signal, stopOnStdout)
                    }
                continuation.resumeWith(result)
            }
        }

    private companion object {
        // EOF on the private control pipe interrupts the CLI without signaling the daemon.
        const val WRAPPER = """exec 3<&0; "${'$'}@" </dev/null & child=${'$'}!;
            (read -r cancel <&3; if kill -TERM "${'$'}child" 2>/dev/null; then
            sleep 0.2; kill -KILL "${'$'}child" 2>/dev/null; fi) >/dev/null 2>&1 & watcher=${'$'}!;
            wait "${'$'}child"; status=${'$'}?; kill "${'$'}watcher" 2>/dev/null; exit "${'$'}status" """
    }
}

internal class CommandOutputSignal {
    val ready = CountDownLatch(1)
    private val cancellation = AtomicBoolean()
    val cancelled get() = cancellation.get()

    fun cancel() {
        cancellation.set(true)
        ready.countDown()
    }
}

internal fun awaitCommandOutput(
    process: Process,
    signal: CommandOutputSignal = CommandOutputSignal(),
    stopOnOutput: (String) -> Boolean,
): CommandResult {
    val readersDone = CountDownLatch(2)
    val lock = Any()
    val out = StringBuilder()
    val err = StringBuilder()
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
                            if (signal.cancelled || stoppedEarly || failure != null) {
                                true
                            } else {
                                buffer.appendLine(line)
                                // Keep stdout and stderr separate so stderr cannot split a JSON object on stdout.
                                stoppedEarly = stopOnOutput(buffer.toString())
                                if (stoppedEarly) signal.ready.countDown()
                                stoppedEarly
                            }
                        }
                    if (stop) break
                }
            }
        } catch (error: Throwable) {
            synchronized(lock) {
                if (!stoppedEarly && failure == null) failure = error
                signal.ready.countDown()
            }
        } finally {
            readersDone.countDown()
            if (readersDone.count == 0L) signal.ready.countDown()
        }
    }

    val capture =
        try {
            watch("stdout", process.inputStream, out)
            watch("stderr", process.errorStream, err)
            signal.ready.await()
            runCatching { process.outputStream.close() }
            val result =
                synchronized(lock) {
                    failure?.let { throw it }
                    CommandResult(out.toString().trimEnd('\r', '\n'), err.toString().trimEnd('\r', '\n'), 1)
                }
            if (!stoppedEarly) {
                while (!signal.cancelled) {
                    if (process.waitFor(100, TimeUnit.MILLISECONDS)) return result.copy(code = process.exitValue())
                }
            }
            result
        } finally {
            if (process.isAlive) stopCommandProcess(process)
            readersDone.await(500, TimeUnit.MILLISECONDS)
        }
    return if (process.isAlive) capture else capture.copy(code = process.exitValue())
}

private fun stopCommandProcess(process: Process) {
    runCatching { process.outputStream.close() }
    if (!process.waitFor(500, TimeUnit.MILLISECONDS)) {
        process.destroyForcibly()
        process.waitFor(500, TimeUnit.MILLISECONDS)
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
