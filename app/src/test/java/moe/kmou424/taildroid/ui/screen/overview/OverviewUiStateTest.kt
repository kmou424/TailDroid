package moe.kmou424.taildroid.ui.screen.overview

import moe.kmou424.taildroid.BusyAction
import moe.kmou424.taildroid.ModuleHealth
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.RuntimeState
import moe.kmou424.taildroid.core.Account
import moe.kmou424.taildroid.core.ModuleConfig
import moe.kmou424.taildroid.core.ModuleStatus
import moe.kmou424.taildroid.core.Peer
import moe.kmou424.taildroid.core.PendingLoginState
import moe.kmou424.taildroid.core.Tailnet
import moe.kmou424.taildroid.core.TailscaleStatus
import moe.kmou424.taildroid.ui.ModuleHealthNotice
import moe.kmou424.taildroid.ui.theme.HeroKind
import moe.kmou424.taildroid.ui.theme.StatusTone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OverviewUiStateTest {
    @Test
    fun allSixConnectionStatesHaveAHeroAndAnAppropriateAction() {
        val scenarios =
            listOf(
                Triple(running("Running"), ConnectionState.Running, R.string.disconnect),
                Triple(running("Starting"), ConnectionState.Connecting, R.string.disconnect),
                Triple(running("NeedsLogin", "https://login.example"), ConnectionState.NeedsLogin, R.string.open_auth),
                Triple(running("Stopped"), ConnectionState.Stopped, R.string.connect),
                Triple(
                    RuntimeState(ModuleHealth.Ready, module.copy(daemonRunning = false)),
                    ConnectionState.DaemonDown,
                    R.string.start_daemon,
                ),
                Triple(running(null), ConnectionState.Unknown, R.string.connect),
                Triple(running("Unrecognized"), ConnectionState.Unknown, R.string.connect),
                Triple(RuntimeState(), ConnectionState.Unknown, R.string.open_runtime),
            )
        for ((runtime, connection, label) in scenarios) {
            val state = OverviewUiState(runtime)
            assertEquals(connection, state.connection)
            assertEquals(label, state.heroActionLabel)
        }
    }

    @Test
    fun unauthenticatedDaemonsWithoutALinkOfferSignInWithoutAnAlert() {
        for (backend in listOf("NeedsLogin", "NeedsMachineAuth", "Stopped")) {
            val runtime = RuntimeState(ModuleHealth.Ready, module, TailscaleStatus(backend, Peer(ips = emptyList())))
            val state = OverviewUiState(runtime)
            assertEquals(backend, ConnectionState.NeedsLogin, state.connection)
            assertEquals(HeroKind.Authentication, state.heroKind)
            assertEquals(HeroAction.SignIn, state.heroAction)
            assertEquals(R.string.sign_in, state.heroActionLabel)
            assertTrue(state.heroActionEnabled)
            assertFalse(state.heroActionBusy)
            val busy = OverviewUiState(runtime.copy(busy = true, busyAction = BusyAction.SignIn))
            assertFalse(busy.heroActionEnabled)
            assertTrue(busy.heroActionBusy)
            assertEquals(R.string.signing_in, busy.heroActionLabel)
            assertNull(state.authUrl)
            assertNull(state.alert)
        }
    }

    @Test
    fun onlyMatchingOperationsSpinAndUnknownKeepsItsCapabilityBasedAction() {
        for (action in BusyAction.entries) {
            val power = OverviewUiState(running("Unrecognized").copy(busy = true, busyAction = action))
            assertEquals(HeroAction.Power, power.heroAction)
            assertEquals(action == BusyAction.Power, power.heroActionBusy)
            assertFalse(power.heroActionEnabled)
            assertEquals(R.string.connect, power.heroActionLabel)

            val signIn = OverviewUiState(running("NeedsLogin").copy(busy = true, busyAction = action))
            val signingIn = action == BusyAction.SignIn || action == BusyAction.AddAccount
            assertEquals(signingIn, signIn.heroActionBusy)
            assertFalse(signIn.heroActionEnabled)
            assertEquals(if (signingIn) R.string.signing_in else R.string.sign_in, signIn.heroActionLabel)
        }

        val runtime = OverviewUiState(RuntimeState(busy = true))
        assertFalse(runtime.heroActionBusy)
        assertTrue(runtime.heroActionEnabled)
        assertEquals(R.string.open_runtime, runtime.heroActionLabel)
    }

    @Test
    fun stoppedWithoutCachedTailnetUsesNodeKeyToDistinguishSignInFromConnect() {
        val stopped = TailscaleStatus("Stopped", haveNodeKey = true)
        val runtime = RuntimeState(ModuleHealth.Ready, module, stopped)
        val connectedAccount = OverviewUiState(runtime)
        assertEquals(ConnectionState.Stopped, connectedAccount.connection)
        assertEquals(R.string.connect, connectedAccount.heroActionLabel)
        assertEquals(ConnectionState.NeedsLogin, OverviewUiState(runtime.copy(tailscale = stopped.copy(haveNodeKey = false))).connection)
        val starting = runtime.copy(tailscale = stopped.copy(backendState = "NoState"))
        assertEquals(ConnectionState.Connecting, OverviewUiState(starting).connection)
    }

    @Test
    fun machineApprovalDoesNotOpenAnOldLoginLink() {
        val state =
            OverviewUiState(
                running("NeedsMachineAuth", "https://login.example/a/old").copy(
                    pendingLogin = PendingLoginState.PendingNew("https://login.example/a/pending", null),
                ),
            )
        assertEquals(ConnectionState.NeedsLogin, state.connection)
        assertEquals(R.string.needs_machine_auth, state.title)
        assertEquals(HeroAction.SignIn, state.heroAction)
        assertNull(state.authUrl)
        assertFalse(state.canCancelPendingLogin)
        assertFalse(state.canCancelPendingLoginButton)
        assertFalse(state.canCopyAuth)
    }

    @Test
    fun startingAttemptOverridesRunningAndRemainsCancellableWhileAddingAccount() {
        val pending = PendingLoginState.StartingAttempt("old")
        val starting =
            running("Running").copy(
                accounts = listOf(Account("old", "Old account", active = true)),
                pendingLogin = pending,
                busyAction = BusyAction.AddAccount,
                busy = true,
            )
        val state = OverviewUiState(starting)
        assertEquals(ConnectionState.NeedsLogin, state.connection)
        assertEquals(pending, state.pendingLogin)
        assertTrue(state.canCancelPendingLogin)
        assertTrue(state.canCancelPendingLoginButton)
        assertEquals("Old account", state.previousAccountName)
        assertEquals(HeroAction.SignIn, state.heroAction)
        assertTrue(state.heroActionBusy)
        assertFalse(state.heroActionEnabled)
        assertNull(state.authUrl)
    }

    @Test
    fun pendingNewAndReauthPreferReconciledLinkOverBackendAndCanBeCancelled() {
        val url = "https://login.example/a/pending"
        val backend = running("NeedsLogin", "https://login.example/a/old")
        val account = Account("saved", "Saved")
        val new = OverviewUiState(backend.copy(accounts = listOf(account), pendingLogin = PendingLoginState.PendingNew(url, account.id)))
        val reauth =
            OverviewUiState(
                backend.copy(
                    accounts = listOf(account.copy(active = true)),
                    pendingLogin = PendingLoginState.PendingReauth(account.id, url),
                ),
            )
        for (state in listOf(new, reauth)) {
            assertTrue(state.canCancelPendingLogin)
            assertEquals(ConnectionState.NeedsLogin, state.connection)
            assertEquals(url, state.authUrl)
            assertEquals(R.string.open_auth, state.heroActionLabel)
        }
        assertEquals("Saved", new.previousAccountName)
        assertNull(reauth.previousAccountName)
        assertFalse(OverviewUiState(backend).canCancelPendingLogin)
        assertEquals(backend.tailscale?.authUrl, OverviewUiState(backend).authUrl)
    }

    @Test
    fun accountMutationDisablesAllPendingAuthButtonsWithoutHidingThem() {
        val url = "https://login.example/a/pending"
        val runtime = running("NeedsLogin").copy(pendingLogin = PendingLoginState.PendingNew(url, null))
        val idle = OverviewUiState(runtime)
        assertTrue(idle.canCancelPendingLoginButton)
        assertTrue(idle.canCopyAuth)
        assertTrue(idle.heroActionEnabled)

        val mutating = OverviewUiState(runtime.copy(busy = true, busyAction = BusyAction.AccountMutation))
        assertEquals(url, mutating.authUrl)
        assertTrue(mutating.canCancelPendingLogin)
        assertFalse(mutating.canCancelPendingLoginButton)
        assertFalse(mutating.canCopyAuth)
        assertFalse(mutating.heroActionEnabled)
    }

    @Test
    fun stoppedDaemonWithSavedIdentityAndUnreadySocketAreNotMistakenForSignIn() {
        val known = TailscaleStatus("Stopped", Peer(ips = listOf("100.64.0.1")))
        assertEquals(ConnectionState.Stopped, OverviewUiState(RuntimeState(ModuleHealth.Ready, module, known)).connection)
        val starting = RuntimeState(ModuleHealth.Ready, module.copy(socketReady = false), TailscaleStatus("NoState"))
        assertEquals(ConnectionState.Connecting, OverviewUiState(starting).connection)
    }

    @Test
    fun missingAndOutdatedModulesOnlySuggestInAppInstallWhenAvailable() {
        val outdated = running("Running").copy(health = ModuleHealth.Outdated)
        val missing = RuntimeState(health = ModuleHealth.Missing)
        assertEquals(R.string.module_unbundled_hint, OverviewUiState(outdated).alert?.notice?.summary)
        assertEquals(R.string.update_module_hint, OverviewUiState(outdated.copy(installable = true)).alert?.notice?.summary)
        assertEquals(R.string.module_unbundled_hint, OverviewUiState(missing).alert?.notice?.summary)
        assertEquals(R.string.install_module_hint, OverviewUiState(missing.copy(installable = true)).alert?.notice?.summary)
    }

    @Test
    fun notificationWarningRoutesDirectlyToSettingsWhenTheDaemonIsAvailable() {
        var settingsOpened = 0
        val actions =
            actions { error("Notification warning must not open Runtime") }
                .copy(openNotificationSettings = { settingsOpened++ })
        val warning =
            ModuleHealthNotice(R.string.notifications_disabled, R.string.notifications_disabled_hint, StatusTone.WARNING)
        for (backend in listOf("Running", "Starting", "NeedsLogin", "Stopped", null)) {
            val runtime = running(backend)
            val denied = OverviewUiState(runtime.copy(notificationsEnabled = false))
            assertEquals(OverviewAlert(warning, OverviewAlertAction.NotificationSettings), denied.alert)
            denied.performAlertAction(actions)

            val enabled = OverviewUiState(runtime)
            assertNull(enabled.alert)
            enabled.performAlertAction(actions)
        }
        assertEquals(5, settingsOpened)
    }

    @Test
    fun existingHealthAndDaemonBannersTakePriorityOverNotifications() {
        val loading = RuntimeState(notificationsEnabled = false)
        val daemonDown = OverviewUiState(loading.copy(health = ModuleHealth.Ready))
        assertNull(OverviewUiState(loading).alert)
        assertEquals(OverviewAlert(ModuleHealthNotice(R.string.daemon_down, R.string.daemon_down_hint, StatusTone.ERROR)), daemonDown.alert)
        var runtimeOpened = 0
        val actions =
            actions { runtimeOpened++ }
                .copy(openNotificationSettings = { error("Health and daemon alerts must not open notification settings") })
        daemonDown.performAlertAction(actions)
        val expected =
            mapOf(
                ModuleHealth.RootDenied to (R.string.root_required to StatusTone.ERROR),
                ModuleHealth.PendingRemoval to (R.string.module_removal_title to StatusTone.WARNING),
                ModuleHealth.Disabled to (R.string.module_disabled_title to StatusTone.WARNING),
                ModuleHealth.PendingReboot to (R.string.module_pending_reboot_title to StatusTone.WARNING),
                ModuleHealth.Missing to (R.string.missing_module_title to StatusTone.ERROR),
                ModuleHealth.Outdated to (R.string.outdated_module_title to StatusTone.WARNING),
                ModuleHealth.Newer to (R.string.module_newer_title to StatusTone.WARNING),
                ModuleHealth.Error to (R.string.module_status_error to StatusTone.ERROR),
            )
        expected.forEach { (health, titleAndTone) ->
            for (runtime in listOf(RuntimeState(), running("NeedsLogin"), running("Running"))) {
                val state = OverviewUiState(runtime.copy(health = health, notificationsEnabled = false))
                assertEquals(health.name, titleAndTone, state.alert?.notice?.let { it.title to it.tone })
                state.performAlertAction(actions)
            }
        }
        val pending = OverviewUiState(RuntimeState(health = ModuleHealth.PendingReboot)).alert
        assertEquals(R.string.module_pending_reboot_overview_hint, pending?.notice?.summary)
        assertEquals(1 + expected.size * 3, runtimeOpened)
    }

    @Test
    fun primaryActionPreservesPowerAndAuthenticationWithRuntimeFallback() {
        val events = mutableListOf<String>()
        val actions =
            OverviewActions(
                refresh = {},
                power = { events.add("power") },
                signIn = { events.add("signIn") },
                runtime = { events.add("runtime") },
                appearance = {},
                peers = {},
                exitNode = {},
                copy = {},
                open = { events.add(it) },
                cancelLogin = {},
            )
        OverviewUiState(running("Running")).performHeroAction(actions)
        OverviewUiState(running("NeedsLogin")).performHeroAction(actions)
        OverviewUiState(running("NeedsLogin", "https://login.example")).performHeroAction(actions)
        OverviewUiState(running("NeedsLogin").copy(busy = true)).performHeroAction(actions)
        OverviewUiState(running(null)).performHeroAction(actions)
        OverviewUiState(running("Unrecognized")).performHeroAction(actions)
        OverviewUiState(running(null).copy(busy = true)).performHeroAction(actions)
        OverviewUiState(RuntimeState()).performHeroAction(actions)
        OverviewUiState(RuntimeState(ModuleHealth.RootDenied)).performHeroAction(actions)
        assertEquals(listOf("power", "signIn", "https://login.example", "power", "power", "runtime"), events)
        assertEquals("node.tailnet.example", OverviewUiState(running("Running")).metadata)
    }

    private fun running(
        backend: String?,
        auth: String = "",
    ) = RuntimeState(
        ModuleHealth.Ready,
        module,
        backend?.let {
            TailscaleStatus(it, Peer(id = "self", dnsName = "node.tailnet.example."), tailnet = Tailnet("tailnet.example"), authUrl = auth)
        },
    )

    private fun actions(runtime: () -> Unit) =
        OverviewActions(
            refresh = {},
            power = {},
            signIn = {},
            runtime = runtime,
            appearance = {},
            peers = {},
            exitNode = {},
            copy = {},
            open = {},
            cancelLogin = {},
        )

    private val module =
        ModuleStatus("v1", 1, true, 42, "running", true, "1.104.7", "off", ModuleConfig())
}
