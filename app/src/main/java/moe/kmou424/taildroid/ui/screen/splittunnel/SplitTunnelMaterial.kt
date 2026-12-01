package moe.kmou424.taildroid.ui.screen.splittunnel

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SearchBar
import androidx.compose.material3.SearchBarDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.ui.component.material.ExpressiveRow
import moe.kmou424.taildroid.ui.component.material.ExpressiveScaffold
import moe.kmou424.taildroid.ui.component.material.MaterialEmptyState
import moe.kmou424.taildroid.ui.component.material.MaterialPageIconButton
import moe.kmou424.taildroid.ui.component.material.segmentedList
import moe.kmou424.taildroid.ui.component.statustag.CompactPillMaterial
import moe.kmou424.taildroid.ui.theme.StatusTone
import moe.kmou424.taildroid.ui.theme.TaildroidDesignTokens

@Composable
internal fun SplitTunnelMaterial(
    state: SplitTunnelUiState,
    actions: SplitTunnelActions,
    query: String,
    onQueryChange: (String) -> Unit,
) {
    val gap = TaildroidDesignTokens.MaterialSectionGap
    ExpressiveScaffold(
        stringResource(R.string.split_tunnel),
        back = actions.back,
        refreshing = state.refreshing,
        refresh = actions.refresh,
        actions = { SplitTunnelOverflow(state, actions.showSystem) },
        itemSpacing = 0.dp,
    ) {
        item {
            Column(Modifier.padding(bottom = gap), verticalArrangement = Arrangement.spacedBy(gap)) {
                SplitTunnelNotice(
                    state,
                    icon = { color ->
                        val icon = if (state.noticeTone == StatusTone.WARNING) Icons.Rounded.Warning else Icons.Rounded.Info
                        Icon(icon, null, Modifier.size(18.dp), tint = color)
                    },
                ) { message, color -> Text(message, color = color, style = MaterialTheme.typography.bodySmall) }
                SplitTunnelModePreference(state, actions.setMode)
                if (state.showPicker) {
                    SplitTunnelSearch(query, onQueryChange)
                    SplitTunnelSelectionCount(state)
                } else if (state.mode == SplitTunnelMode.Off) {
                    MaterialEmptyState(
                        Icons.Rounded.Block,
                        R.string.split_tunnel_off_title,
                        R.string.split_tunnel_off_hint,
                        tone = StatusTone.NEUTRAL,
                        helperMaxLines = Int.MAX_VALUE,
                    )
                }
            }
        }
        if (state.showPicker) {
            val apps = state.visibleApps
            if (apps.isEmpty()) {
                item {
                    MaterialEmptyState(Icons.Rounded.Info, state.emptyPickerMessage(), state.emptyPickerHint(), helperMaxLines = 2)
                }
            }
            segmentedList(apps.size, key = { apps[it].storageKey }) { index ->
                val app = apps[index]
                val checked = app.storageKey in state.selected
                ExpressiveRow(
                    index,
                    apps.size,
                    modifier =
                        Modifier.toggleable(checked, enabled = state.enabled, role = Role.Checkbox) {
                            actions.setPackage(app.storageKey, it)
                        },
                    leading = {
                        ProfileAppIcon(app) { mark, color -> Text(mark, color = color, fontSize = 10.sp, fontWeight = FontWeight.Bold) }
                    },
                    supporting = { SplitTunnelAppMetadata(app) },
                    trailing = { Checkbox(checked = checked, onCheckedChange = null, enabled = state.enabled) },
                ) { SplitTunnelAppTitle(app) }
            }
        }
    }
}

