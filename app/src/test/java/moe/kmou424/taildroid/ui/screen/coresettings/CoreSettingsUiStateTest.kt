package moe.kmou424.taildroid.ui.screen.coresettings

import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.RuntimeState
import moe.kmou424.taildroid.core.ConfigKey
import moe.kmou424.taildroid.core.ConfigSwitch
import moe.kmou424.taildroid.core.ModuleConfig
import moe.kmou424.taildroid.core.ModuleStatus
import moe.kmou424.taildroid.core.TailscaleOptions
import moe.kmou424.taildroid.core.TailscalePreferences
import moe.kmou424.taildroid.core.loopbackListenersOverlap
import moe.kmou424.taildroid.core.normalizeLoopbackListen
import moe.kmou424.taildroid.ui.component.SettingEntry
import moe.kmou424.taildroid.ui.text
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CoreSettingsUiStateTest {
    private val actions = CoreSettingsActions({}, {}, {}, { _, _ -> }, {})

    @Test
    fun tracksExactlyFourRestartSettingsAndDropsFieldsMatchingTheSnapshot() {
        val saved = ModuleConfig(proxyListen = "127.0.0.1:1099")
        val original = state(saved)
        val changes =
            mapOf(
                ConfigKey.TUN_MODE to "userspace",
                ConfigKey.PROXY_LISTEN to "",
                ConfigKey.DNS_MODE to "userspace",
                ConfigKey.DNS_LISTEN to "[::1]:1054",
            )
        assertFalse(original.dirty)
        val edited = original.copy(overrides = changes + (ConfigKey.AUTO_START to "false"))
        assertTrue(edited.dirty)
        assertEquals(changes, edited.pendingChanges)
        val refreshed = saved.copy(autoStart = ConfigSwitch.Off, tunMode = "userspace", dnsMode = "userspace", dnsListen = "[::1]:1054")
        assertEquals(mapOf(ConfigKey.PROXY_LISTEN to ""), state(refreshed).copy(overrides = changes).pendingChanges)
        assertFalse(state(refreshed.copy(proxyListen = "")).copy(overrides = changes).dirty)
    }

    @Test
    fun missingSnapshotPreservesDraftAgainstTheLastKnownConfigAndDisablesEditors() {
        val saved = ModuleConfig(proxyListen = "[::1]:1099", dnsMode = "userspace", dnsListen = "[::1]:1054")
        val changes = mapOf(ConfigKey.DNS_LISTEN to "")
        val edited = state(saved, acceptDns = true).copy(overrides = changes, draftBaseline = saved)
        assertTrue(edited.isDialogAvailable(CoreSettingsDialog.Dns))
        assertTrue(edited.isDialogAvailable(CoreSettingsDialog.Proxy))
        val dnsOff = edited.copy(runtime = edited.runtime.copy(preferences = TailscalePreferences(acceptDns = false)))
        assertFalse(dnsOff.canStage(ConfigKey.DNS_MODE))
        assertFalse(dnsOff.isDialogAvailable(CoreSettingsDialog.Dns))
        assertTrue(dnsOff.isDialogAvailable(CoreSettingsDialog.Proxy))
        val unavailable = edited.copy(runtime = edited.runtime.copy(module = null))
        assertTrue(unavailable.dirty)
        assertEquals(changes, unavailable.pendingChanges)
        assertEquals("[::1]:1099", unavailable.draft.proxyListen)
        assertFalse(unavailable.canSave)
        assertFalse(unavailable.isDialogAvailable(CoreSettingsDialog.Dns))
        assertFalse(unavailable.isDialogAvailable(CoreSettingsDialog.Proxy))
    }

    @Test
    fun showsRestartWarningWithNoRemainingDraftAndClearsOnlyWithTheRuntimeFlag() {
        var restarts = 0
        val callbacks = actions.copy(restart = { restarts++ })
        val saved = state()
        val waiting = saved.copy(runtime = saved.runtime.copy(coreRestartRequired = true))
        assertFalse(waiting.dirty)
        assertTrue(waiting.canRetryRestart)
        val warning = waiting.warnings(callbacks).single()
        assertEquals(R.string.core_restart_required, warning.title)
        warning.onClick()
        assertEquals(1, restarts)
        val unavailable = waiting.copy(runtime = waiting.runtime.copy(module = null))
        assertTrue(unavailable.canRetryRestart)
        assertFalse(unavailable.copy(runtime = unavailable.runtime.copy(busy = true)).canRetryRestart)
        assertEquals(R.string.core_restart_required, unavailable.warnings(callbacks).single().title)
        assertTrue(saved.warnings(callbacks).isEmpty())
    }

    @Test
    fun startupAndMagicDnsUseLiveActionsWithoutCreatingDraftChanges() {
        val options = mutableListOf<TailscaleOptions>()
        val startup = mutableListOf<Boolean>()
        val callbacks = actions.copy(setAutoStart = { startup += it }, options = { options += it })
        val state = state(acceptDns = true)
        val sections = state.sections(callbacks)
        val titles = listOf(R.string.startup_section, R.string.tailnet_section, R.string.magic_dns).map { text(it) }
        assertEquals(titles, sections.map { it.title })
        val autoStart = sections.first().entries.single() as SettingEntry.Toggle
        val magicDns = sections.last().entries.first() as SettingEntry.Toggle
        for (toggle in listOf(autoStart, magicDns)) {
            assertTrue(toggle.checked)
            assertTrue(toggle.enabled)
            assertNull(toggle.summary)
            toggle.change(false)
        }
        assertEquals(listOf(false), startup)
        assertEquals(listOf(TailscaleOptions(acceptDns = false)), options)
        assertFalse(state.dirty)
    }

    @Test
    fun magicDnsOffOrUnloadedDisablesModeAndForwarderWithoutLosingDraftValues() {
        for (acceptDns in listOf(false, null)) {
            val address = "[::1]:1054"
            val state =
                state(acceptDns = acceptDns).copy(
                    overrides = mapOf(ConfigKey.DNS_MODE to "userspace", ConfigKey.DNS_LISTEN to address),
                )
            assertEquals("userspace", state.draft.dnsMode)
            assertEquals(address, state.draft.dnsListen)
            val (toggle, choice, link) = state.sections(actions).last().entries
            assertEquals(acceptDns != null, (toggle as SettingEntry.Toggle).enabled)
            assertFalse(toggle.checked)
            assertFalse((choice as SettingEntry.Choice).enabled)
            assertEquals(1, choice.selected)
            assertNull(choice.summary)
            assertFalse((link as SettingEntry.Link).enabled)
            assertEquals(text(address), link.value)
            assertTrue(link.monospace)
            assertFalse(state.canEditListen(CoreSettingsDialog.Dns))
        }
    }

    @Test
    fun userspaceTailnetLocksMagicDnsToUserspaceWithoutStagingADnsModeChange() {
        val state = state(acceptDns = true).copy(overrides = mapOf(ConfigKey.TUN_MODE to "userspace"))
        val (_, choice, link) = state.sections(actions).last().entries
        assertFalse((choice as SettingEntry.Choice).enabled)
        assertEquals(1, choice.selected)
        assertEquals(text(R.string.magic_dns_requires_tun), choice.summary)
        assertTrue((link as SettingEntry.Link).enabled)
        assertEquals(text(R.string.proxy_off), link.value)
        assertFalse(link.monospace)
        assertEquals("userspace", state.draft.effectiveDnsMode)
        assertEquals("kernel", state.draft.dnsMode)
        assertEquals(setOf(ConfigKey.TUN_MODE), state.pendingChanges.keys)
    }

    @Test
    fun tunAllowsMagicDnsModeEditingAndOnlyUserspaceModeEnablesTheForwarder() {
        val saved = state(ModuleConfig(dnsListen = "127.0.0.1:1054"), acceptDns = true)
        val staged = mutableMapOf<ConfigKey, String>()
        val callbacks = actions.copy(stage = { key, value -> staged[key] = value })
        val (_, kernelChoice, kernelLink) = saved.sections(callbacks).last().entries
        assertTrue((kernelChoice as SettingEntry.Choice).enabled)
        assertEquals(0, kernelChoice.selected)
        assertNull(kernelChoice.summary)
        assertFalse((kernelLink as SettingEntry.Link).enabled)
        assertEquals(text("127.0.0.1:1054"), kernelLink.value)
        kernelChoice.select(1)
        val draft = saved.copy(overrides = staged)
        assertEquals(mapOf(ConfigKey.DNS_MODE to "userspace"), draft.pendingChanges)
        assertTrue(draft.canEditListen(CoreSettingsDialog.Dns))
        assertEquals("userspace", draft.draft.effectiveDnsMode)
    }

    @Test
    fun busyDisablesTheLiveMagicDnsToggleWithoutChangingItsModeRules() {
        val original = state(ModuleConfig(dnsMode = "userspace"), acceptDns = true)
        val (toggle, choice, link) =
            original
                .copy(runtime = original.runtime.copy(busy = true))
                .sections(actions)
                .last()
                .entries
        assertFalse((toggle as SettingEntry.Toggle).enabled)
        assertTrue((choice as SettingEntry.Choice).enabled)
        assertTrue((link as SettingEntry.Link).enabled)
    }

    @Test
    fun listenerAcceptsOnlyOffOrLoopbackWithAValidPort() {
        for (value in listOf("", "127.0.0.1:1", "127.0.0.1:1099", "[::1]:65535")) {
            assertEquals(value, normalizeLoopbackListen(value))
        }
        assertEquals("[::1]:1054", normalizeLoopbackListen("[::1]:01054"))
        for (address in listOf("[0:0:0:0:0:0:0:1]:1054", "[0::0001]:1054", "[::0001]:1054", "[0000:0:0:0:0:0::1]:1054")) {
            assertEquals("[::1]:1054", normalizeLoopbackListen(address))
            assertTrue(loopbackListenersOverlap("[::1]:1054", address))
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
                "127.0.0.2:1099",
                "0.0.0.0:1099",
                "localhost:1099",
                "::1:1099",
                "[::]:1099",
                "[:::1]:1099",
                "[0:0:0:0:0:0:0::1]:1099",
                "[::00001]:1099",
                "[1::1]:1099",
                " [::1]:1099",
                "[::1]:1099\n",
            )
        invalid.forEach { assertNull(it, normalizeLoopbackListen(it)) }
    }

    @Test
    fun bothEditorsCheckTheOtherDraftEndpointEvenWhenItIsDisabled() {
        val original = state(ModuleConfig(proxyListen = "127.0.0.1:1099", dnsListen = "[::1]:1054"), acceptDns = false)
        val proxy = original.copy(dialog = CoreSettingsDialog.Proxy, overrides = mapOf(ConfigKey.DNS_LISTEN to "[::1]:1053"))
        assertEquals("127.0.0.1:1099", proxy.listenAddress)
        assertEquals(R.string.proxy_duplicate_listen, proxy.listenError("[::1]:01053"))
        assertNull(proxy.listenError("127.0.0.1:1053"))
        assertNull(proxy.listenError("[::1]:1054"))
        assertNull(proxy.listenError(""))
        assertEquals(R.string.proxy_invalid_listen, proxy.listenError("localhost:1053"))

        val dns = original.copy(dialog = CoreSettingsDialog.Dns, overrides = mapOf(ConfigKey.PROXY_LISTEN to "127.0.0.1:1055"))
        assertEquals("[::1]:1054", dns.listenAddress)
        assertEquals(R.string.proxy_duplicate_listen, dns.listenError("127.0.0.1:01055"))
        assertNull(dns.listenError("127.0.0.1:1099"))
        assertNull(dns.listenError(""))
    }

    @Test
    fun savePromptsForRestartOnlyWhenDaemonIsRunning() {
        val running = state().copy(dialog = CoreSettingsDialog.Save)
        assertEquals(R.string.core_save_restart_title, running.dialogTitle)
        assertEquals(R.string.save_and_restart, running.saveLabel)
        assertTrue(running.canSave)
        assertFalse(running.copy(saving = true).canSave)
        assertFalse(CoreSettingsUiState(RuntimeState()).canSave)
        val stopped = running.copy(runtime = running.runtime.copy(module = running.runtime.module?.copy(daemonRunning = false)))
        assertEquals(R.string.core_save_title, stopped.dialogTitle)
        assertEquals(R.string.save, stopped.saveLabel)
        assertEquals(R.string.core_leave_title, stopped.copy(dialog = CoreSettingsDialog.Leave).dialogTitle)
    }

    private fun state(
        config: ModuleConfig = ModuleConfig(),
        acceptDns: Boolean? = null,
    ) = CoreSettingsUiState(
        RuntimeState(
            module = ModuleStatus("v1", 1, true, 42, "running", true, "1.96.4", "off", config),
            preferences = acceptDns?.let { TailscalePreferences(acceptDns = it) },
        ),
    )
}
