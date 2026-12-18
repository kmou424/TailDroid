package moe.kmou424.taildroid.ui.screen.peers

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.core.Peer
import moe.kmou424.taildroid.ui.PathStatus
import moe.kmou424.taildroid.ui.component.miuix.MiuixEmptyState
import moe.kmou424.taildroid.ui.component.miuix.MiuixPageScaffold
import moe.kmou424.taildroid.ui.component.miuix.MiuixSegments
import moe.kmou424.taildroid.ui.component.miuix.MiuixTaildroidIcons
import moe.kmou424.taildroid.ui.component.statustag.CompactPillMiuix
import moe.kmou424.taildroid.ui.component.statustag.StatusTagMiuix
import moe.kmou424.taildroid.ui.resolve
import moe.kmou424.taildroid.ui.theme.LocalTaildroidDarkTheme
import moe.kmou424.taildroid.ui.theme.StatusTone
import moe.kmou424.taildroid.ui.theme.TaildroidDesignTokens
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.InputField
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Phone
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.basic.SearchBar as SuperSearchBar

@Composable
fun PeersMiuix(
    state: PeersUiState,
    actions: PeersActions,
    active: Boolean,
) {
    val peers = state.shown
    val listState = rememberLazyListState()
    ProbeVisiblePeers(listState, active, actions)
    val sectionGap = TaildroidDesignTokens.MiuixGutter
    MiuixPageScaffold(
        stringResource(R.string.peers),
        refreshing = state.refreshing,
        refresh = actions.refresh,
        itemSpacing = 0.dp,
        listState = listState,
    ) {
        item {
            val focus = LocalFocusManager.current
            SuperSearchBar(
                inputField = {
                    InputField(
                        state.query,
                        actions.search,
                        { focus.clearFocus() },
                        false,
                        {},
                        label = stringResource(R.string.search_peers),
                    )
                },
                onExpandedChange = {},
                modifier = Modifier.padding(bottom = sectionGap),
            ) {}
        }
        item {
            Box(Modifier.padding(bottom = sectionGap)) {
                MiuixSegments(PeerFilter.entries.map { stringResource(it.label) }, state.filter.ordinal) {
                    actions.filter(PeerFilter.entries[it])
                }
            }
        }
        if (peers.isEmpty()) {
            item {
                MiuixEmptyState(MiuixTaildroidIcons.MeshNodes, state.emptyTitle, state.emptyHint)
            }
        } else {
            itemsIndexed(peers, key = { _, row -> row.peer.id }) { index, row ->
                val peer = row.peer
                val shape =
                    when {
                        peers.size == 1 -> RoundedCornerShape(18.dp)
                        index == 0 -> RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp)
                        index == peers.lastIndex -> RoundedCornerShape(bottomStart = 18.dp, bottomEnd = 18.dp)
                        else -> RoundedCornerShape(0.dp)
                    }
                Column(Modifier.fillMaxWidth().clip(shape).background(MiuixTheme.colorScheme.surfaceContainer)) {
                    if (index > 0) HorizontalDivider(Modifier.padding(start = 68.dp, end = 16.dp))
                    PeerRowMiuix(row, state.badges(peer), state.pathStatus(peer), state.latencyReadout(peer)) { actions.open(peer) }
                }
            }
        }
    }
}

@Composable
private fun PeerRowMiuix(
    row: NamedPeer,
    badges: List<PeerBadge>,
    path: PathStatus,
    latency: PathLatency?,
    open: () -> Unit,
) {
    val peer = row.peer
    val color = MiuixTheme.colorScheme.onSurfaceVariantSummary
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = open).padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PeerIconMiuix(peer)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                row.title.resolve(),
                style = MiuixTheme.textStyles.body1,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            peer.target?.let {
                Text(
                    it,
                    color = color,
                    style = MiuixTheme.textStyles.footnote1.merge(TaildroidDesignTokens.Numerals),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                badges.forEach { CompactPillMiuix(it.label.resolve(), it.tone, it.monospace) }
            }
        }
        if (!peer.isSelf) {
            Column(horizontalAlignment = Alignment.End) {
                StatusTagMiuix(path.label.resolve(), path.tone)
                if (latency != null) {
                    val tone = latency.tone
                    val style = MiuixTheme.textStyles.footnote1
                    val ink = tone?.let { Color(TaildroidDesignTokens.colors(it, LocalTaildroidDarkTheme.current).foreground) } ?: color
                    Text(
                        latency.label.resolve(),
                        color = ink,
                        style = if (tone == null) style else style.merge(TaildroidDesignTokens.Numerals),
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
internal fun PeerIconMiuix(
    peer: Peer,
    online: Boolean = peer.online,
    size: Dp = 40.dp,
) {
    val colors = MiuixTheme.colorScheme
    val accent = TaildroidDesignTokens.colors(StatusTone.INFO, LocalTaildroidDarkTheme.current)
    val accented = peer.isSelf || size > 40.dp
    val background = if (accented) Color(accent.background) else colors.surfaceContainerHigh
    val foreground = if (accented) Color(accent.foreground) else colors.onSurface
    Box(Modifier.size(size).background(background, CircleShape), contentAlignment = Alignment.Center) {
        val icon =
            when (peer.device) {
                PeerDevice.Mobile -> MiuixIcons.Phone
                PeerDevice.Desktop -> MiuixTaildroidIcons.Laptop
                PeerDevice.Server -> MiuixTaildroidIcons.ServerRack
                PeerDevice.Television -> MiuixTaildroidIcons.Television
            }
        Icon(icon, null, Modifier.size(22.dp), tint = foreground)
        Box(
            Modifier
                .align(Alignment.BottomEnd)
                .size(10.dp)
                .background(if (online) Color(0xFF22A45D) else colors.onSurfaceVariantSummary, CircleShape)
                .border(2.dp, colors.surfaceContainer, CircleShape),
        )
    }
}
