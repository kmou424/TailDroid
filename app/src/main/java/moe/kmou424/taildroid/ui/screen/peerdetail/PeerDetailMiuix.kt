package moe.kmou424.taildroid.ui.screen.peerdetail

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import moe.kmou424.taildroid.ui.component.miuix.MiuixEmptyState
import moe.kmou424.taildroid.ui.component.miuix.MiuixPageScaffold
import moe.kmou424.taildroid.ui.component.miuix.MiuixSettingGroup
import moe.kmou424.taildroid.ui.component.miuix.MiuixSheet
import moe.kmou424.taildroid.ui.component.miuix.MiuixTaildroidIcons
import moe.kmou424.taildroid.ui.component.statustag.CompactPillMiuix
import moe.kmou424.taildroid.ui.component.statustag.StatusTagMiuix
import moe.kmou424.taildroid.ui.pathStatus
import moe.kmou424.taildroid.ui.resolve
import moe.kmou424.taildroid.ui.screen.peers.PeerIconMiuix
import moe.kmou424.taildroid.ui.theme.LocalTaildroidDarkTheme
import moe.kmou424.taildroid.ui.theme.StatusTone
import moe.kmou424.taildroid.ui.theme.TaildroidDesignTokens
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Send
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun PeerDetailMiuix(
    state: PeerDetailUiState,
    actions: PeerDetailActions,
) {
    val peer = state.peer
    MiuixPageScaffold(
        peer?.name ?: stringResource(R.string.peer_details),
        back = actions.back,
        overlay = {
            val session = state.livePing
            if (session != null && peer != null) LivePingMiuix(LivePingUiModel(session), peer, actions)
        },
    ) {
        if (peer == null) {
            item { MiuixEmptyState(MiuixTaildroidIcons.MeshNodes, R.string.peer_gone, R.string.empty_peers_hint) }
            return@MiuixPageScaffold
        }
        item {
            val path = peer.pathStatus()
            Card(Modifier.fillMaxWidth(), insideMargin = PaddingValues(16.dp)) {
                PeerIdentity(
                    peer,
                    state,
                    actions,
                    peerDetailMiuixStyles(),
                    MiuixTheme.colorScheme.surfaceContainerHigh,
                    medallion = { PeerIconMiuix(peer, size = 48.dp) },
                    livePath = { StatusTagMiuix(path.label.resolve(), path.tone) },
                    pill = { CompactPillMiuix(it.label.resolve(), it.tone, it.monospace) },
                    divider = { HorizontalDivider(Modifier.padding(horizontal = 12.dp)) },
                    copyIcon = { PeerCopyIconMiuix() },
                )
            }
        }
        if (state.subnets.isNotEmpty()) {
            item {
                SmallTitle(stringResource(R.string.subnet_routes))
                MiuixSettingGroup {
                    val style = peerDetailMiuixStyles().address
                    val label = stringResource(R.string.peer_cidr)
                    state.subnets.forEachIndexed { index, route ->
                        if (index > 0) HorizontalDivider(Modifier.padding(horizontal = 12.dp))
                        PeerCopyRow(
                            route.cidr,
                            label,
                            style,
                            actions.copy,
                            badge = {
                                CompactPillMiuix(
                                    stringResource(if (route.primary) R.string.peer_route_primary else R.string.peer_route_standby),
                                    if (route.primary) StatusTone.INFO else StatusTone.NEUTRAL,
                                )
                            },
                            copyIcon = { PeerCopyIconMiuix() },
                        )
                    }
                }
            }
        }
        item {
            SmallTitle(stringResource(if (peer.isSelf) R.string.peer_local_system else R.string.peer_device_connection))
            Card(Modifier.fillMaxWidth(), insideMargin = PaddingValues(16.dp)) {
                PeerSpecGrid(state.specs(if (peer.isSelf) "" else peer.trafficSummary()), peerDetailMiuixStyles())
            }
        }
        if (peer.isSelf) return@MiuixPageScaffold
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
                    val summary = entry.summary(state)
                    if (entry.enabled) {
                        ArrowPreference(
                            stringResource(entry.label),
                            summary = summary,
                            startAction = { Icon(icon, null) },
                            onClick = entry.run,
                        )
                    } else {
                        val ink = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        Row(
                            Modifier.fillMaxWidth().semantics { disabled() }.padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(icon, null, tint = ink)
                            Column {
                                Text(stringResource(entry.label), color = ink, style = MiuixTheme.textStyles.body1)
                                if (summary != null) Text(summary, color = ink, style = MiuixTheme.textStyles.footnote1)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun peerDetailMiuixStyles(): PeerDetailStyles {
    val colors = MiuixTheme.colorScheme
    val type = MiuixTheme.textStyles
    return PeerDetailStyles(
        type.title3.copy(color = colors.onSurfaceContainer),
        type.footnote1.copy(color = colors.onSurfaceVariantSummary),
        type.body2.copy(color = colors.onSurfaceContainer),
        type.footnote1.copy(color = colors.onSurface),
    )
}

@Composable
private fun PeerCopyIconMiuix() {
    Icon(MiuixTaildroidIcons.Copy, null, Modifier.size(16.dp), tint = MiuixTheme.colorScheme.onSurface)
}

@Composable
private fun LivePingMiuix(
    model: LivePingUiModel,
    peer: Peer,
    actions: PeerDetailActions,
) {
    val colors = MiuixTheme.colorScheme
    val dark = LocalTaildroidDarkTheme.current
    MiuixSheet(title = stringResource(R.string.live_ping_title), dismiss = actions.closeLivePing) { padding ->
        LivePingContent(
            model,
            dark,
            livePingChartColors(colors.surfaceContainer, colors.onSurfaceVariantSummary, dark),
            colors.onSurface,
            MiuixTheme.textStyles.body1,
            MiuixTheme.textStyles.footnote1,
            modifier = Modifier.verticalScroll(rememberScrollState()).padding(padding).padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
            headerActions = {
                StatusTagMiuix(model.status.resolve(), model.statusTone)
                IconButton(
                    onClick = actions.closeLivePing,
                    minWidth = TaildroidDesignTokens.TouchTarget,
                    minHeight = TaildroidDesignTokens.TouchTarget,
                ) {
                    Icon(MiuixTaildroidIcons.Close, stringResource(R.string.live_ping_close))
                }
            },
            footer = { LivePingFooterMiuix(model.running, peer, actions, dark) },
        )
    }
}

@Composable
private fun LivePingFooterMiuix(
    running: Boolean,
    peer: Peer,
    actions: PeerDetailActions,
    dark: Boolean,
) {
    val height = TaildroidDesignTokens.TouchTarget
    if (running) {
        val error = TaildroidDesignTokens.colors(StatusTone.ERROR, dark)
        Button(
            onClick = actions.stopLivePing,
            modifier = Modifier.fillMaxWidth(),
            minHeight = height,
            colors = ButtonDefaults.buttonColorsPrimary().copy(color = Color(error.background), contentColor = Color(error.foreground)),
        ) {
            Text(stringResource(R.string.live_ping_stop))
        }
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = actions.closeLivePing, modifier = Modifier.weight(1f), minHeight = height) {
                Text(stringResource(R.string.live_ping_close))
            }
            Button(
                onClick = { actions.startLivePing(peer) },
                modifier = Modifier.weight(1f),
                minHeight = height,
                colors = ButtonDefaults.buttonColorsPrimary(),
                enabled = peer.target != null,
            ) {
                Text(stringResource(R.string.live_ping_again))
            }
        }
    }
}
