package moe.kmou424.taildroid.ui.screen.overview

import android.text.format.Formatter
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import moe.kmou424.taildroid.R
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

data class Meter(
    val title: String,
    val value: String,
    val select: (() -> Unit)?,
)

@Composable
fun overviewMeters(
    state: OverviewUiState,
    actions: OverviewActions,
): List<Meter> {
    val context = LocalContext.current
    val peers = state.runtime.peers
    val exit = state.runtime.tailscale?.exitNode
    val netcheck = state.runtime.netcheck
    val region = netcheck?.preferredDerp?.takeIf { it != 0 }
    val latency = region?.let { netcheck.regionLatency?.get(it) }
    val self = state.self
    return listOf(
        Meter(
            stringResource(R.string.online_peers),
            stringResource(R.string.online_ratio, peers.count { it.online }, peers.size),
            actions.peers,
        ),
        Meter(
            stringResource(R.string.exit_node),
            if (exit == null) stringResource(R.string.none) else peers.firstOrNull { it.id == exit.id }?.name ?: exit.id,
            actions.exitNode,
        ),
        Meter(
            stringResource(R.string.home_derp),
            when {
                region != null && latency != null ->
                    stringResource(
                        R.string.derp_latency,
                        region,
                        stringResource(
                            R.string.latency_ms,
                            latency / 1e6,
                        ),
                    )
                !self?.relay.isNullOrBlank() -> self.relay
                else -> stringResource(R.string.unknown)
            },
            actions.netcheck,
        ),
        Meter(
            stringResource(R.string.traffic),
            stringResource(
                R.string.traffic_summary,
                Formatter.formatShortFileSize(context, self?.rxBytes ?: 0),
                Formatter.formatShortFileSize(
                    context,
                    self?.txBytes ?: 0,
                ),
            ),
            null,
        ),
    )
}
