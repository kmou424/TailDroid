package moe.kmou424.taildroid.core

import kotlinx.serialization.SerializationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class TailscaleStatusParserTest {
    @Test
    fun runningParsesTailnetIdentityAndLongCounters() {
        val state = fixture("running")
        val self = requireNotNull(state.self)
        assertEquals("Running", state.backendState)
        assertEquals("example.ts.net", state.magicDnsSuffix)
        assertEquals("example.ts.net", state.tailnet?.name)
        assertEquals(true, state.tailnet?.magicDnsEnabled)
        assertEquals("pixel.example.ts.net.", self.dnsName)
        assertEquals(listOf("100.64.0.1", "fd7a:115c:a1e0::1"), self.ips)
        assertEquals(9_876_543_210L, self.rxBytes)
        assertEquals(12_345L, self.txBytes)
        assertTrue(state.peers.isEmpty())
    }

    @Test
    fun needsLoginWithAuthUrlAndNullNetwork() {
        val state = fixture("needs-login")
        assertEquals("NeedsLogin", state.backendState)
        assertEquals("https://login.tailscale.com/a/example", state.authUrl)
        assertEquals(listOf("You are logged out."), state.health)
        assertNull(state.tailnet)
        assertNull(state.self)
    }

    @Test
    fun stoppedRetainsIdentityWithNullPeerMap() {
        val state = fixture("stopped")
        assertEquals("Stopped", state.backendState)
        assertEquals("self", state.self?.id)
        assertTrue(state.peers.isEmpty())
        assertNull(state.exitNode)
    }

    @Test
    fun exitNodeContainsStableIdAndPrefixes() {
        val exit = requireNotNull(fixture("exitnode").exitNode)
        assertEquals("peer-1", exit.id)
        assertTrue(exit.online)
        assertEquals(listOf("100.64.0.2/32"), exit.ips)
    }

    @Test
    fun peersIncludePathsOnlineFlagsAndRoutes() {
        val peers = fixture("peers").peers.associateBy(Peer::id)
        assertEquals(2, peers.size)
        val gateway = peers.getValue("peer-1")
        assertEquals("linux", gateway.os)
        assertEquals("203.0.113.4:41641", gateway.endpoint)
        assertEquals("sin", gateway.relay)
        assertEquals("100.64.0.2", gateway.target)
        assertTrue(gateway.exitNodeOption)
        assertTrue(gateway.online)
        assertTrue(gateway.active)
        assertEquals(listOf("192.0.2.0/24"), gateway.primaryRoutes)
        assertFalse(peers.getValue("peer-2").online)
    }

    @Test
    fun rejectsNonStatusPayload() {
        assertThrows(SerializationException::class.java) { TailscaleStatusParser.status("""{"error":"unavailable"}""") }
    }

    @Test
    fun extractsAuthUrlFromJsonWithSurroundingOutput() {
        val payload = "Waiting for login\n{\"AuthURL\":\" https://login.tailscale.com/a/example?next=1 \"}\n"
        assertEquals("https://login.tailscale.com/a/example?next=1", TailscaleStatusParser.extractAuthUrl(payload))
    }

    @Test
    fun extractsPlainTextAuthUrlsWithTrailingPunctuation() {
        val tailscale = "To authenticate, visit:\n\n\thttps://login.tailscale.com/a/example\n"
        val headscale = "To authenticate, visit (http://headscale.example:8080/register/key?x=1). \n"
        assertEquals("https://login.tailscale.com/a/example", TailscaleStatusParser.extractAuthUrl(tailscale))
        assertEquals("http://headscale.example:8080/register/key?x=1", TailscaleStatusParser.extractAuthUrl(headscale))
        assertEquals("http://[::1]:8080/register/key", TailscaleStatusParser.extractAuthUrl("http://[::1]:8080/register/key"))
    }

    @Test
    fun rejectsMissingAndInvalidAuthUrls() {
        val invalid =
            listOf(
                "",
                """{"AuthURL":" "}""",
                """{"AuthURL":"https:///register"}""",
                """{"Error":"See https://example.com/docs"}""",
                "{\n\"AuthURL\":\"https://example.com/register\"\n",
                "http://",
                "ftp://headscale.example/register",
                "https://name@headscale.example/register",
                "http://headscale.example:65536/register",
            )
        invalid.forEach { assertNull(it, TailscaleStatusParser.extractAuthUrl(it)) }
    }

    private fun fixture(name: String) = TailscaleStatusParser.status(wireFixture(name))
}

internal fun wireFixture(name: String): String =
    requireNotNull(TailscaleStatusParserTest::class.java.getResourceAsStream("/wire/$name.json")).bufferedReader().use { it.readText() }
