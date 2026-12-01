package moe.kmou424.taildroid.ui.screen.peerdetail

import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.core.CachedLatency
import moe.kmou424.taildroid.core.LivePingSession
import moe.kmou424.taildroid.core.Peer
import moe.kmou424.taildroid.core.canReceiveTaildrop
import moe.kmou424.taildroid.ui.formatLatencyMs

internal enum class PeerActionKind { Ping, ExitNode, Taildrop }

internal data class PeerQuickAction(
    val kind: PeerActionKind,
    val label: Int,
    val enabled: Boolean,
    val run: () -> Unit,
)

data class PeerDetailUiState(
    val peer: Peer?,
    val activeExitNode: Boolean,
    val busy: Boolean,
    val cachedLatency: CachedLatency?,
    val livePing: LivePingSession?,
    val selfUserId: Long = 0,
) {
    internal val latestLatency = cachedLatency?.takeIf { it.targetIp == peer?.target }
    internal val formattedLatency get() = latestLatency?.ms?.let(::formatLatencyMs)

    internal fun quickActions(actions: PeerDetailActions): List<PeerQuickAction> {
        val selected = peer ?: return emptyList()
        return buildList {
            add(PeerQuickAction(PeerActionKind.Ping, R.string.ping_peer, selected.target != null) { actions.startLivePing(selected) })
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
                PeerQuickAction(PeerActionKind.Taildrop, R.string.send_via_taildrop, selected.canReceiveTaildrop(selfUserId)) {
                    actions.send(selected)
                },
            )
        }
    }
}

data class PeerDetailActions(
    val back: () -> Unit,
    val copy: (String) -> Unit,
    val startLivePing: (Peer) -> Unit,
    val stopLivePing: () -> Unit,
    val closeLivePing: () -> Unit,
    val exitNode: (String) -> Unit,
    val send: (Peer) -> Unit,
)
