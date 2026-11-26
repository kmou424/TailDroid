package moe.kmou424.taildroid.ui.screen.peerdetail

import android.text.format.Formatter
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.core.Peer
import moe.kmou424.taildroid.ui.theme.LocalUiMode
import moe.kmou424.taildroid.ui.theme.UiMode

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
fun Peer.trafficSummary(): String {
    val context = LocalContext.current
    return stringResource(
        R.string.traffic_summary,
        Formatter.formatShortFileSize(context, rxBytes),
        Formatter.formatShortFileSize(context, txBytes),
    )
}
