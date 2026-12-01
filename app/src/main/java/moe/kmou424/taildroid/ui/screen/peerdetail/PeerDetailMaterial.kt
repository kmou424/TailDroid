package moe.kmou424.taildroid.ui.screen.peerdetail

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.core.Peer
import moe.kmou424.taildroid.ui.component.material.ExpressiveRow
import moe.kmou424.taildroid.ui.component.material.ExpressiveScaffold
import moe.kmou424.taildroid.ui.component.material.MaterialEmptyState
import moe.kmou424.taildroid.ui.component.material.SegmentedList
import moe.kmou424.taildroid.ui.component.material.TonalCard
import moe.kmou424.taildroid.ui.component.statustag.CompactPillMaterial
import moe.kmou424.taildroid.ui.component.statustag.StatusTagMaterial
import moe.kmou424.taildroid.ui.pathStatus
import moe.kmou424.taildroid.ui.resolve
import moe.kmou424.taildroid.ui.screen.peers.PeerIconMaterial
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
            val path = peer.pathStatus()
            TonalCard {
                PeerIdentity(
                    peer,
                    state,
                    actions,
                    peerDetailMaterialStyles(),
                    MaterialTheme.colorScheme.surfaceContainerHighest,
                    medallion = { PeerIconMaterial(peer, size = 48.dp) },
                    livePath = { StatusTagMaterial(path.label.resolve(), path.tone) },
                    pill = { CompactPillMaterial(it.label.resolve(), it.tone, it.monospace) },
                    divider = { HorizontalDivider(Modifier.padding(horizontal = 12.dp), thickness = 0.5.dp) },
                    copyIcon = { PeerCopyIconMaterial() },
                )
            }
        }
        val subnets = state.subnets
        if (subnets.isNotEmpty()) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    PeerSectionTitleMaterial(R.string.subnet_routes)
                    SegmentedList(subnets.size) { index ->
                        val route = subnets[index]
                        val label = stringResource(R.string.peer_cidr)
                        ExpressiveRow(
                            index,
                            subnets.size,
                            onClick = { actions.copy(route.cidr, label) },
                            trailing = {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    CompactPillMaterial(
                                        stringResource(if (route.primary) R.string.peer_route_primary else R.string.peer_route_standby),
                                        if (route.primary) StatusTone.INFO else StatusTone.NEUTRAL,
                                    )
                                    PeerCopyIconMaterial()
                                }
                            },
                        ) {
                            Text(route.cidr, style = peerDetailMaterialStyles().address.merge(TaildroidDesignTokens.Numerals))
                        }
                    }
                }
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PeerSectionTitleMaterial(if (peer.isSelf) R.string.peer_local_system else R.string.peer_device_connection)
                TonalCard {
                    PeerSpecGrid(state.specs(if (peer.isSelf) "" else peer.trafficSummary()), peerDetailMaterialStyles())
                }
            }
        }
        if (peer.isSelf) return@ExpressiveScaffold
        item {
            val entries = state.quickActions(actions)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PeerSectionTitleMaterial(R.string.peer_actions)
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
                        modifier = if (entry.enabled) Modifier else Modifier.semantics { disabled() },
                        onClick = entry.run.takeIf { entry.enabled },
                        leading = { Icon(icon, null) },
                        supporting = entry.summary(state)?.let { summary -> { Text(summary) } },
                        trailing = { if (entry.enabled) Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null) },
                    ) {
                        Text(
                            stringResource(entry.label),
                            color = if (entry.enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PeerSectionTitleMaterial(id: Int) {
    Text(stringResource(id), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
}

@Composable
private fun peerDetailMaterialStyles(): PeerDetailStyles {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    return PeerDetailStyles(
        type.titleLarge.copy(color = colors.onSurface),
        type.labelMedium.copy(color = colors.onSurfaceVariant),
        type.bodyMedium.copy(color = colors.onSurface),
        type.bodySmall.copy(color = colors.onSurface),
    )
}

@Composable
private fun PeerCopyIconMaterial() {
    Icon(Icons.Rounded.ContentCopy, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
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
