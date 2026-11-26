package moe.kmou424.taildroid.core

import android.content.Context
import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import moe.kmou424.taildroid.BuildConfig
import java.util.zip.ZipFile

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

class CancellableRootRunner : CommandRunner {
    override suspend fun execute(command: String): CommandResult =
        withContext(Dispatchers.IO) {
            if (!Shell.getShell().isRoot) throw RootUnavailable()
            val process =
                ProcessBuilder(
                    "su",
                    "-c",
                    ShellEscaper.command("/system/bin/sh", "-c", WRAPPER, "taildrop", "/system/bin/sh", "-c", "exec $command"),
                ).redirectErrorStream(true).start()
            suspendCancellableCoroutine { continuation ->
                continuation.invokeOnCancellation { runCatching { process.outputStream.close() } }
                val result =
                    runCatching {
                        process.outputStream.use {
                            val text = process.inputStream.bufferedReader().use { it.readText() }
                            CommandResult(text, "", process.waitFor())
                        }
                    }
                continuation.resumeWith(result)
            }
        }

    private companion object {
        // EOF on the private control pipe interrupts the CLI without signaling the daemon.
        const val WRAPPER = """exec 3<&0; "${'$'}@" </dev/null & child=${'$'}!;
            (read -r cancel <&3; kill -TERM "${'$'}child" 2>/dev/null) & watcher=${'$'}!;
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
            BuildConfig.ALLOW_SELF_MODULE_INSTALL &&
                ZipFile(source).use {
                    it.getEntry("module.prop") != null &&
                        it.getEntry("META-INF/com/google/android/update-binary") != null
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
}

class ManagerUnavailable : Exception()
