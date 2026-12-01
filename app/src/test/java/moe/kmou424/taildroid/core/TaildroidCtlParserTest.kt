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
        assertFalse(status.taildropAutoReceiveRunning)
        assertNull(status.daemonPid)
        assertEquals("", status.tailscaleVersion)
        assertEquals("off", status.wakeMode)
        assertEquals(DeviceCapabilities(kernelTun = true), status.capabilities)
        assertEquals(ModuleConfig(taildropAutoReceive = ConfigSwitch.On), status.config)
    }

    @Test
    fun runningStatusCarriesEscapedValuesAndAllConfigKeys() {
        val status =
            TaildroidCtlParser.status(
                """
                {"moduleVersion":"1.2.3","moduleVersionCode":45,"daemonRunning":true,"daemonPid":12345,
                 "daemonWanted":"running","socketReady":true,"taildropAutoReceiveRunning":true,"tailscaleVersion":"1.104.7","wakeMode":"off",
                 "splitTunnelActive":true,"capabilities":{"kernelTun":true,"uidSplitTunnel":true,"liveHotReload":true,"ipv6Global":true},
                 "config":{"AUTO_START":"false","TUN_MODE":"userspace","TUN_NAME":"tail0","PORT":"0",
                 "TAILDROP_DIR":"/sdcard/My \"Files\"","TAILDROP_AUTO_RECEIVE":"false","VERBOSE":"2",
                 "EXTRA_DAEMON_FLAGS":"--no-logs-no-support","WAKE_MODE":"off",
                 "APP_SPLIT_MODE":"exclude","APP_SPLIT_PACKAGES":"com.example.app,org.example.other",
                 "PROXY_LISTEN":"127.0.0.1:1055","DNS_MODE":"userspace","DNS_LISTEN":"[::1]:1053"},
                 "unknownFutureField":true}
                """.trimIndent(),
            )
        assertTrue(status.daemonRunning)
        assertTrue(status.socketReady)
        assertTrue(status.taildropAutoReceiveRunning)
        assertTrue(status.splitTunnelActive)
        assertEquals(
            DeviceCapabilities(kernelTun = true, uidSplitTunnel = true, liveHotReload = true, ipv6Global = true),
            status.capabilities,
        )
        assertEquals(12345, status.daemonPid)
        assertEquals("1.104.7", status.tailscaleVersion)
        assertEquals(
            ModuleConfig(
                ConfigSwitch.Off,
                "userspace",
                "tail0",
                "0",
                "/sdcard/My \"Files\"",
                ConfigSwitch.Off,
                "2",
                "--no-logs-no-support",
                appSplitMode = "exclude",
                appSplitPackages = "com.example.app,org.example.other",
                proxyListen = "127.0.0.1:1055",
                dnsListen = "[::1]:1053",
                dnsMode = "userspace",
            ),
            status.config,
        )
    }

    @Test
    fun legacyModuleStatusDefaultsNewFields() {
        val legacy =
            wireFixture("module-stopped")
                .lineSequence()
                .filterNot { "taildropAutoReceiveRunning" in it || "TAILDROP_AUTO_RECEIVE" in it || "\"capabilities\"" in it }
                .joinToString("\n")
        val parsed = TaildroidCtlParser.status(legacy)
        assertFalse(parsed.taildropAutoReceiveRunning)
        assertNull(parsed.config.taildropAutoReceive)
        assertFalse(parsed.splitTunnelActive)
        assertNull(parsed.capabilities)
        assertEquals("off", parsed.config.appSplitMode)
        assertEquals("", parsed.config.appSplitPackages)
        assertEquals("", parsed.config.proxyListen)
        assertEquals("", parsed.config.dnsListen)
        assertEquals("kernel", parsed.config.dnsMode)
    }

    @Test
    fun partialCapabilityReportDefaultsUnsetProbesAndIgnoresUnknownFields() {
        val payload =
            wireFixture("module-stopped").replaceFirst(
                Regex("""("capabilities": )\{[^\n]*\}"""),
                """$1{"ipv6Global":true,"unknownBoolean":true,"unknownObject":{"count":3},"unknownNull":null}""",
            )
        val parsed = TaildroidCtlParser.status(payload)
        assertEquals(DeviceCapabilities(ipv6Global = true), parsed.capabilities)
    }

    @Test
    fun doctorParsesOrderedChecksAndAllResultKinds() {
        val report = TaildroidCtlParser.doctor(wireFixture("module-doctor"))
        assertEquals(listOf("root", "module", "binary", "iptables", "socket"), report.checks.map { it.id })
        assertEquals(setOf("pass", "warn", "fail"), report.checks.map { it.status }.toSet())
        assertEquals("LocalAPI socket", report.checks[4].title)
        assertTrue(report.checks[4].detail.endsWith("/run/tailscaled.sock"))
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
