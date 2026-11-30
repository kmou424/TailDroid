package moe.kmou424.taildroid.ui.screen.overview

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.RuntimeState
import moe.kmou424.taildroid.ui.theme.LocalUiMode
import moe.kmou424.taildroid.ui.theme.UiMode

@Composable
fun OverviewScreen(
    state: OverviewUiState,
    actions: OverviewActions,
) {
    when (LocalUiMode.current) {
        UiMode.Miuix -> OverviewMiuix(state, actions)
        UiMode.Material -> OverviewMaterial(state, actions)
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
