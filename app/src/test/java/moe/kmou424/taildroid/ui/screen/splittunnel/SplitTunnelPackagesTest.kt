package moe.kmou424.taildroid.ui.screen.splittunnel

import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.RuntimeState
import moe.kmou424.taildroid.core.DeviceCapabilities
import moe.kmou424.taildroid.core.ModuleConfig
import moe.kmou424.taildroid.core.ModuleStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SplitTunnelPackagesTest {
    private val alpha = InstalledApp("com.example.alpha", "alpha", 10001, false)
    private val beta = InstalledApp("org.example.Beta", "Beta", 10002, false)
    private val system = InstalledApp("org.example.system", "Android", 10003, true)
    private val apps = listOf(beta, system, alpha)

    @Test
    fun packageListsUseExactCaseAndDeterministicCommaSeparatedOrder() {
        val parsed =
            parseSplitPackages(" com.example.alpha, org.example.Beta, com.example.alpha, A_b.0, invalid, 0bad.name, x..y, com.例,")
        assertEquals(setOf("com.example.alpha", "org.example.Beta", "A_b.0"), parsed)
        assertEquals("A_b.0,com.example.alpha,org.example.Beta", formatSplitPackages(parsed + listOf("bad;name", "", "A_b.0")))
        assertEquals("", formatSplitPackages(emptySet()))
        assertEquals(emptySet<String>(), parseSplitPackages(""))
    }

    @Test
    fun selectedAppsComeFirstAndEachGroupSortsByCaseInsensitiveLabel() {
        assertEquals(listOf(alpha, beta, system), sortInstalledApps(apps, setOf(beta.packageName, alpha.packageName)))
        val selected = setOf(beta.packageName, alpha.packageName.uppercase(), alpha.label)
        assertEquals(listOf(beta, alpha, system), sortInstalledApps(apps, selected))
        assertEquals(listOf(alpha, system, beta), sortInstalledApps(apps, emptySet()))
    }

    @Test
    fun searchMatchesNamesOrPackagesAndRespectsSystemFilter() {
        assertEquals(listOf(alpha), filterInstalledApps(apps, " ALPHA ", showSystem = false))
        assertEquals(listOf(beta), filterInstalledApps(apps, "org.example", showSystem = false))
        assertEquals(listOf(beta, system), filterInstalledApps(apps, "org.example", showSystem = true))
    }

    @Test
    fun legacyModuleRequiresUpgradeEvenWithNonOffMode() {
        val state = splitTunnelState(capabilities = null, mode = SplitTunnelMode.Exclude)

        assertTrue(state.upgradeRequired)
        assertFalse(state.supported)
        assertFalse(state.unsupported)
        assertFalse(state.enabled)
        assertFalse(state.showPicker)
        assertEquals(R.string.split_tunnel_upgrade_required, state.notice)
    }

    @Test
    fun explicitLackOfSupportDisablesControlsAndHidesPicker() {
        val state = splitTunnelState(DeviceCapabilities(uidSplitTunnel = false), SplitTunnelMode.Include)

        assertTrue(state.unsupported)
        assertFalse(state.upgradeRequired)
        assertFalse(state.enabled)
        assertFalse(state.showPicker)
        assertEquals(R.string.split_tunnel_unsupported, state.notice)
    }

    @Test
    fun supportedModuleEnablesControlsAndShowsPickerOnlyInNonOffModes() {
        for (mode in SplitTunnelMode.entries) {
            val state = splitTunnelState(DeviceCapabilities(uidSplitTunnel = true), mode)

            assertTrue(state.supported)
            assertTrue(state.enabled)
            assertFalse(state.unsupported)
            assertFalse(state.upgradeRequired)
            assertEquals(mode != SplitTunnelMode.Off, state.showPicker)
            assertEquals(R.string.split_tunnel_scope, state.notice)
        }
    }

    @Test
    fun busySupportedModuleDisablesControlsButRetainsPicker() {
        val ready = splitTunnelState(DeviceCapabilities(uidSplitTunnel = true), SplitTunnelMode.Exclude)
        val busy = ready.copy(runtime = ready.runtime.copy(busy = true))

        assertFalse(busy.enabled)
        assertTrue(busy.showPicker)
    }

    @Test
    fun absentModuleIsUnavailableRatherThanUnsupportedOrOutdated() {
        val state = SplitTunnelUiState(RuntimeState())

        assertFalse(state.unsupported)
        assertFalse(state.upgradeRequired)
        assertFalse(state.enabled)
        assertFalse(state.showPicker)
        assertEquals(R.string.split_tunnel_module_unavailable, state.notice)
    }

    private fun splitTunnelState(
        capabilities: DeviceCapabilities?,
        mode: SplitTunnelMode,
    ) = SplitTunnelUiState(
        RuntimeState(
            module =
                ModuleStatus(
                    moduleVersion = "test",
                    moduleVersionCode = 1,
                    daemonRunning = false,
                    daemonPid = null,
                    daemonWanted = "stopped",
                    socketReady = false,
                    tailscaleVersion = null,
                    wakeMode = "off",
                    config = ModuleConfig(appSplitMode = mode.value),
                    capabilities = capabilities,
                ),
        ),
    )
}
