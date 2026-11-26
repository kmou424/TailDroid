package moe.kmou424.taildroid.ui.screen.peerdetail

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.ui.component.material.ExpressiveScaffold
import moe.kmou424.taildroid.ui.component.material.TonalCard
import moe.kmou424.taildroid.ui.component.statustag.StatusTag
import moe.kmou424.taildroid.ui.pathStatus
import moe.kmou424.taildroid.ui.resolve
import moe.kmou424.taildroid.ui.theme.TaildroidDesignTokens

@Composable
fun PeerDetailMaterial(
    state: PeerDetailUiState,
    actions: PeerDetailActions,
) {
    val peer = state.peer
    ExpressiveScaffold(peer?.name ?: stringResource(R.string.peer_details), back = actions.back) {
        if (peer == null) {
            item { Text(stringResource(R.string.peer_gone)) }
            return@ExpressiveScaffold
        }
        item {
            TonalCard(hero = true) {
                Text(peer.name, style = MaterialTheme.typography.headlineMedium)
                Text(peer.os)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    (listOf(peer.dnsName) + peer.ips.orEmpty()).filter(String::isNotBlank).forEach {
                        AssistChip(onClick = { actions.copy(it) }, label = { Text(it, style = TaildroidDesignTokens.Numerals) })
                    }
                }
            }
        }
        item {
            val path = peer.pathStatus()
            TonalCard {
                Text(stringResource(R.string.reachability), style = MaterialTheme.typography.titleLarge)
                StatusTag(path.label.resolve(), path.tone)
                listOf(peer.endpoint, peer.relay, peer.trafficSummary()).filter(String::isNotBlank).forEach {
                    Text(it, style = TaildroidDesignTokens.Numerals)
                }
                peer.lastSeen?.takeUnless { it.startsWith("0001") }?.let { Text(stringResource(R.string.last_seen, it)) }
                state.ping?.let { Text(it, style = TaildroidDesignTokens.Numerals) }
                FilledTonalButton(
                    { actions.ping(peer) },
                    enabled = !state.busy && peer.target != null,
                ) { Text(stringResource(R.string.ping_peer)) }
            }
        }
        item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (peer.exitNodeOption || state.activeExitNode) {
                    FilledTonalButton(
                        { actions.exitNode(if (state.activeExitNode) "" else peer.target.orEmpty()) },
                        enabled = !state.busy && (state.activeExitNode || peer.target != null),
                    ) { Text(stringResource(if (state.activeExitNode) R.string.clear_exit_node else R.string.use_exit_node)) }
                }
                Button(
                    { actions.send(peer) },
                    enabled = peer.online && peer.target != null,
                ) { Text(stringResource(R.string.send_via_taildrop)) }
            }
        }
    }
}
