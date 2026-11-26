package moe.kmou424.taildroid.ui.screen.peerdetail

import moe.kmou424.taildroid.core.Peer

data class PeerDetailUiState(
    val peer: Peer?,
    val activeExitNode: Boolean,
    val ping: String?,
    val busy: Boolean,
)

data class PeerDetailActions(
    val back: () -> Unit,
    val copy: (String) -> Unit,
    val ping: (Peer) -> Unit,
    val exitNode: (String) -> Unit,
    val send: (Peer) -> Unit,
)