@Composable
private fun SplitTunnelOverflow(
    state: SplitTunnelUiState,
    showSystem: (Boolean) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        MaterialPageIconButton(Icons.Rounded.MoreVert, stringResource(R.string.more_actions), { expanded = true })
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                text = {
                    Column {
                        Text(stringResource(R.string.split_tunnel_system))
                        Text(
                            stringResource(R.string.split_tunnel_system_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                trailingIcon = { Checkbox(checked = state.showSystem, onCheckedChange = null) },
                modifier =
                    Modifier.semantics {
                        role = Role.Checkbox
                        toggleableState = ToggleableState(state.showSystem)
                    },
                onClick = { showSystem(!state.showSystem) },
            )
        }
    }
}

@Composable
private fun SplitTunnelModePreference(
    state: SplitTunnelUiState,
    select: (SplitTunnelMode) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        ExpressiveRow(
            0,
            1,
            onClick = if (state.enabled) ({ expanded = true }) else null,
            supporting = { Text(stringResource(state.mode.description)) },
            trailing = {
                val colors = MaterialTheme.colorScheme
                Row(
                    Modifier.background(colors.primaryContainer, CircleShape).padding(horizontal = 10.dp, vertical = 5.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(stringResource(state.mode.label), style = MaterialTheme.typography.labelLarge, color = colors.onPrimaryContainer)
                    Icon(Icons.Rounded.UnfoldMore, null, Modifier.size(18.dp), tint = colors.onPrimaryContainer)
                }
            },
        ) { Text(stringResource(R.string.split_tunnel_mode)) }
        Box(Modifier.align(Alignment.BottomEnd)) {
            DropdownMenu(expanded = expanded && state.enabled, onDismissRequest = { expanded = false }) {
                SplitTunnelMode.entries.forEach { mode ->
                    DropdownMenuItem(
                        text = {
                            Column {
                                Text(stringResource(mode.label))
                                Text(
                                    stringResource(mode.description),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        },
                        trailingIcon = if (mode == state.mode) ({ Icon(Icons.Filled.Check, null) }) else null,
                        onClick = {
                            expanded = false
                            select(mode)
                        },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SplitTunnelSearch(
    query: String,
    onQueryChange: (String) -> Unit,
) {
    val focus = LocalFocusManager.current
    SearchBar(
        inputField = {
            SearchBarDefaults.InputField(
                query = query,
                onQueryChange = onQueryChange,
                onSearch = { focus.clearFocus() },
                expanded = false,
                onExpandedChange = {},
                placeholder = { Text(stringResource(R.string.split_tunnel_search)) },
                leadingIcon = { Icon(Icons.Filled.Search, null) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { onQueryChange("") }) {
                            Icon(Icons.Rounded.Close, stringResource(R.string.clear_search))
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
        },
        expanded = false,
        onExpandedChange = {},
    ) {}
}

@Composable
private fun SplitTunnelSelectionCount(state: SplitTunnelUiState) {
    val style = MaterialTheme.typography.labelMedium
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val selected = state.selected.size
            Text(
                pluralStringResource(R.plurals.split_tunnel_selected, selected, selected),
                Modifier.weight(1f, fill = false),
                style = style,
                color = color,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (state.showSystem) CompactPillMaterial(stringResource(R.string.split_tunnel_system_included), StatusTone.NEUTRAL)
        }
        Text(
            stringResource(R.string.split_tunnel_visible, state.visibleApps.size),
            style = style.merge(TaildroidDesignTokens.Numerals),
            color = color,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
private fun SplitTunnelAppTitle(app: InstalledApp) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            app.label,
            modifier = Modifier.weight(1f, fill = false),
            style = MaterialTheme.typography.titleSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        app.profileKind.label?.let { CompactPillMaterial(stringResource(it), app.profileKind.tone) }
        if (app.isSystem) CompactPillMaterial(stringResource(R.string.split_tunnel_system_badge), StatusTone.NEUTRAL)
    }
}

@Composable
private fun SplitTunnelAppMetadata(app: InstalledApp) {
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    val style = MaterialTheme.typography.bodySmall
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            app.packageName,
            style = style,
            fontFamily = FontFamily.Monospace,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            stringResource(R.string.split_tunnel_uid_value, app.uid),
            style = style.merge(TaildroidDesignTokens.Numerals),
            color = color,
            maxLines = 1,
        )
    }
}
