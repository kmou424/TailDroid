package moe.kmou424.taildroid.ui.screen.peerdetail

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.core.Peer
import moe.kmou424.taildroid.ui.component.material.ExpressiveRow
import moe.kmou424.taildroid.ui.component.material.ExpressiveScaffold
import moe.kmou424.taildroid.ui.component.material.MaterialEmptyState
import moe.kmou424.taildroid.ui.component.material.SegmentedList
import moe.kmou424.taildroid.ui.component.material.TonalCard
import moe.kmou424.taildroid.ui.component.statustag.StatusTag
import moe.kmou424.taildroid.ui.component.statustag.StatusTagMaterial
import moe.kmou424.taildroid.ui.pathStatus
import moe.kmou424.taildroid.ui.resolve
import moe.kmou424.taildroid.ui.theme.LocalTaildroidDarkTheme
import moe.kmou424.taildroid.ui.theme.StatusTone
import moe.kmou424.taildroid.ui.theme.TaildroidDesignTokens

@Composable
fun PeerDetailMaterial(
    state: PeerDetailUiState,
    actions: PeerDetailActions,
) {
    val peer = state.peer
    ExpressiveScaffold(
        peer?.name ?: stringResource(R.string.peer_details),
        back = actions.back,
        overlay = {
            val session = state.livePing
            if (session != null && peer != null) LivePingMaterial(LivePingUiModel(session), peer, actions)
        },
    ) {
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
                        supporting =
                            if (entry.kind == PeerActionKind.Ping) {
                                { Text(state.pingSummary()) }
                            } else {
                                null
                            },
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LivePingMaterial(
    model: LivePingUiModel,
    peer: Peer,
    actions: PeerDetailActions,
) {
    val colors = MaterialTheme.colorScheme
    val dark = LocalTaildroidDarkTheme.current
    ModalBottomSheet(
        onDismissRequest = actions.closeLivePing,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        LivePingContent(
            model,
            dark,
            livePingChartColors(colors.surfaceContainerHighest, colors.onSurfaceVariant, dark),
            colors.onSurface,
            MaterialTheme.typography.titleMedium,
            MaterialTheme.typography.labelSmall,
            modifier = Modifier.verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            headerActions = {
                StatusTagMaterial(model.status.resolve(), model.statusTone)
                IconButton(onClick = actions.closeLivePing, modifier = Modifier.size(TaildroidDesignTokens.TouchTarget)) {
                    Icon(Icons.Rounded.Close, stringResource(R.string.live_ping_close))
                }
            },
            footer = { LivePingFooterMaterial(model.running, peer, actions, dark) },
        )
    }
}

@Composable
private fun LivePingFooterMaterial(
    running: Boolean,
    peer: Peer,
    actions: PeerDetailActions,
    dark: Boolean,
) {
    val button = Modifier.heightIn(min = TaildroidDesignTokens.TouchTarget)
    if (running) {
        val error = TaildroidDesignTokens.colors(StatusTone.ERROR, dark)
        Button(
            onClick = actions.stopLivePing,
            modifier = button.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(containerColor = Color(error.background), contentColor = Color(error.foreground)),
        ) {
            Text(stringResource(R.string.live_ping_stop))
        }
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(onClick = actions.closeLivePing, modifier = button.weight(1f)) {
                Text(stringResource(R.string.live_ping_close))
            }
            Button(onClick = { actions.startLivePing(peer) }, modifier = button.weight(1f), enabled = peer.target != null) {
                Text(stringResource(R.string.live_ping_again))
            }
        }
    }
}
