package moe.kmou424.taildroid.ui.screen.overview

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
    var cancelConfirmOpen by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(state.canCancelPendingLogin) {
        if (!state.canCancelPendingLogin) cancelConfirmOpen = false
    }
    val resolved = state.copy(cancelConfirmOpen = state.canCancelPendingLogin && cancelConfirmOpen)
    val bound =
        actions.copy(
            confirmCancelLogin = { if (state.canCancelPendingLogin) cancelConfirmOpen = true },
            dismissCancelLogin = { cancelConfirmOpen = false },
            cancelLogin = {
                cancelConfirmOpen = false
                if (state.canCancelPendingLogin) actions.cancelLogin()
            },
        )
    when (LocalUiMode.current) {
        UiMode.Miuix -> OverviewMiuix(resolved, bound)
        UiMode.Material -> OverviewMaterial(resolved, bound)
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
