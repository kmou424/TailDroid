package moe.kmou424.taildroid.core

import android.content.Context
import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import moe.kmou424.taildroid.BuildConfig
import java.io.InputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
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

internal const val PER_USER_UID_RANGE = 100_000
internal const val MAX_ANDROID_USER_ID = 42_948
private const val PM_TIMEOUT_MS = 10_000L

private val userInfoPattern = Regex("""UserInfo\{([0-9]+):(.*):[0-9a-fA-F]+\}""")
private val packageUidPattern = Regex("""package:(\S+)\s+uid:([0-9]+)""")

internal fun parseAndroidUsers(output: String): List<AndroidUser> =
    output
        .lineSequence()
        .mapNotNull { line ->
            val (id, name) = userInfoPattern.find(line)?.destructured ?: return@mapNotNull null
            if (id.length > 1 && id.startsWith('0')) return@mapNotNull null
            id.toIntOrNull()?.takeIf { it in 0..MAX_ANDROID_USER_ID }?.let { AndroidUser(it, name) }
        }.distinctBy { it.id }
        .toList()

internal fun parseAndroidPackageUids(
    output: String,
    userId: Int? = null,
): List<AndroidPackageUid> =
    output
        .lineSequence()
        .mapNotNull { line ->
            val (packageName, uidText) = packageUidPattern.matchEntire(line.trim())?.destructured ?: return@mapNotNull null
            val uid = uidText.toIntOrNull() ?: return@mapNotNull null
            if (userId != null && uid / PER_USER_UID_RANGE != userId) return@mapNotNull null
            AndroidPackageUid(packageName, uid)
        }.distinctBy { it.packageName }
        .toList()

