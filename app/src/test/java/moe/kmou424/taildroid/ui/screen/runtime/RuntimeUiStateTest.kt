package moe.kmou424.taildroid.ui.screen.runtime

import moe.kmou424.taildroid.ModuleHealth
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.RuntimeState
import moe.kmou424.taildroid.core.DoctorCheck
import moe.kmou424.taildroid.core.DoctorReport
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
    fun statusDistinguishesRunningStoppedAndUnavailable() {
        val running = ModuleStatus("v1", 1, true, 42, "running", true, "1.104.7", "off", ModuleConfig())
        val state = RuntimeUiState(RuntimeState(module = running))
        assertEquals(R.string.daemon_running, state.daemonLabel)
        assertEquals(R.string.socket_ready, state.socketLabel)
        assertTrue(state.canManageDaemon)
        assertFalse(state.copy(runtime = state.runtime.copy(busy = true)).canManageDaemon)
        assertEquals(R.string.stopped, RuntimeUiState(RuntimeState(module = running.copy(daemonRunning = false))).daemonLabel)
        assertEquals(R.string.unknown, RuntimeUiState(RuntimeState()).daemonLabel)
    }

    @Test
    fun environmentExpandsIntoStatusBadges() {
        var expanded = false
        val actions =
            RuntimeActions(
                back = {},
                restart = {},
                check = {},
                refresh = {},
                install = {},
                toggleEnvironment = { expanded = true },
            )
        val report = DoctorReport(listOf(DoctorCheck("tun", "TUN", "pass", "/dev/net/tun")))
        val state = RuntimeUiState(RuntimeState(doctor = report))
        val section = state.environment(actions)
        (section.entries.single() as SettingEntry.Link).click()
        assertTrue(expanded)
        val badge =
            state
                .copy(expanded = true)
                .environment(actions)
                .entries
                .last() as SettingEntry.Badge
        assertEquals(text(R.string.capability_tun), badge.title)
        assertEquals(text(R.string.pass), badge.status)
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
