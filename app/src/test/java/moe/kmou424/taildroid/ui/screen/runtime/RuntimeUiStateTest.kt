package moe.kmou424.taildroid.ui.screen.runtime

import moe.kmou424.taildroid.ModuleHealth
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.RuntimeState
import moe.kmou424.taildroid.core.ConfigKey
import moe.kmou424.taildroid.core.ConfigSwitch
import moe.kmou424.taildroid.core.ModuleConfig
import moe.kmou424.taildroid.core.ModuleStatus
import moe.kmou424.taildroid.ui.component.SettingEntry
import moe.kmou424.taildroid.ui.text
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
    fun bothListenDialogsRejectOverlappingNormalizedEndpoints() {
        val config = ModuleConfig(proxyListen = "127.0.0.1:1055", dnsListen = "[::1]:1053")
        val module = ModuleStatus("v1", 1, true, 42, "running", true, "1.104.7", "off", config)
        val proxyDialog = RuntimeUiState(RuntimeState(module = module), dialog = RuntimeDialog.Proxy)
        assertEquals(R.string.proxy_duplicate_listen, proxyDialog.listenError("[::1]:01053"))
        assertNull(proxyDialog.listenError("127.0.0.1:1053"))
        assertNull(proxyDialog.listenError(""))
        assertEquals(R.string.proxy_invalid_listen, proxyDialog.listenError("localhost:1053"))

        val dnsDialog = proxyDialog.copy(dialog = RuntimeDialog.Dns, draft = RuntimeDraft(proxyListen = "127.0.0.1:1054"))
        assertEquals(R.string.proxy_duplicate_listen, dnsDialog.listenError("127.0.0.1:01054"))
        assertNull(dnsDialog.listenError("127.0.0.1:1055"))
        assertNull(dnsDialog.copy(draft = RuntimeDraft(proxyListen = "")).listenError(""))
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
    fun localProxySectionContainsOnlyEditableProxyAndDnsListeners() {
        val edited = mutableListOf<RuntimeDialog>()
        val actions =
            RuntimeActions(
                back = {},
                restart = {},
                config = { _, _ -> },
                check = {},
                refresh = {},
                install = {},
                applyChanges = { _, _, _ -> },
                editListen = { edited += it },
            )
        val state = RuntimeUiState(RuntimeState(), draft = RuntimeDraft(proxyListen = "127.0.0.1:1055", dnsListen = "127.0.0.1:1053"))
        val rows = state.proxies(actions).entries.map { it as SettingEntry.Link }
        assertEquals(listOf(text(R.string.mixed_proxy), text(R.string.magic_dns_forwarder)), rows.map { it.title })
        rows.forEach { it.click() }
        assertEquals(listOf(RuntimeDialog.Proxy, RuntimeDialog.Dns), edited)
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
