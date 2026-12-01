package moe.kmou424.taildroid.ui.screen.runtime

import moe.kmou424.taildroid.ModuleHealth
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.RuntimeState
import moe.kmou424.taildroid.core.DeviceCapabilities
import moe.kmou424.taildroid.core.DoctorCheck
import moe.kmou424.taildroid.core.DoctorReport
import moe.kmou424.taildroid.core.ModuleConfig
import moe.kmou424.taildroid.core.ModuleStatus
import moe.kmou424.taildroid.core.RootModuleSnapshot
import moe.kmou424.taildroid.ui.component.SettingEntry
import moe.kmou424.taildroid.ui.component.SettingSection
import moe.kmou424.taildroid.ui.text
import moe.kmou424.taildroid.ui.theme.StatusTone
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
    fun capabilityRowsShowOnlyTheFourProbesAndTheirReadiness() {
        val module =
            ModuleStatus(
                "v1",
                1,
                true,
                42,
                "running",
                true,
                "1.104.7",
                "off",
                ModuleConfig(),
                splitTunnelActive = true,
                capabilities = DeviceCapabilities(kernelTun = true, uidSplitTunnel = true, liveHotReload = true),
            )
        val rows = RuntimeUiState(RuntimeState(module = module)).capabilityRows
        assertEquals(
            listOf(R.string.capability_tun, R.string.split_tunnel_uid, R.string.capability_hot_reload, R.string.capability_ipv6),
            rows.map { it.title },
        )
        assertEquals(
            listOf(R.string.capability_ready, R.string.capability_active, R.string.capability_active, R.string.none),
            rows.map { it.status },
        )
        assertEquals(
            List(4) { R.string.unavailable },
            RuntimeUiState(RuntimeState(module = module.copy(capabilities = null))).capabilityRows.map { it.status },
        )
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
                reboot = {},
                toggleEnvironment = { expanded = true },
            )
        val report = passingDoctorReport()
        val state = RuntimeUiState(RuntimeState(doctor = report))
        val section = state.environment(actions)
        val link = section.entries.single() as SettingEntry.Link
        assertEquals(text(R.string.environment_ready, 6, 6), link.detail)
        link.click()
        assertTrue(expanded)
        val badges =
            state
                .copy(expanded = true)
                .environment(actions)
                .entriesAfterHeader()
                .dropLast(1)
        assertEquals(
            listOf(R.string.doctor_root, R.string.module_health, R.string.doctor_binary, R.string.doctor_routing, R.string.doctor_socket)
                .map { text(it) },
            badges.map { it.title },
        )
        for (badge in badges) {
            assertEquals(text(R.string.pass), badge.status)
            assertNull(badge.click)
        }
    }

    @Test
    fun notificationCheckUpdatesPassCountsAndOnlyWarningOpensSettings() {
        var settingsOpened = 0
        val actions = environmentActions { settingsOpened++ }
        val report = passingDoctorReport()
        val denied = RuntimeUiState(RuntimeState(doctor = report, notificationsEnabled = false))
        val granted = denied.copy(runtime = denied.runtime.copy(notificationsEnabled = true))

        for ((state, passed) in listOf(denied to 5, granted to 6)) {
            val link = state.environment(actions).entries.single() as SettingEntry.Link
            assertEquals(text(R.string.environment_ready, passed, 6), link.detail)
            val checks = state.copy(expanded = true).environment(actions).entriesAfterHeader()
            assertEquals(6, checks.size)
            assertEquals(text(R.string.doctor_notifications), checks.last().title)
        }
        val warning =
            denied
                .copy(expanded = true)
                .environment(actions)
                .entriesAfterHeader()
                .last()
        assertEquals(text(R.string.doctor_notifications_denied), warning.detail)
        assertEquals(text(R.string.warning), warning.status)
        assertEquals(StatusTone.WARNING, warning.tone)
        requireNotNull(warning.click).invoke()
        assertEquals(1, settingsOpened)

        val pass =
            granted
                .copy(expanded = true)
                .environment(actions)
                .entriesAfterHeader()
                .last()
        assertEquals(text(R.string.doctor_notifications_granted), pass.detail)
        assertEquals(text(R.string.pass), pass.status)
        assertEquals(StatusTone.POSITIVE, pass.tone)
        assertNull(pass.click)
    }

    @Test
    fun notificationCheckIsVisibleWhenExpandedBeforeDoctorAndCountedEvenWithAnEmptyReport() {
        val actions = environmentActions {}
        val state = RuntimeUiState(RuntimeState(notificationsEnabled = false))
        assertEquals(text(R.string.environment_readiness_hint), (state.environment(actions).entries.single() as SettingEntry.Link).detail)
        val expanded = state.copy(expanded = true).environment(actions)
        assertEquals(text(R.string.doctor_notifications), expanded.entriesAfterHeader().single().title)

        val completed = state.copy(runtime = state.runtime.copy(doctor = DoctorReport(emptyList()))).environment(actions)
        assertEquals(text(R.string.environment_ready, 0, 1), (completed.entries.single() as SettingEntry.Link).detail)
    }

    @Test
    fun runtimeOffersInstallOrUpdateOnlyWhenRootHasReadModuleStateAndThePackageIsBundled() {
        for (health in ModuleHealth.entries) {
            val bundled = RuntimeUiState(RuntimeState(health = health, installable = true))
            assertEquals(health in setOf(ModuleHealth.Missing, ModuleHealth.Outdated), bundled.canInstallModule)
            assertFalse(bundled.copy(runtime = bundled.runtime.copy(installable = false)).canInstallModule)
        }
        val missing = RuntimeUiState(RuntimeState(health = ModuleHealth.Missing, installable = true))
        assertEquals(R.string.install_module, missing.installLabel)
        assertEquals(R.string.update_module, missing.copy(runtime = missing.runtime.copy(health = ModuleHealth.Outdated)).installLabel)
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
    fun missingToOutdatedRequiresNewConfirmation() {
        val outdated = RuntimeUiState(RuntimeState(health = ModuleHealth.Outdated, installable = true))
        assertNull(outdated.retainInstallRequest(ModuleHealth.Missing))
        assertEquals(ModuleHealth.Outdated, outdated.retainInstallRequest(ModuleHealth.Outdated))
    }

    @Test
    fun confirmingInstallInvokesTheCallbackOnlyForTheMatchingRequestWhileEligibleAndIdle() {
        var installed = false
        val eligible = RuntimeState(health = ModuleHealth.Missing, installable = true)
        val request = ModuleHealth.Missing
        RuntimeUiState(eligible.copy(health = ModuleHealth.RootDenied)).installIfEligible(request) { installed = true }
        RuntimeUiState(eligible.copy(health = ModuleHealth.Outdated)).installIfEligible(request) { installed = true }
        RuntimeUiState(eligible.copy(busy = true)).installIfEligible(request) { installed = true }
        RuntimeUiState(eligible).installIfEligible(null) { installed = true }
        assertFalse(installed)
        RuntimeUiState(eligible).installIfEligible(request) { installed = true }
        assertTrue(installed)
    }

    @Test
    fun runtimeBannerRoutesToConfirmationOnlyForAvailableActions() {
        val events = mutableListOf<String>()
        val actions =
            RuntimeActions(
                back = {},
                restart = {},
                check = {},
                refresh = {},
                install = { error("Banner must not install directly") },
                reboot = { error("Banner must not reboot directly") },
                askInstall = { events += "askInstall" },
                askReboot = { events += "askReboot" },
            )
        val expected =
            mapOf(
                ModuleHealth.PendingReboot to R.string.module_pending_reboot_title,
                ModuleHealth.PendingRemoval to R.string.module_removal_title,
                ModuleHealth.Disabled to R.string.module_disabled_title,
                ModuleHealth.Newer to R.string.module_newer_title,
                ModuleHealth.Missing to R.string.missing_module_title,
                ModuleHealth.Outdated to R.string.outdated_module_title,
            )
        for (health in ModuleHealth.entries) {
            val runtime = RuntimeState(health = health, installable = true)
            val state = RuntimeUiState(runtime)
            assertEquals(health.name, expected[health], state.moduleNotice?.title)
            assertEquals(health.name, health in setOf(ModuleHealth.PendingReboot, ModuleHealth.PendingRemoval), state.canRebootForModule)
            state.moduleNoticeAction(actions)?.invoke()
            assertNull(RuntimeUiState(runtime.copy(busy = true)).moduleNoticeAction(actions))
            if (state.canInstallModule) assertNull(RuntimeUiState(runtime.copy(installable = false)).moduleNoticeAction(actions))
        }
        assertEquals(listOf("askInstall", "askInstall", "askReboot", "askReboot"), events)
    }

    @Test
    fun confirmingRebootInvokesTheCallbackOnlyWhileEligibleAndIdle() {
        var calls = 0
        for (health in ModuleHealth.entries) {
            val runtime = RuntimeState(health = health)
            val before = calls
            RuntimeUiState(runtime).rebootIfEligible(confirmed = false) { calls += 1 }
            RuntimeUiState(runtime.copy(busy = true)).rebootIfEligible(confirmed = true) { calls += 1 }
            assertEquals(before, calls)
            RuntimeUiState(runtime).rebootIfEligible(confirmed = true) { calls += 1 }
        }
        assertEquals(2, calls)
    }

    @Test
    fun listsLiveAndStagedVersionsWithoutCtlStatus() {
        val probe = RootModuleSnapshot(liveVersion = "old", liveVersionCode = 63, stagedVersion = "new", stagedVersionCode = 1042)
        assertEquals(
            listOf(text(R.string.live_module_version, "old (63)"), text(R.string.staged_module_version, "new (1042)")),
            RuntimeUiState(RuntimeState(moduleProbe = probe)).moduleVersions,
        )
        assertEquals(
            listOf(text(R.string.staged_module_version, "new (1042)")),
            RuntimeUiState(RuntimeState(moduleProbe = probe.copy(liveVersion = null, liveVersionCode = null))).moduleVersions,
        )
    }

    private fun passingDoctorReport() =
        DoctorReport(listOf("root", "module", "binary", "iptables", "socket").map { DoctorCheck(it, it, "pass", "Ready") })

    private fun environmentActions(openNotificationSettings: () -> Unit) =
        RuntimeActions(
            back = {},
            restart = {},
            check = {},
            refresh = {},
            install = {},
            reboot = {},
            openNotificationSettings = openNotificationSettings,
        )

    private fun SettingSection.entriesAfterHeader() = entries.drop(1).map { it as SettingEntry.Badge }
}
