package moe.kmou424.taildroid.ui.screen.peers

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Laptop
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SearchBar
import androidx.compose.material3.SearchBarDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.core.Peer
import moe.kmou424.taildroid.ui.component.material.ExpressiveRow
import moe.kmou424.taildroid.ui.component.material.ExpressiveScaffold
import moe.kmou424.taildroid.ui.component.material.ExpressiveSegments
import moe.kmou424.taildroid.ui.component.material.MaterialEmptyState
import moe.kmou424.taildroid.ui.component.statustag.CompactPillMaterial
import moe.kmou424.taildroid.ui.component.statustag.StatusTagMaterial
import moe.kmou424.taildroid.ui.resolve
import moe.kmou424.taildroid.ui.theme.LocalTaildroidDarkTheme
import moe.kmou424.taildroid.ui.theme.TaildroidDesignTokens

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PeersMaterial(
    state: PeersUiState,
    actions: PeersActions,
    active: Boolean,
) {
    val shown = state.shown
    val listState = rememberLazyListState()
    ProbeVisiblePeers(listState, active, actions)
    val sectionPadding = TaildroidDesignTokens.MaterialSectionGap - ListItemDefaults.SegmentedGap
    ExpressiveScaffold(
        stringResource(R.string.peers),
        refreshing = state.refreshing,
        refresh = actions.refresh,
        itemSpacing = ListItemDefaults.SegmentedGap,
        listState = listState,
    ) {
        item {
            val focus = LocalFocusManager.current
            SearchBar(
                inputField = {
                    SearchBarDefaults.InputField(
                        query = state.query,
                        onQueryChange = actions.search,
                        onSearch = { focus.clearFocus() },
                        expanded = false,
                        onExpandedChange = {},
                        placeholder = { Text(stringResource(R.string.search_peers)) },
                        leadingIcon = { Icon(Icons.Filled.Search, null) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                },
                expanded = false,
                onExpandedChange = {},
                modifier = Modifier.padding(bottom = sectionPadding),
            ) {}
        }
        item {
            Box(Modifier.padding(bottom = sectionPadding)) {
                ExpressiveSegments(PeerFilter.entries.map { stringResource(it.label) }, state.filter.ordinal) {
                    actions.filter(PeerFilter.entries[it])
                }
            }
        }
        if (shown.isEmpty()) item { MaterialEmptyState(Icons.Rounded.Hub, state.emptyTitle, state.emptyHint) }
        itemsIndexed(shown, key = { _, row -> row.peer.id }) { index, row ->
            val peer = row.peer
            val path = state.pathStatus(peer)
            ExpressiveRow(
                index,
                shown.size,
                onClick = { actions.open(peer) },
                leading = { PeerIconMaterial(peer) },
                supporting = {
                    Column {
                        peer.target?.let {
                            Text(
                                it,
                                style = TaildroidDesignTokens.Numerals,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            state.badges(peer).forEach { CompactPillMaterial(it.label.resolve(), it.tone, it.monospace) }
                        }
                    }
                },
                trailing =
                    if (peer.isSelf) {
                        null
                    } else {
                        @Composable {
                            Column(horizontalAlignment = Alignment.End) {
                                StatusTagMaterial(path.label.resolve(), path.tone)
                                state.latencyReadout(peer)?.let { readout ->
                                    val tone = readout.tone
                                    val color =
                                        if (tone == null) {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        } else {
                                            Color(TaildroidDesignTokens.colors(tone, LocalTaildroidDarkTheme.current).foreground)
                                        }
                                    val style = MaterialTheme.typography.labelSmall
                                    Text(
                                        readout.label.resolve(),
                                        color = color,
                                        style = if (tone == null) style else style.merge(TaildroidDesignTokens.Numerals),
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    },
            ) { Text(row.title.resolve(), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
    }
}

@Composable
internal fun PeerIconMaterial(
    peer: Peer,
    online: Boolean = peer.online,
    size: Dp = 40.dp,
) {
    val colors = MaterialTheme.colorScheme
    Box(Modifier.size(size).background(colors.primaryContainer, RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
        val icon =
            when (peer.device) {
                PeerDevice.Mobile -> Icons.Rounded.Smartphone
                PeerDevice.Desktop -> Icons.Rounded.Laptop
                PeerDevice.Server -> Icons.Rounded.Dns
                PeerDevice.Television -> Icons.Rounded.Tv
            }
        Icon(icon, null, Modifier.size(22.dp), tint = colors.onPrimaryContainer)
        Box(
            Modifier
                .align(Alignment.BottomEnd)
                .size(10.dp)
                .background(if (online) Color(0xFF22A45D) else colors.outline, CircleShape)
                .border(2.dp, colors.surfaceContainer, CircleShape),
        )
    }
}
