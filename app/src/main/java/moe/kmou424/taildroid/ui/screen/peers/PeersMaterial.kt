package moe.kmou424.taildroid.ui.screen.peers

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SearchBar
import androidx.compose.material3.SearchBarDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.ui.component.material.ExpressiveScaffold
import moe.kmou424.taildroid.ui.component.statustag.StatusTag
import moe.kmou424.taildroid.ui.pathStatus
import moe.kmou424.taildroid.ui.resolve
import moe.kmou424.taildroid.ui.theme.TaildroidDesignTokens

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PeersMaterial(
    state: PeersUiState,
    actions: PeersActions,
) {
    val shown = state.shown
    ExpressiveScaffold(stringResource(R.string.peers), refreshing = state.refreshing, refresh = actions.refresh) {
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
            ) {}
        }
        item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PeerFilter.entries.forEach { filter ->
                    FilterChip(
                        selected = state.filter == filter,
                        onClick = { actions.filter(filter) },
                        label = { Text(stringResource(filter.label)) },
                    )
                }
            }
        }
        if (shown.isEmpty()) item { Text(stringResource(R.string.empty)) }
        itemsIndexed(shown) { index, peer ->
            val path = peer.pathStatus()
            val top = if (index == 0) 20.dp else 4.dp
            val bottom = if (index == shown.lastIndex) 20.dp else 4.dp
            Surface(
                onClick = { actions.open(peer) },
                color = MaterialTheme.colorScheme.surfaceContainer,
                shape = RoundedCornerShape(top, top, bottom, bottom),
            ) {
                ListItem(
                    headlineContent = { Text(peer.name) },
                    overlineContent = { Text(peer.os) },
                    supportingContent = {
                        peer.target?.let { Text(it, style = TaildroidDesignTokens.Numerals) }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (peer.exitNodeOption) Text(stringResource(R.string.exit_node), style = MaterialTheme.typography.labelSmall)
                            if (!peer.primaryRoutes.isNullOrEmpty()) {
                                Text(
                                    stringResource(R.string.subnets),
                                    style = MaterialTheme.typography.labelSmall,
                                )
                            }
                        }
                    },
                    trailingContent = { StatusTag(path.label.resolve(), path.tone) },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                )
            }
        }
    }
}
