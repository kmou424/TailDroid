package moe.kmou424.taildroid.core

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.File

class ShellEscaperTest {
    @Test
    fun quotesEmptyAndSingleQuote() {
        assertEquals("''", ShellEscaper.quote(""))
        assertEquals("'it'\\''s'", ShellEscaper.quote("it's"))
    }

    @Test
    fun posixShellPreservesEveryArgument() {
        val values = listOf("", "two words", "don't", "line one\nline two", "\$(printf unexpected); | &'\"*?", "-x", "中文 ƒ")
        val command = "printf '%s\\000' " + values.joinToString(" ", transform = ShellEscaper::quote)
        val shell = File("/bin/sh").takeIf(File::canExecute)?.path ?: "sh"
        val process = ProcessBuilder(shell, "-c", command).start()
        val output = process.inputStream.bufferedReader().use { it.readText() }
        assertEquals(0, process.waitFor())
        assertEquals(values, output.split('\u0000').dropLast(1))
    }

    @Test
    fun rejectsUnrepresentableArgument() {
        assertThrows(IllegalArgumentException::class.java) { ShellEscaper.quote("a\u0000b") }
    }

    @Test
    fun clientsUseCanonicalExecutablesAndArgumentBoundaries() =
        runBlocking {
            val calls = mutableListOf<String>()
            val runner =
                CommandRunner { command ->
                    calls += command
                    CommandResult("", "", 0)
                }
            val ctl = TaildroidCtlClient(runner)
            val tailscale = TailscaleClient(runner, runner)
            ctl.startDaemon()
            ctl.stopDaemon()
            ctl.restartDaemon()
            ctl.readLogs(LogSource.Service, 250)
            ctl.receiveTaildropOnce()
            ctl.setConfig(ConfigKey.TAILDROP_DIR, "/a b/it's here")
            tailscale.probePeerOnce("peer name")
            tailscale.switchAccount("test';$?")
            tailscale.sendFile("/a b/notes.txt", "100.64.0.1")
            tailscale.setOptions(TailscaleOptions(exitNode = "", allowLanAccess = false, advertiseRoutes = "192.0.2.0/24,2001:db8::/64"))
            val prefix = "'/data/adb/modules/taildroid/bin/tailscale' '--socket=/data/adb/taildroid/run/tailscaled.sock'"
            assertEquals(
                listOf(
                    "'$CTL_BIN' 'start'",
                    "'$CTL_BIN' 'stop'",
                    "'$CTL_BIN' 'restart'",
                    "'$CTL_BIN' 'logs' 'service' '--lines' '250'",
                    "'$CTL_BIN' 'taildrop' 'receive' '--once'",
                    "'$CTL_BIN' 'config' 'set' 'TAILDROP_DIR' '/a b/it'\\''s here'",
                    "$prefix 'ping' '-c' '1' '--timeout=2s' '--until-direct=false' '--' 'peer name'",
                    "$prefix 'switch' '--' 'test'\\'';$?'",
                    "$prefix 'file' 'cp' '--' '/a b/notes.txt' '100.64.0.1:'",
                    "$prefix 'set' '--exit-node=' '--exit-node-allow-lan-access=false' '--advertise-routes=192.0.2.0/24,2001:db8::/64'",
                ),
                calls,
            )
        }
}
