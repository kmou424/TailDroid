package moe.kmou424.taildroid.ui.screen.peerdetail

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.ui.component.miuix.MiuixLink
import moe.kmou424.taildroid.ui.component.miuix.MiuixPageScaffold
import moe.kmou424.taildroid.ui.component.miuix.MiuixSettingGroup
import moe.kmou424.taildroid.ui.component.statustag.StatusTag
import moe.kmou424.taildroid.ui.pathStatus
import moe.kmou424.taildroid.ui.resolve
import moe.kmou424.taildroid.ui.theme.TaildroidDesignTokens
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton

@Composable
fun PeerDetailMiuix(
    state: PeerDetailUiState,
    actions: PeerDetailActions,
) {
    val peer = state.peer
    MiuixPageScaffold(peer?.name ?: stringResource(R.string.peer_details), back = actions.back) {
        if (peer == null) {
            item { Text(stringResource(R.string.peer_gone)) }
            return@MiuixPageScaffold
        }
        item {
            SmallTitle(stringResource(R.string.identity))
            MiuixSettingGroup {
                if (peer.dnsName.isNotBlank()) MiuixLink(peer.dnsName, peer.os) { actions.copy(peer.dnsName) }
                peer.ips.orEmpty().forEach { ip -> MiuixLink(ip) { actions.copy(ip) } }
            }
        }
        item {
            val path = peer.pathStatus()
            SmallTitle(stringResource(R.string.reachability))
            Card(Modifier.fillMaxWidth(), insideMargin = PaddingValues(16.dp)) {
                StatusTag(path.label.resolve(), path.tone)
                listOf(peer.endpoint, peer.relay, peer.trafficSummary()).filter(String::isNotBlank).forEach {
                    Text(it, style = TaildroidDesignTokens.Numerals)
                }
                peer.lastSeen?.takeUnless { it.startsWith("0001") }?.let { Text(stringResource(R.string.last_seen, it)) }
                state.ping?.let { Text(it, style = TaildroidDesignTokens.Numerals) }
                TextButton(stringResource(R.string.ping_peer), { actions.ping(peer) }, enabled = !state.busy && peer.target != null)
            }
        }
        item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (peer.exitNodeOption || state.activeExitNode) {
                    TextButton(
                        stringResource(if (state.activeExitNode) R.string.clear_exit_node else R.string.use_exit_node),
                        { actions.exitNode(if (state.activeExitNode) "" else peer.target.orEmpty()) },
                        enabled = !state.busy && (state.activeExitNode || peer.target != null),
                    )
                }
                TextButton(stringResource(R.string.send_via_taildrop), { actions.send(peer) }, enabled = peer.online && peer.target != null)
            }
        }
    }
}
