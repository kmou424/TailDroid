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
    fun statusReadsHaveNodeKeyEvenWithoutCachedIdentity() {
        assertTrue(TailscaleStatusParser.status("""{"BackendState":"Stopped","HaveNodeKey":true}""").haveNodeKey)
        assertFalse(TailscaleStatusParser.status("""{"BackendState":"Stopped"}""").haveNodeKey)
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
        assertEquals(
            "http://[::1]:8080/register/key",
            TailscaleStatusParser.extractAuthUrl("Log in at: http://[::1]:8080/register/key"),
        )
    }

    @Test
    fun acceptsMachineApprovalPrompts() {
        val url = "https://headscale.example/admin/machines"
        val prompts =
            listOf(
                "To approve your machine, visit (as admin):\n\n\t",
                "Machine approval required:\n",
                "Open the admin console: ",
            )
        for (prompt in prompts) {
            assertEquals(url, TailscaleStatusParser.extractAuthUrl("$prompt$url"))
        }
        assertEquals(url, TailscaleStatusParser.extractAuthUrl("Visit $url"))
    }

    @Test
    fun ignoresDiagnosticUrlsAndDoesNotSkipInterveningOutput() {
        val docsUrl = "https://tailscale.com/kb/1234"
        val authUrl = "https://login.example/a/token"
        for (payload in listOf(
            docsUrl,
            "Warning: visit $docsUrl",
            "Health check failed:\n$docsUrl",
            "Read about machine approval: $docsUrl",
            "Warning: cannot open admin console: https://headscale.example/admin/machines",
            "To authenticate, visit:\nWarning: backend unavailable\n$docsUrl",
            "To authenticate, visit:\n{\"Health\":\"warning\"}\n$docsUrl",
        )) {
            assertNull(payload, TailscaleStatusParser.extractAuthUrl(payload))
        }
        assertEquals(authUrl, TailscaleStatusParser.extractAuthUrl("Learn more at $docsUrl\nTo authenticate, visit:\n\n$authUrl"))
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
                "Log in at: http://",
                "Log in at: ftp://headscale.example/register",
                "Log in at: https://name@headscale.example/register",
                "Log in at: http://headscale.example:65536/register",
            )
        invalid.forEach { assertNull(it, TailscaleStatusParser.extractAuthUrl(it)) }
    }

    @Test
    fun validatesControlServerPortsWithoutAndroidUriParsing() {
        assertTrue(TailscaleStatusParser.isValidWebUrl("https://headscale.example"))
        assertTrue(TailscaleStatusParser.isValidWebUrl("https://headscale.example:65535"))
        assertFalse(TailscaleStatusParser.isValidWebUrl("https://headscale.example:65536"))
        assertFalse(TailscaleStatusParser.isValidWebUrl("https://headscale.example:0"))
        assertFalse(TailscaleStatusParser.isValidWebUrl("https://user@headscale.example:443"))
    }

    @Test
    fun decodesTheConfiguredExitNodeIpFromPreferences() {
        val preferences = WireJson.decodeFromString<TailscalePreferences>("""{"ExitNodeIP":"100.64.0.2"}""")
        assertEquals("100.64.0.2", preferences.exitNodeIp)
    }

    private fun fixture(name: String) = TailscaleStatusParser.status(wireFixture(name))
}

internal fun wireFixture(name: String): String =
    requireNotNull(TailscaleStatusParserTest::class.java.getResourceAsStream("/wire/$name.json")).bufferedReader().use { it.readText() }
