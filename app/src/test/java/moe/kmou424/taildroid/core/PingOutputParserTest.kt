package moe.kmou424.taildroid.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PingOutputParserTest {
    @Test
    fun identifiesIpv4Ipv6DerpPeerRelayAndProtocolFallback() {
        val cases =
            mapOf(
                "192.0.2.1:41641" to PingPath.Direct,
                "[2001:db8::1]:41641" to PingPath.Direct,
                "DERP(hkg)" to PingPath.Derp,
                "peer-relay(100.64.0.4:40000 vni:0)" to PingPath.PeerRelay,
                "TSMP" to PingPath.Unknown,
                "ICMP" to PingPath.Unknown,
                "hostname:41641" to PingPath.Unknown,
                "999.0.2.1:41641" to PingPath.Unknown,
                "[invalid]:41641" to PingPath.Unknown,
            )
        for ((via, path) in cases) {
            assertEquals(PingSample(7, 17.0, path, via), PingOutputParser.parseLine("pong from peer (fd7a::2, 41000) via $via in 17ms", 7))
        }
    }

    @Test
    fun parsesGoDurationsWithoutLosingZeroOrFractionalMilliseconds() {
        val cases =
            mapOf(
                "0s" to 0.0,
                "1ms" to 1.0,
                "1.234s" to 1_234.0,
                "1m2.003s" to 62_003.0,
                "1h0m1s" to 3_601_000.0,
                "500µs" to 0.5,
                "500us" to 0.5,
                "500ns" to 0.0005,
            )
        for ((duration, ms) in cases) {
            assertEquals(PingSample(1, ms, PingPath.Derp, "DERP(sfo)"), PingOutputParser.parseLine(pong(duration), 1))
        }
        for (invalid in listOf("5", "1msgarbage", "1.2.3s")) assertNull(PingOutputParser.parseLine(pong(invalid), 1))
    }

    @Test
    fun recognizesTimeoutAndIgnoresLocalAddressesAndNoise() {
        val timeout = PingSample(2, null, PingPath.Unknown, "", timedOut = true)
        assertEquals(timeout, PingOutputParser.parseLine("""ping "fd7a::2" timed out""", 2))
        assertNull(PingOutputParser.parseLine("100.64.0.2 is local Tailscale IP", 1))
        assertNull(PingOutputParser.parseLine("Warning: a message", 1))
    }

    @Test
    fun detectsFatalLinesButNotNoReplyOrPerProbeTimeouts() {
        val fatal =
            listOf(
                "no matching peer",
                "Tailscale is stopped.",
                "local tailscaled stopped",
                "Error: unknown peer",
                "peer's node key has expired",
            )
        for (line in fatal) {
            assertTrue(line, PingOutputParser.isFatalLine(line))
        }
        val nonfatal = listOf("no reply", """ping "fd7a::2" timed out""", pong("1ms"))
        for (line in nonfatal) {
            assertFalse(line, PingOutputParser.isFatalLine(line))
        }
    }

    private fun pong(duration: String) = "pong from peer (100.64.0.2) via DERP(sfo) in $duration"
}
