package moe.kmou424.taildroid.core

import kotlinx.serialization.json.Json

const val CTL_BIN = "/data/adb/modules/taildroid/bin/taildroid-ctl"
const val TAILSCALE_BIN = "/data/adb/modules/taildroid/bin/tailscale"
const val SOCKET_PATH = "/data/adb/taildroid/run/tailscaled.sock"
const val DEFAULT_TAILDROP_DIR = "/sdcard/Download/Taildrop"

object ShellEscaper {
    fun quote(arg: String): String {
        require('\u0000' !in arg)
        return "'" + arg.replace("'", "'\\''") + "'"
    }

    fun command(vararg args: String): String = args.joinToString(" ", transform = ::quote)
}

data class CommandResult(
    val output: String,
    val error: String,
    val code: Int,
)

class CommandFailure(
    val result: CommandResult,
) : Exception()

fun interface CommandRunner {
    suspend fun execute(command: String): CommandResult
}

enum class OutputStream { Stdout, Stderr }

interface StreamingCommandRunner : CommandRunner {
    suspend fun streamLines(
        command: String,
        onLine: (OutputStream, String) -> Unit,
    ): CommandResult

    suspend fun executeUntil(
        command: String,
        stopOnStdout: (String) -> Boolean,
    ): CommandResult
}

internal suspend fun CommandRunner.run(vararg args: String): String {
    val result = execute(ShellEscaper.command(*args))
    if (result.code != 0) throw CommandFailure(result)
    return result.output
}

internal val WireJson = Json { ignoreUnknownKeys = true }
