package moe.kmou424.taildroid.ui.screen.overview

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.RuntimeState
import moe.kmou424.taildroid.ui.resolve
import moe.kmou424.taildroid.ui.theme.LocalUiMode
import moe.kmou424.taildroid.ui.theme.UiMode

@Composable
fun OverviewScreen(
    state: OverviewUiState,
    actions: OverviewActions,
) {
    var confirm by rememberSaveable { mutableStateOf(false) }
    val bound =
        actions.copy(
            askInstall = { confirm = true },
            dismissInstall = { confirm = false },
            install = {
                confirm = false
                actions.install()
            },
        )
    when (LocalUiMode.current) {
        UiMode.Miuix -> OverviewMiuix(state, bound, confirm)
        UiMode.Material -> OverviewMaterial(state, bound, confirm)
    }
}

@Composable
internal fun networkPath(state: OverviewUiState): String {
    val netcheck = state.runtime.netcheck
    val region = netcheck?.preferredDerp?.takeIf { it != 0 }
    val latency = region?.let { netcheck.regionLatency?.get(it) }
    return if (region != null && latency != null) {
        stringResource(R.string.derp_latency, region, stringResource(R.string.latency_ms, latency / 1e6))
    } else {
        state.self?.relay?.takeIf(String::isNotBlank) ?: state.path.label.resolve()
    }
}

@Composable
internal fun exitNodeSummary(runtime: RuntimeState): String {
    val exit = runtime.tailscale?.exitNode ?: return stringResource(R.string.none)
    return runtime.peers.firstOrNull { it.id == exit.id }?.name ?: exit.id
}

@Composable
internal fun daemonSummary(runtime: RuntimeState): String {
    val module = runtime.module ?: return stringResource(R.string.unavailable)
    val state = stringResource(if (module.daemonRunning) R.string.daemon_running else R.string.stopped)
    val version = module.tailscaleVersion?.takeIf(String::isNotBlank) ?: return state
    return stringResource(R.string.daemon_summary, "tailscaled v$version", state)
}