internal suspend fun CommandRunner.listAndroidPackages(): Map<AndroidUser, List<AndroidPackageUid>>? {
    val users = parseAndroidUsers(withTimeout(PM_TIMEOUT_MS) { run("/system/bin/pm", "list", "users") })
    if (users.isEmpty()) return null
    val results = linkedMapOf<AndroidUser, List<AndroidPackageUid>>()
    for (user in users) {
        val output =
            runCatching {
                withTimeout(PM_TIMEOUT_MS) { run("/system/bin/pm", "list", "packages", "--user", user.id.toString(), "-U") }
            }.getOrNull() ?: continue
        results[user] = parseAndroidPackageUids(output, user.id)
    }
    if (results.isEmpty() || (users.any { it.id == 0 } && results.keys.none { it.id == 0 })) return null
    return results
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

class CancellableRootRunner internal constructor(
    private val start: (String) -> Process,
) : StreamingCommandRunner {
    constructor() : this({ command ->
        if (!Shell.getShell().isRoot) throw RootUnavailable()
        val wrapper = ShellEscaper.command(*rootWrapperArgs("/system/bin/sh", listOf("/system/bin/setsid"), command))
        ProcessBuilder("su", "-c", wrapper).start()
    })

    override suspend fun execute(command: String): CommandResult = run(command)

    override suspend fun executeUntil(
        command: String,
        stopOnStdout: (String) -> Boolean,
    ): CommandResult = run(command, stopOnOutput = stopOnStdout)

    override suspend fun streamLines(
        command: String,
        onLine: (OutputStream, String) -> Unit,
    ): CommandResult = run(command, onLine = onLine)

    private suspend fun run(
        command: String,
        stopOnOutput: ((String) -> Boolean)? = null,
        onLine: (OutputStream, String) -> Unit = { _, _ -> },
    ): CommandResult =
        withContext(Dispatchers.IO) {
            val signal = CommandOutputSignal()
            val cleanedUp = CompletableDeferred<Unit>()
            val started = AtomicReference<Process?>()
            try {
                suspendCancellableCoroutine { continuation ->
                    continuation.invokeOnCancellation {
                        signal.cancel()
                        started.get()?.let { runCatching { it.outputStream.close() } }
                    }
                    Dispatchers.IO.dispatch(continuation.context) {
                        val result =
                            runCatching {
                                if (signal.cancelled) throw CancellationException()
                                val process = start(command)
                                started.set(process)
                                if (signal.cancelled) {
                                    stopCommandProcess(process)
                                    throw CancellationException()
                                }
                                awaitCommandOutput(process, signal, onLine, stopOnOutput)
                            }
                        cleanedUp.complete(Unit)
                        continuation.resumeWith(result)
                    }
                }
            } finally {
                withContext(NonCancellable) { cleanedUp.await() }
            }
        }
}

internal fun rootWrapperArgs(
    shell: String,
    setsid: List<String>,
    command: String,
): Array<String> = arrayOf(shell, "-c", WRAPPER, "taildroid", *setsid.toTypedArray(), shell, "-c", "exec $command")

// The watcher only signals EOF; the wrapper owns the grace period and reaps both of its children.
private const val WRAPPER = """
    set +m
    exec 3<&0
    cancelled=0
    watcher=
    reap_watcher() {
        kill "${'$'}watcher" 2>/dev/null
        wait "${'$'}watcher" 2>/dev/null
    }
    stop_group() {
        kill -TERM -- "-${'$'}child" 2>/dev/null || {
            [ "${'$'}cancelled" = 1 ] && kill -TERM "${'$'}child" 2>/dev/null
        }
        sleep 0.2
        kill -KILL -- "-${'$'}child" 2>/dev/null || {
            [ "${'$'}cancelled" = 1 ] && kill -KILL "${'$'}child" 2>/dev/null
        }
    }
    cancel_command() {
        trap '' USR1
        reap_watcher
        stop_group
        wait "${'$'}child" 2>/dev/null
        exit 143
    }
    trap 'cancelled=1; [ -z "${'$'}watcher" ] || cancel_command' USR1
    "${'$'}@" 3<&- </dev/null & child=${'$'}!
    (read -r cancel <&3; kill -USR1 "${'$'}${'$'}") </dev/null >/dev/null 2>&1 & watcher=${'$'}!
    [ "${'$'}cancelled" = 0 ] || cancel_command
    wait "${'$'}child"; status=${'$'}?
    reap_watcher
    if kill -0 -- "-${'$'}child" 2>/dev/null; then stop_group; fi
    exit "${'$'}status"
"""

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
    onLine: (OutputStream, String) -> Unit = { _, _ -> },
    stopOnOutput: ((String) -> Boolean)? = null,
): CommandResult {
    val readersDone = CountDownLatch(2)
    val predicateLock = Any()
    val out = StringBuffer()
    val err = StringBuffer()
    val stoppedEarly = AtomicBoolean()
    val failure = AtomicReference<Throwable?>()

    fun watch(
        source: OutputStream,
        stream: InputStream,
        buffer: StringBuffer,
    ) = thread(isDaemon = true, name = "taildroid-${source.name}") {
        try {
            stream.bufferedReader().use { reader ->
                while (!signal.cancelled && !stoppedEarly.get() && failure.get() == null) {
                    val line = reader.readLine() ?: break
                    if (signal.cancelled || stoppedEarly.get() || failure.get() != null) break
                    buffer.append(line).append('\n')
                    onLine(source, line)
                    if (stopOnOutput != null) {
                        synchronized(predicateLock) {
                            if (!stoppedEarly.get() && stopOnOutput(buffer.toString())) {
                                stoppedEarly.set(true)
                                signal.ready.countDown()
                            }
                        }
                    }
                }
            }
        } catch (error: Throwable) {
            if (!stoppedEarly.get() && !signal.cancelled) failure.compareAndSet(null, error)
            signal.ready.countDown()
        } finally {
            readersDone.countDown()
            if (readersDone.count == 0L) signal.ready.countDown()
        }
    }

    try {
        watch(OutputStream.Stdout, process.inputStream, out)
        watch(OutputStream.Stderr, process.errorStream, err)
        signal.ready.await()
        while (!signal.cancelled && !stoppedEarly.get() && failure.get() == null) {
            if (process.waitFor(100, TimeUnit.MILLISECONDS)) break
        }
    } finally {
        stopCommandProcess(process)
        readersDone.await(500, TimeUnit.MILLISECONDS)
    }
    failure.get()?.let { throw it }
    val code = if (process.isAlive) 1 else process.exitValue()
    return CommandResult(out.toString().trimEnd('\r', '\n'), err.toString().trimEnd('\r', '\n'), code)
}

private fun stopCommandProcess(process: Process) {
    runCatching { process.outputStream.close() }
    if (!process.waitFor(1_000, TimeUnit.MILLISECONDS)) {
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

    suspend fun install(
        installed: ModuleStatus?,
        allowStagedReplace: Boolean = false,
    ): String {
        check(available())
        check(installed?.moduleVersionCode != BuildConfig.MODULE_VERSION_CODE || allowStagedReplace)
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
