package moe.kmou424.taildroid.core

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TaildroidCtlClientTest {
    @Test
    fun writesTheDraftThenRestartsOnlyWhenRunning() =
        runBlocking {
            val changes =
                mapOf(
                    ConfigKey.TUN_MODE to "userspace",
                    ConfigKey.PROXY_LISTEN to "127.0.0.1:1099",
                    ConfigKey.DNS_MODE to "userspace",
                    ConfigKey.DNS_LISTEN to "[::1]:1054",
                )
            val commands = mutableListOf<String>()
            val client =
                TaildroidCtlClient(
                    CommandRunner {
                        commands += it
                        CommandResult("", "", 0)
                    },
                )
            val writes = coreConfigWrites(ModuleConfig(), changes).map { (key, value) -> write(key, value) }
            assertEquals(
                listOf(
                    write(ConfigKey.TUN_MODE, "userspace"),
                    write(ConfigKey.DNS_MODE, "userspace"),
                    write(ConfigKey.PROXY_LISTEN, "127.0.0.1:1099"),
                    write(ConfigKey.DNS_LISTEN, "[::1]:1054"),
                ),
                writes,
            )
            val stopped = TaildroidCtlParser.status(wireFixture("module-stopped"))
            assertEquals(CoreApplyResult.Saved, client.applyCoreSettings(stopped, changes))
            assertEquals(writes, commands)

            commands.clear()
            assertEquals(CoreApplyResult.Saved, client.applyCoreSettings(stopped.copy(daemonRunning = true), changes))
            assertEquals(writes + ShellEscaper.command(CTL_BIN, "restart"), commands)

            commands.clear()
            assertEquals(CoreApplyResult.Saved, client.applyCoreSettings(stopped.copy(daemonRunning = true), emptyMap()))
            assertTrue(commands.isEmpty())
        }

    @Test
    fun restartFailureReportsSavedChangesAndRetriesWithoutRewriting() =
        runBlocking {
            val commands = mutableListOf<String>()
            val restart = ShellEscaper.command(CTL_BIN, "restart")
            var failRestart = true
            val client =
                TaildroidCtlClient(
                    CommandRunner {
                        commands += it
                        if (it == restart && failRestart) CommandResult("", "restart failed", 1) else CommandResult("", "", 0)
                    },
                )
            val running = TaildroidCtlParser.status(wireFixture("module-stopped")).copy(daemonRunning = true)
            val changes = mapOf(ConfigKey.TUN_MODE to "userspace", ConfigKey.DNS_MODE to "userspace")
            val writes = changes.map { (key, value) -> write(key, value) }
            assertEquals(CoreApplyResult.RestartRequired, client.applyCoreSettings(running, changes))
            assertEquals(writes + restart, commands)

            failRestart = false
            client.restartDaemon()
            assertEquals(writes + listOf(restart, restart), commands)
        }

    @Test
    fun writeFailureDoesNotAttemptRestart() =
        runBlocking {
            val commands = mutableListOf<String>()
            val client =
                TaildroidCtlClient(
                    CommandRunner {
                        commands += it
                        CommandResult("", "write failed", 1)
                    },
                )
            val running = TaildroidCtlParser.status(wireFixture("module-stopped")).copy(daemonRunning = true)
            val changes = mapOf(ConfigKey.TUN_MODE to "userspace")
            assertTrue(runCatching { client.applyCoreSettings(running, changes) }.exceptionOrNull() is CommandFailure)
            assertEquals(listOf(write(ConfigKey.TUN_MODE, "userspace")), commands)
        }

    @Test
    fun releasesTheOtherListenerBeforeMovingOrSwappingEndpoints() {
        val proxy = "127.0.0.1:1099"
        val dns = "[::1]:1054"
        val saved = ModuleConfig(proxyListen = proxy, dnsListen = "[0:0:0:0:0:0:0:1]:1054")
        assertEquals(
            listOf(ConfigKey.DNS_LISTEN to "", ConfigKey.PROXY_LISTEN to dns),
            coreConfigWrites(saved, mapOf(ConfigKey.PROXY_LISTEN to dns, ConfigKey.DNS_LISTEN to "")),
        )
        assertEquals(
            listOf(ConfigKey.PROXY_LISTEN to "", ConfigKey.DNS_LISTEN to proxy),
            coreConfigWrites(saved, mapOf(ConfigKey.DNS_LISTEN to proxy, ConfigKey.PROXY_LISTEN to "")),
        )
        assertEquals(
            listOf(ConfigKey.DNS_LISTEN to "", ConfigKey.PROXY_LISTEN to dns, ConfigKey.DNS_LISTEN to proxy),
            coreConfigWrites(saved, mapOf(ConfigKey.PROXY_LISTEN to dns, ConfigKey.DNS_LISTEN to proxy)),
        )
    }

    private fun write(
        key: ConfigKey,
        value: String,
    ) = ShellEscaper.command(CTL_BIN, "config", "set", key.name, value)
}
