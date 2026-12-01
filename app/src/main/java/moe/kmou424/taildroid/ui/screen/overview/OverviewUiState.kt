package moe.kmou424.taildroid.ui.screen.overview

import moe.kmou424.taildroid.BusyAction
import moe.kmou424.taildroid.ModuleHealth
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.RuntimeState
import moe.kmou424.taildroid.ui.PathStatus
import moe.kmou424.taildroid.ui.text
import moe.kmou424.taildroid.ui.theme.HeroKind
import moe.kmou424.taildroid.ui.theme.StatusTone

internal enum class ConnectionState { Running, Connecting, NeedsLogin, Stopped, DaemonDown, Unknown }

internal data class OverviewAlert(
    val title: Int,
    val summary: Int,
    val tone: StatusTone,
)

internal enum class HeroAction { Power, SignIn, Runtime }

data class OverviewUiState(
    val runtime: RuntimeState,
    val cancelConfirmOpen: Boolean = false,
) {
    val backend = runtime.tailscale?.backendState
    val pendingLogin = runtime.pendingLogin.takeUnless { backend == "NeedsMachineAuth" }
    val canCancelPendingLogin = pendingLogin != null
    val canCancelPendingLoginButton: Boolean get() = canCancelPendingLogin && runtime.busyAction != BusyAction.AccountMutation
    val previousAccountName = runtime.previousAccountName.takeIf { canCancelPendingLogin }
    val self = runtime.tailscale?.self
    val module = runtime.module
    private val unauthenticated =
        canCancelPendingLogin ||
            backend == "NeedsLogin" ||
            backend == "NeedsMachineAuth" ||
            (
                module?.daemonRunning == true &&
                    module.socketReady &&
                    backend == "Stopped" &&
                    runtime.tailscale?.haveNodeKey == false &&
                    runtime.tailscale.tailnet == null &&
                    self?.ips.isNullOrEmpty()
            )
    val authUrl =
        (pendingLogin?.authUrl ?: runtime.tailscale?.authUrl)
            .orEmpty()
            .takeIf { unauthenticated && backend != "NeedsMachineAuth" && it.isNotBlank() }
    internal val canCopyAuth: Boolean get() = authUrl != null && runtime.busyAction != BusyAction.AccountMutation
    private val powerAvailable = module?.socketReady == true || module?.daemonRunning == false
    val powerEnabled = !runtime.busy && powerAvailable
    val powerLabel =
        when {
            module?.daemonRunning != true -> R.string.start_daemon
            backend in setOf("Running", "Starting") -> R.string.disconnect
            else -> R.string.connect
        }
    internal val connection =
        when {
            canCancelPendingLogin || backend == "NeedsMachineAuth" -> ConnectionState.NeedsLogin
            runtime.health == ModuleHealth.Loading -> ConnectionState.Unknown
            module?.daemonRunning != true -> ConnectionState.DaemonDown
            backend == "Running" -> ConnectionState.Running
            unauthenticated -> ConnectionState.NeedsLogin
            backend in setOf("Starting", "NoState") || !module.socketReady -> ConnectionState.Connecting
            backend == "Stopped" -> ConnectionState.Stopped
            else -> ConnectionState.Unknown
        }
    val title =
        when (connection) {
            ConnectionState.Running -> R.string.connected
            ConnectionState.Connecting -> R.string.connecting
            ConnectionState.NeedsLogin -> if (backend == "NeedsMachineAuth") R.string.needs_machine_auth else R.string.needs_login
            ConnectionState.Stopped -> R.string.stopped
            ConnectionState.DaemonDown -> R.string.daemon_down
            ConnectionState.Unknown -> if (runtime.health == ModuleHealth.Loading) R.string.loading else R.string.unknown
        }
    internal val heroKind =
        when (connection) {
            ConnectionState.Running -> HeroKind.Running
            ConnectionState.NeedsLogin -> HeroKind.Authentication
            else -> HeroKind.Offline
        }
    internal val heroAction =
        when {
            connection == ConnectionState.NeedsLogin -> HeroAction.SignIn
            connection == ConnectionState.Unknown && !powerAvailable -> HeroAction.Runtime
            else -> HeroAction.Power
        }
    internal val heroActionBusy =
        when (heroAction) {
            HeroAction.SignIn -> runtime.busyAction == BusyAction.SignIn || runtime.busyAction == BusyAction.AddAccount
            HeroAction.Power -> runtime.busyAction == BusyAction.Power
            HeroAction.Runtime -> false
        }
    internal val heroActionLabel =
        when (heroAction) {
            HeroAction.SignIn ->
                when {
                    heroActionBusy -> R.string.signing_in
                    authUrl != null -> R.string.open_auth
                    else -> R.string.sign_in
                }
            HeroAction.Runtime -> R.string.open_runtime
            HeroAction.Power -> powerLabel
        }
    internal val heroActionEnabled =
        when (heroAction) {
            HeroAction.SignIn -> !runtime.busy
            HeroAction.Power -> powerEnabled
            HeroAction.Runtime -> true
        }
    internal val fallbackSubtitle =
        when (connection) {
            ConnectionState.Running -> R.string.connected_hint
            ConnectionState.Connecting -> R.string.connecting_hint
            ConnectionState.NeedsLogin -> if (backend == "NeedsMachineAuth") R.string.approval_hint else R.string.sign_in_hint
            ConnectionState.Stopped -> R.string.stopped_hint
            ConnectionState.DaemonDown ->
                if (runtime.health ==
                    ModuleHealth.RootDenied
                ) {
                    R.string.root_required_hint
                } else {
                    R.string.daemon_down_hint
                }
            ConnectionState.Unknown -> R.string.status_unknown_hint
        }
    internal val metadata =
        self?.takeIf { connection == ConnectionState.Running }?.let {
            it.dnsName.trimEnd('.').takeIf(String::isNotBlank) ?: it.ips?.firstOrNull()
        }

    val path =
        when (connection) {
            ConnectionState.Running ->
                when {
                    !self?.endpoint.isNullOrBlank() -> PathStatus(text(R.string.direct), StatusTone.POSITIVE)
                    !self?.relay.isNullOrBlank() -> PathStatus(text(R.string.derp_label, self.relay), StatusTone.INFO)
                    else -> PathStatus(text(R.string.connected), StatusTone.POSITIVE)
                }
            ConnectionState.NeedsLogin -> PathStatus(text(title), StatusTone.WARNING)
            ConnectionState.Connecting -> PathStatus(text(R.string.connecting), StatusTone.INFO)
            ConnectionState.Unknown -> PathStatus(text(R.string.unknown), StatusTone.NEUTRAL)
            else -> PathStatus(text(R.string.offline), StatusTone.NEUTRAL)
        }
    internal val alert =
        when (runtime.health) {
            ModuleHealth.Loading -> null
            ModuleHealth.Ready ->
                when (connection) {
                    ConnectionState.DaemonDown -> OverviewAlert(R.string.daemon_down, R.string.daemon_down_hint, StatusTone.ERROR)
                    else -> null
                }
            ModuleHealth.Missing ->
                OverviewAlert(
                    R.string.missing_module_title,
                    if (runtime.installable) R.string.install_module_hint else R.string.module_unbundled_hint,
                    StatusTone.ERROR,
                )
            ModuleHealth.Mismatch ->
                OverviewAlert(
                    R.string.mismatch_module_title,
                    if (runtime.installable) R.string.update_module_hint else R.string.module_unbundled_hint,
                    StatusTone.WARNING,
                )
            ModuleHealth.RootDenied -> OverviewAlert(R.string.root_required, R.string.root_required_hint, StatusTone.ERROR)
            ModuleHealth.Error -> OverviewAlert(R.string.module_status_error, R.string.status_unknown_hint, StatusTone.ERROR)
        }

    internal fun performHeroAction(actions: OverviewActions) {
        if (!heroActionEnabled) return
        when (heroAction) {
            HeroAction.SignIn -> if (authUrl != null) actions.open(authUrl) else actions.signIn()
            HeroAction.Runtime -> actions.runtime()
            HeroAction.Power -> actions.power()
        }
    }
}

data class OverviewActions(
    val refresh: () -> Unit,
    val power: () -> Unit,
    val signIn: () -> Unit,
    val runtime: () -> Unit,
    val appearance: () -> Unit,
    val peers: () -> Unit,
    val exitNode: () -> Unit,
    val copy: (String) -> Unit,
    val open: (String) -> Unit,
    val cancelLogin: () -> Unit,
    val confirmCancelLogin: () -> Unit = {},
    val dismissCancelLogin: () -> Unit = {},
)
