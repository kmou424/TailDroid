package moe.kmou424.taildroid.ui.screen.peerdetail

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.ui.component.material.ExpressiveRow
import moe.kmou424.taildroid.ui.component.material.ExpressiveScaffold
import moe.kmou424.taildroid.ui.component.material.MaterialEmptyState
import moe.kmou424.taildroid.ui.component.material.SegmentedList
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
            item { MaterialEmptyState(Icons.Rounded.Hub, R.string.peer_gone, R.string.empty_peers_hint) }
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
            }
        }
        item {
            val entries = state.quickActions(actions)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    stringResource(R.string.peer_actions),
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.labelLarge,
                )
                SegmentedList(entries.size) { index ->
                    val entry = entries[index]
                    val icon =
                        when (entry.kind) {
                            PeerActionKind.Ping -> Icons.Rounded.Bolt
                            PeerActionKind.ExitNode -> Icons.Rounded.Public
                            PeerActionKind.Taildrop -> Icons.Rounded.SwapVert
                        }
                    ExpressiveRow(
                        index,
                        entries.size,
                        onClick = entry.run.takeIf { entry.enabled },
                        leading = { Icon(icon, null) },
                        supporting = entry.summary?.let { { Text(it, style = TaildroidDesignTokens.Numerals) } },
                        trailing = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null) },
                    ) {
                        Text(
                            stringResource(entry.label),
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (entry.enabled) 1f else 0.55f),
                        )
                    }
                }
            }
        }
    }
}
