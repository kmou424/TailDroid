package moe.kmou424.taildroid.ui.screen.splittunnel

import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.RuntimeState
import moe.kmou424.taildroid.core.DeviceCapabilities
import moe.kmou424.taildroid.core.ModuleConfig
import moe.kmou424.taildroid.core.ModuleStatus
import moe.kmou424.taildroid.ui.theme.StatusTone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SplitTunnelPackagesTest {
    private val alpha = InstalledApp("com.example.alpha", "alpha", 10001, false)
    private val beta = InstalledApp("org.example.Beta", "Beta", 10002, false)
    private val system = InstalledApp("org.example.system", "Android", 10003, true)
    private val dual = alpha.copy(uid = 99_910_001, userId = 999, profileKind = AppProfileKind.DualApp)
    private val work = beta.copy(uid = 1_010_002, userId = 10, profileKind = AppProfileKind.Work)
    private val apps = listOf(beta, system, alpha)
    private val profiles = mapOf(AppProfileKind.DualApp to listOf("Dual App", "应用分身"), AppProfileKind.Work to listOf("Work", "工作资料"))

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
    fun multiUserKeysCanonicalizeExplicitPrimaryAndRejectInvalidUserIds() {
        val invalid =
            listOf(
                "-1:com.example",
                "+1:com.example",
                "١:com.example",
                ":com.example",
                "00:com.example",
                "0010:com.example",
                "42949:com.example",
                "2147483648:com.example",
                "1:2:com.example",
                "1: com.example",
                "1:bad",
                "1:",
                "0x1:com.example",
            )
        assertEquals(alpha.packageName, alpha.storageKey)
        assertEquals("999:${alpha.packageName}", dual.storageKey)
        assertEquals("10:${beta.packageName}", work.storageKey)
        val expected = setOf(alpha.storageKey, dual.storageKey, work.storageKey)
        val tokens = listOf("0:${alpha.packageName}", alpha.storageKey, dual.storageKey, work.storageKey) + invalid
        assertEquals(expected, parseSplitPackages(tokens.joinToString(", ")))
        assertEquals("10:org.example.Beta,999:com.example.alpha,com.example.alpha", formatSplitPackages(tokens))
    }

    @Test
    fun profileClassificationRecognizesCloneMarkersAndKeepsUserZeroPrimary() {
        assertEquals(AppProfileKind.Primary, appProfileKind(0, "Dual"))
        assertEquals(AppProfileKind.DualApp, appProfileKind(999, "Secondary"))
        for (name in listOf("XSpace", "Dual Apps", "App Clone", "Profile 999", "应用分身", "应用双开")) {
            assertEquals(AppProfileKind.DualApp, appProfileKind(11, name))
        }
        assertEquals(AppProfileKind.Work, appProfileKind(10, "Company"))
    }

    @Test
    fun selectedAppsComeFirstAndEachGroupSortsByCaseInsensitiveLabel() {
        assertEquals(listOf(alpha, beta, system), sortInstalledApps(apps, setOf(beta.packageName, alpha.packageName)))
        val selected = setOf(beta.packageName, alpha.packageName.uppercase(), alpha.label)
        assertEquals(listOf(beta, alpha, system), sortInstalledApps(apps, selected))
        assertEquals(listOf(alpha, system, beta), sortInstalledApps(apps, emptySet()))
        assertEquals(listOf(dual, alpha), sortInstalledApps(listOf(alpha, dual), setOf(dual.storageKey)))
        assertEquals(listOf(alpha, dual), sortInstalledApps(listOf(dual, alpha), emptySet()))
    }

    @Test
    fun searchMatchesNamesPackagesUidsAndBothLanguagesOfProfileLabels() {
        assertEquals(listOf(alpha), filterInstalledApps(apps, " ALPHA ", showSystem = false, profiles))
        assertEquals(listOf(beta), filterInstalledApps(apps, "org.example", showSystem = false, profiles))
        assertEquals(listOf(beta, system), filterInstalledApps(apps, "org.example", showSystem = true, profiles))
        val all = apps + listOf(dual, work)
        for (query in listOf("99910001", " Dual App ", "应用分身")) {
            assertEquals(listOf(dual), filterInstalledApps(all, query, showSystem = false, profiles))
        }
        for (query in listOf("1010002", "WORK", "工作资料")) {
            assertEquals(listOf(work), filterInstalledApps(all, query, showSystem = false, profiles))
        }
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
    fun userspaceShowsWarningOnlyOnSupportedModulesAndOffStillHidesPicker() {
        val caps = DeviceCapabilities(uidSplitTunnel = true)
        val on = splitTunnelState(caps, SplitTunnelMode.Exclude, tunMode = "userspace")
        val off = splitTunnelState(caps, SplitTunnelMode.Off, tunMode = "userspace")
        val unsupported = splitTunnelState(caps.copy(uidSplitTunnel = false), SplitTunnelMode.Off, tunMode = "userspace")
        assertEquals(R.string.split_tunnel_userspace, on.notice)
        assertEquals(StatusTone.WARNING, on.noticeTone)
        assertTrue(on.enabled)
        assertTrue(on.showPicker)
        assertFalse(off.showPicker)
        assertEquals(R.string.split_tunnel_userspace, off.notice)
        assertEquals(R.string.split_tunnel_unsupported, unsupported.notice)
    }

    @Test
    fun appRefreshDoesNotDisableRoutingControls() {
        val state = splitTunnelState(DeviceCapabilities(uidSplitTunnel = true), SplitTunnelMode.Include)
        val refreshing = state.copy(runtime = state.runtime.copy(refreshingApps = true))
        assertFalse(state.refreshing)
        assertTrue(refreshing.refreshing)
        assertTrue(refreshing.enabled)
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
        tunMode: String = "kernel",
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
                    config = ModuleConfig(tunMode = tunMode, appSplitMode = mode.value),
                    capabilities = capabilities,
                ),
        ),
    )
}
