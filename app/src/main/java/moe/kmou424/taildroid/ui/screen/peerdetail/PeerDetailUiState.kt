package moe.kmou424.taildroid.ui.screen.peerdetail

import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.core.Peer

internal enum class PeerActionKind { Ping, ExitNode, Taildrop }

internal data class PeerQuickAction(
    val kind: PeerActionKind,
    val label: Int,
    val enabled: Boolean,
    val summary: String? = null,
    val run: () -> Unit,
)

data class PeerDetailUiState(
    val peer: Peer?,
    val activeExitNode: Boolean,
    val ping: String?,
    val busy: Boolean,
) {
    internal fun quickActions(actions: PeerDetailActions): List<PeerQuickAction> {
        val selected = peer ?: return emptyList()
        return buildList {
            add(PeerQuickAction(PeerActionKind.Ping, R.string.ping_peer, !busy && selected.target != null, ping) { actions.ping(selected) })
            if (selected.exitNodeOption || activeExitNode) {
                add(
                    PeerQuickAction(
                        PeerActionKind.ExitNode,
                        if (activeExitNode) R.string.clear_exit_node else R.string.use_exit_node,
                        !busy && (activeExitNode || selected.target != null),
                    ) { actions.exitNode(if (activeExitNode) "" else selected.target.orEmpty()) },
                )
            }
            add(
                PeerQuickAction(PeerActionKind.Taildrop, R.string.send_via_taildrop, selected.online && selected.target != null) {
                    actions.send(selected)
                },
            )
        }
    }
}

data class PeerDetailActions(
    val back: () -> Unit,
    val copy: (String) -> Unit,
    val ping: (Peer) -> Unit,
    val exitNode: (String) -> Unit,
    val send: (Peer) -> Unit,
)
