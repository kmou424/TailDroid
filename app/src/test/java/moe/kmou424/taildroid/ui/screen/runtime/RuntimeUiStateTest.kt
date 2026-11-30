package moe.kmou424.taildroid.ui.screen.runtime

import moe.kmou424.taildroid.ModuleHealth
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.RuntimeState
import moe.kmou424.taildroid.core.ConfigKey
import moe.kmou424.taildroid.core.ConfigSwitch
import moe.kmou424.taildroid.core.ModuleConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RuntimeUiStateTest {
    @Test
    fun listenerAcceptsOnlyOffOrLoopbackWithAValidPort() {
        for (value in listOf("", "127.0.0.1:1", "127.0.0.1:1055", "[::1]:65535")) {
            assertTrue(value, isValidLoopbackListen(value))
        }
        val invalid =
            listOf(
                " ",
                "127.0.0.1:0",
                "127.0.0.1:65536",
                "127.0.0.1:99999999999",
                "127.0.0.1:+1",
                "127.0.0.1:１２",
                "[::1]:",
                "127.0.0.2:1055",
                "0.0.0.0:1055",
                "localhost:1055",
                "::1:1055",
                "[::]:1055",
                " [::1]:1055",
                "[::1]:1055\n",
            )
        invalid.forEach { assertFalse(it, isValidLoopbackListen(it)) }
    }

    @Test
    fun pendingChangesIncludeOnlyDifferingDraftValuesIncludingExplicitDisable() {
        val saved = ModuleConfig(proxyListen = "127.0.0.1:1055")
        val draft = RuntimeDraft(tunMode = "userspace", proxyListen = "", dnsListen = "[::1]:1053")
        assertTrue(pendingRuntimeChanges(saved, RuntimeDraft()).isEmpty())
        assertEquals(
            mapOf(ConfigKey.TUN_MODE to "userspace", ConfigKey.PROXY_LISTEN to "", ConfigKey.DNS_LISTEN to "[::1]:1053"),
            pendingRuntimeChanges(saved, draft),
        )
        val refreshed = saved.copy(autoStart = ConfigSwitch.Off, tunMode = "userspace", dnsListen = "[::1]:1053")
        assertEquals(mapOf(ConfigKey.PROXY_LISTEN to ""), pendingRuntimeChanges(refreshed, draft))
        assertTrue(pendingRuntimeChanges(refreshed.copy(proxyListen = ""), draft).isEmpty())
    }

    @Test
    fun mihomoSnippetIncludesIpv6ProxyDnsAndTailnetRules() {
        val expected =
            """
            proxies:
              - name: Tailscale
                type: socks5
                server: '::1'
                port: 1055
                udp: true
            dns:
              enable: true
              nameserver-policy:
                '+.ts.net': ['127.0.0.1:1053']
            rules:
              - PROCESS-NAME,tailscaled,DIRECT
              - IP-CIDR,100.64.0.0/10,Tailscale,no-resolve
              - IP-CIDR6,fd7a:115c:a1e0::/48,Tailscale,no-resolve
              - DOMAIN-SUFFIX,ts.net,Tailscale
            """.trimIndent()
        assertEquals("$expected\n", mihomoConfigSnippet("[::1]:1055", "127.0.0.1:1053"))
    }

    @Test
    fun mihomoSnippetOmitsDisabledSectionsAndRulesWithNoProxyTarget() {
        val dnsOnly = mihomoConfigSnippet("", "[::1]:1053")
        assertTrue(dnsOnly.contains("'+.ts.net': ['[::1]:1053']"))
        assertFalse(dnsOnly.contains("Tailscale"))
        assertFalse(dnsOnly.contains("proxies:"))
        val proxyOnly = mihomoConfigSnippet("127.0.0.1:1055", "")
        assertTrue(proxyOnly.contains("server: '127.0.0.1'"))
        assertFalse(proxyOnly.contains("dns:"))
    }

    @Test
    fun runtimeOffersInstallOrUpdateOnlyWhenRootHasReadModuleStateAndThePackageIsBundled() {
        for (health in ModuleHealth.entries) {
            val bundled = RuntimeUiState(RuntimeState(health = health, installable = true))
            assertEquals(health in setOf(ModuleHealth.Missing, ModuleHealth.Mismatch), bundled.canInstallModule)
            assertFalse(bundled.copy(runtime = bundled.runtime.copy(installable = false)).canInstallModule)
        }
        val missing = RuntimeUiState(RuntimeState(health = ModuleHealth.Missing, installable = true))
        assertEquals(R.string.install_module, missing.installLabel)
        assertEquals(R.string.update_module, missing.copy(runtime = missing.runtime.copy(health = ModuleHealth.Mismatch)).installLabel)
    }

    @Test
    fun eligibilityLossClearsThePendingConfirmationEvenIfEligibilityReturns() {
        val eligible = RuntimeState(health = ModuleHealth.Missing, installable = true)
        val requested = RuntimeUiState(eligible).retainInstallRequest(ModuleHealth.Missing)
        assertEquals(ModuleHealth.Missing, requested)

        val cleared = RuntimeUiState(eligible.copy(installable = false)).retainInstallRequest(requested)
        assertNull(cleared)
        assertNull(RuntimeUiState(eligible).retainInstallRequest(cleared))
    }

    @Test
    fun missingToMismatchRequiresNewConfirmation() {
        val mismatch = RuntimeUiState(RuntimeState(health = ModuleHealth.Mismatch, installable = true))
        assertNull(mismatch.retainInstallRequest(ModuleHealth.Missing))
        assertEquals(ModuleHealth.Mismatch, mismatch.retainInstallRequest(ModuleHealth.Mismatch))
    }

    @Test
    fun confirmingInstallInvokesTheCallbackOnlyForTheMatchingRequestWhileEligibleAndIdle() {
        var installed = false
        val eligible = RuntimeState(health = ModuleHealth.Missing, installable = true)
        val request = ModuleHealth.Missing
        RuntimeUiState(eligible.copy(health = ModuleHealth.RootDenied)).installIfEligible(request) { installed = true }
        RuntimeUiState(eligible.copy(health = ModuleHealth.Mismatch)).installIfEligible(request) { installed = true }
        RuntimeUiState(eligible.copy(busy = true)).installIfEligible(request) { installed = true }
        RuntimeUiState(eligible).installIfEligible(null) { installed = true }
        assertFalse(installed)
        RuntimeUiState(eligible).installIfEligible(request) { installed = true }
        assertTrue(installed)
    }
}
