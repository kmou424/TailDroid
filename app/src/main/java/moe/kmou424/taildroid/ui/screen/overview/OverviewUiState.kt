package moe.kmou424.taildroid.ui.screen.overview

import moe.kmou424.taildroid.BuildConfig
import moe.kmou424.taildroid.ModuleHealth
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.RuntimeState
import moe.kmou424.taildroid.ui.PathStatus
import moe.kmou424.taildroid.ui.UiText
import moe.kmou424.taildroid.ui.text
import moe.kmou424.taildroid.ui.theme.StatusTone

data class OverviewUiState(
    val runtime: RuntimeState,
) {
    val backend = runtime.tailscale?.backendState
    val self = runtime.tailscale?.self
    val module = runtime.module
    val needsLogin = backend == "NeedsLogin" || backend == "NeedsMachineAuth"
    val authUrl =
        runtime.tailscale
            ?.authUrl
            .orEmpty()
            .takeIf { needsLogin && it.isNotBlank() }
    val powerEnabled = !runtime.busy && (module?.socketReady == true || module?.daemonRunning == false)
    val powerLabel =
        when {
            module?.daemonRunning != true -> R.string.start_daemon
            backend in setOf("Running", "Starting") -> R.string.disconnect
            else -> R.string.connect
        }
    val title =
        when {
            runtime.health == ModuleHealth.Loading -> R.string.loading
            module?.daemonRunning != true -> R.string.daemon_down
            backend == "Running" -> R.string.connected
            backend == "NeedsMachineAuth" -> R.string.needs_machine_auth
            needsLogin -> R.string.needs_login
            backend in setOf("Starting", "NoState") || !module.socketReady -> R.string.connecting
            else -> R.string.stopped
        }
    val path =
        when {
            backend == "Running" && !self?.endpoint.isNullOrBlank() -> PathStatus(text(R.string.direct), StatusTone.POSITIVE)
            backend == "Running" && !self?.relay.isNullOrBlank() -> PathStatus(text(R.string.derp_label, self.relay), StatusTone.INFO)
            backend == "Running" -> PathStatus(text(R.string.connected), StatusTone.POSITIVE)
            needsLogin -> PathStatus(text(R.string.needs_login), StatusTone.WARNING)
            backend == "Starting" -> PathStatus(text(R.string.connecting), StatusTone.INFO)
            else -> PathStatus(text(R.string.offline), StatusTone.NEUTRAL)
        }
    val healthMessage: UiText? =
        when (runtime.health) {
            ModuleHealth.Loading, ModuleHealth.Ready -> null
            ModuleHealth.Missing -> text(R.string.module_missing)
            ModuleHealth.Mismatch -> text(R.string.module_mismatch, BuildConfig.VERSION_CODE, module?.moduleVersionCode ?: 0)
            ModuleHealth.RootDenied -> text(R.string.root_denied)
            ModuleHealth.Error -> text(R.string.module_error)
        }
    val canInstall = runtime.installable && runtime.health in setOf(ModuleHealth.Missing, ModuleHealth.Mismatch)
}

data class OverviewActions(
    val refresh: () -> Unit,
    val power: () -> Unit,
    val install: () -> Unit,
    val runtime: () -> Unit,
    val appearance: () -> Unit,
    val peers: () -> Unit,
    val exitNode: () -> Unit,
    val netcheck: () -> Unit,
    val copy: (String) -> Unit,
    val open: (String) -> Unit,
    val askInstall: () -> Unit = {},
    val dismissInstall: () -> Unit = {},
)
