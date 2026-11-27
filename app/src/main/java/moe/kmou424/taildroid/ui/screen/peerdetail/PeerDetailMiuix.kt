package moe.kmou424.taildroid.ui.screen.peerdetail

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.ui.component.miuix.MiuixEmptyState
import moe.kmou424.taildroid.ui.component.miuix.MiuixLink
import moe.kmou424.taildroid.ui.component.miuix.MiuixPageScaffold
import moe.kmou424.taildroid.ui.component.miuix.MiuixSettingGroup
import moe.kmou424.taildroid.ui.component.miuix.MiuixTaildroidIcons
import moe.kmou424.taildroid.ui.component.statustag.StatusTag
import moe.kmou424.taildroid.ui.pathStatus
import moe.kmou424.taildroid.ui.resolve
import moe.kmou424.taildroid.ui.theme.TaildroidDesignTokens
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Send
import top.yukonga.miuix.kmp.preference.ArrowPreference

@Composable
fun PeerDetailMiuix(
    state: PeerDetailUiState,
    actions: PeerDetailActions,
) {
    val peer = state.peer
    MiuixPageScaffold(peer?.name ?: stringResource(R.string.peer_details), back = actions.back) {
        if (peer == null) {
            item { MiuixEmptyState(MiuixTaildroidIcons.MeshNodes, R.string.peer_gone, R.string.empty_peers_hint) }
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
            }
        }
        item {
            SmallTitle(stringResource(R.string.peer_actions))
            MiuixSettingGroup {
                state.quickActions(actions).forEach { entry ->
                    val icon =
                        when (entry.kind) {
                            PeerActionKind.Ping -> MiuixTaildroidIcons.Bolt
                            PeerActionKind.ExitNode -> MiuixTaildroidIcons.Globe
                            PeerActionKind.Taildrop -> MiuixIcons.Send
                        }
                    ArrowPreference(
                        stringResource(entry.label),
                        summary = entry.summary,
                        startAction = { Icon(icon, null) },
                        enabled = entry.enabled,
                        onClick = entry.run,
                    )
                }
            }
        }
    }
}
