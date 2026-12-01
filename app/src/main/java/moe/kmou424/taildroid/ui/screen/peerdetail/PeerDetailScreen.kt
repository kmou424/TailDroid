package moe.kmou424.taildroid.ui.screen.peerdetail

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.core.Peer
import moe.kmou424.taildroid.ui.resolve
import moe.kmou424.taildroid.ui.theme.LocalUiMode
import moe.kmou424.taildroid.ui.theme.UiMode
import moe.kmou424.taildroid.ui.trafficSummary

@Composable
fun PeerDetailScreen(
    state: PeerDetailUiState,
    actions: PeerDetailActions,
    active: Boolean,
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val peer = state.peer
    val livePing = state.livePing?.takeIf { it.peerId == peer?.id }
    if (active) {
        key(peer?.id) {
            val latestLivePing by rememberUpdatedState(livePing)
            val stopLivePing by rememberUpdatedState(actions.stopLivePing)
            val closeLivePing by rememberUpdatedState(actions.closeLivePing)
            DisposableEffect(lifecycleOwner) {
                val observer =
                    LifecycleEventObserver { _, event ->
                        if (event == Lifecycle.Event.ON_STOP) stopLivePing()
                    }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
            }
            DisposableEffect(peer?.id) {
                onDispose { if (latestLivePing != null) closeLivePing() }
            }
        }
    }
    val resolved = state.copy(livePing = livePing.takeIf { active })
    when (LocalUiMode.current) {
        UiMode.Miuix -> PeerDetailMiuix(resolved, actions)
        UiMode.Material -> PeerDetailMaterial(resolved, actions)
    }
}

@Composable
internal fun PeerDetailUiState.pingSummary(): String =
    if (latestLatency == null) {
        stringResource(R.string.live_ping_hint)
    } else {
        stringResource(R.string.live_ping_cached, formattedLatency.orEmpty(), latestLatency.pathLabel().resolve())
    }

@Composable
fun Peer.trafficSummary(): String = trafficSummary(rxBytes, txBytes)
