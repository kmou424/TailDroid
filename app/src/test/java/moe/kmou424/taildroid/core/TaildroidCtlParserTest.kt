package moe.kmou424.taildroid.core

import kotlinx.serialization.SerializationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class TaildroidCtlParserTest {
    @Test
    fun stoppedStatusMatchesControlScriptOutput() {
        val status = TaildroidCtlParser.status(wireFixture("module-stopped"))
        assertEquals("0.1.0", status.moduleVersion)
        assertEquals(1, status.moduleVersionCode)
        assertEquals("stopped", status.daemonWanted)
        assertFalse(status.daemonRunning)
        assertFalse(status.socketReady)
        assertNull(status.daemonPid)
        assertEquals("", status.tailscaleVersion)
        assertEquals("off", status.wakeMode)
        assertEquals(ModuleConfig(), status.config)
    }

    @Test
    fun runningStatusCarriesEscapedValuesAndAllConfigKeys() {
        val status =
            TaildroidCtlParser.status(
                """
                {"moduleVersion":"1.2.3","moduleVersionCode":45,"daemonRunning":true,"daemonPid":12345,
                 "daemonWanted":"running","socketReady":true,"tailscaleVersion":"1.104.7","wakeMode":"off",
                 "config":{"AUTO_START":"false","TUN_MODE":"userspace","TUN_NAME":"tail0","PORT":"0",
                 "TAILDROP_DIR":"/sdcard/My \"Files\"","VERBOSE":"2","EXTRA_DAEMON_FLAGS":"--no-logs-no-support","WAKE_MODE":"off"},
                 "unknownFutureField":true}
                """.trimIndent(),
            )
        assertTrue(status.daemonRunning)
        assertTrue(status.socketReady)
        assertEquals(12345, status.daemonPid)
        assertEquals("1.104.7", status.tailscaleVersion)
        assertEquals(
            ModuleConfig(ConfigSwitch.Off, "userspace", "tail0", "0", "/sdcard/My \"Files\"", "2", "--no-logs-no-support", "off"),
            status.config,
        )
    }

    @Test
    fun doctorParsesOrderedChecksAndAllResultKinds() {
        val report = TaildroidCtlParser.doctor(wireFixture("module-doctor"))
        assertEquals(listOf("root", "module", "binary", "tun", "iptables", "socket", "wireguard"), report.checks.map { it.id })
        assertEquals(setOf("pass", "warn", "fail"), report.checks.map { it.status }.toSet())
        assertEquals("LocalAPI socket", report.checks[5].title)
        assertTrue(report.checks[5].detail.endsWith("/run/tailscaled.sock"))
    }

    @Test
    fun netcheckUsesNanosecondsAndOptionalNatFields() {
        val report = TailscaleStatusParser.netcheck(wireFixture("netcheck"))
        assertTrue(report.udp)
        assertTrue(report.ipv4)
        assertFalse(report.ipv6)
        assertEquals("false", report.mappingVaries?.content)
        assertEquals(8, report.preferredDerp)
        assertEquals(11_000_000L, report.regionLatency?.get(8))
        assertEquals(37_000_000L, report.regionLatency?.get(9))
    }

    @Test
    fun missingRequiredFieldsFailClosed() {
        assertThrows(SerializationException::class.java) { TaildroidCtlParser.status("""{"daemonRunning":true}""") }
        assertThrows(SerializationException::class.java) { TaildroidCtlParser.doctor("""{"checks":[{"id":"incomplete"}]}""") }
    }
}
