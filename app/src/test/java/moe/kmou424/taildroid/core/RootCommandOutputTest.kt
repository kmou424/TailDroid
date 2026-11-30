package moe.kmou424.taildroid.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.TimeUnit

class RootCommandOutputTest {
    @Test(timeout = 5_000)
    fun stderrPromptClosesControlWhileStdoutIsStillOpen() {
        val url = "https://login.example/a/example"
        val script = "printf 'To authenticate, visit:\\n\\n\\t%s\\n' '$url' >&2; read -r control; exit 7"
        val process = ProcessBuilder("sh", "-c", script).start()
        try {
            val result = awaitCommandOutput(process) { TailscaleStatusParser.extractAuthUrl(it) != null }
            assertEquals(CommandResult("", "To authenticate, visit:\n\n\t$url", 0), result)
            assertTrue(process.waitFor(1, TimeUnit.SECONDS))
            assertEquals(7, process.exitValue())
        } finally {
            process.destroyForcibly()
        }
    }

    @Test(timeout = 5_000)
    fun normalExitPreservesBothStreamsAndActualExitCode() {
        val process = ProcessBuilder("sh", "-c", "printf '\\nfirst\\nlast\\n'; printf 'warning\\n' >&2; exit 7").start()
        try {
            assertEquals(CommandResult("\nfirst\nlast", "warning", 7), awaitCommandOutput(process) { false })
        } finally {
            process.destroyForcibly()
        }
    }
}
