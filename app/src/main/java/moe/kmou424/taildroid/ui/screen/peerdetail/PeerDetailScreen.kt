package moe.kmou424.taildroid.ui.screen.peerdetail

import androidx.compose.runtime.Composable
import moe.kmou424.taildroid.core.Peer
import moe.kmou424.taildroid.ui.theme.LocalUiMode
import moe.kmou424.taildroid.ui.theme.UiMode
import moe.kmou424.taildroid.ui.trafficSummary

@Composable
fun PeerDetailScreen(
    state: PeerDetailUiState,
    actions: PeerDetailActions,
) {
    when (LocalUiMode.current) {
        UiMode.Miuix -> PeerDetailMiuix(state, actions)
        UiMode.Material -> PeerDetailMaterial(state, actions)
    }
}

@Composable
fun Peer.trafficSummary(): String = trafficSummary(rxBytes, txBytes)
