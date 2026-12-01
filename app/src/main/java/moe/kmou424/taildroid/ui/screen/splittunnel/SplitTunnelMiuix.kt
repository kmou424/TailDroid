package moe.kmou424.taildroid.ui.screen.splittunnel

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.ui.component.miuix.MiuixChoice
import moe.kmou424.taildroid.ui.component.miuix.MiuixEmptyState
import moe.kmou424.taildroid.ui.component.miuix.MiuixPageIconButton
import moe.kmou424.taildroid.ui.component.miuix.MiuixPageScaffold
import moe.kmou424.taildroid.ui.component.miuix.MiuixSettingGroup
import moe.kmou424.taildroid.ui.component.miuix.MiuixTaildroidIcons
import moe.kmou424.taildroid.ui.component.statustag.CompactPillMiuix
import moe.kmou424.taildroid.ui.theme.StatusTone
import moe.kmou424.taildroid.ui.theme.TaildroidDesignTokens
import top.yukonga.miuix.kmp.basic.Checkbox
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.InputField
import top.yukonga.miuix.kmp.basic.ListPopupColumn
import top.yukonga.miuix.kmp.basic.PopupPositionProvider
import top.yukonga.miuix.kmp.basic.SearchBar
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.basic.Close
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.window.WindowListPopup

@Composable
internal fun SplitTunnelMiuix(
    state: SplitTunnelUiState,
    actions: SplitTunnelActions,
    query: String,
    onQueryChange: (String) -> Unit,
) {
    val gap = TaildroidDesignTokens.MiuixGutter
    MiuixPageScaffold(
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
                        val icon = if (state.noticeTone == StatusTone.WARNING) MiuixTaildroidIcons.Warning else MiuixTaildroidIcons.Info
                        Icon(icon, null, Modifier.size(18.dp), tint = color)
                    },
                ) { message, color -> Text(message, color = color, style = MiuixTheme.textStyles.footnote1) }
                MiuixSettingGroup(cornerRadius = 18.dp) {
                    MiuixChoice(
                        title = stringResource(R.string.split_tunnel_mode),
                        items = SplitTunnelMode.entries.map { stringResource(it.label) },
                        selected = state.mode.ordinal,
                        summary = stringResource(state.mode.description),
                        enabled = state.enabled,
                    ) { actions.setMode(SplitTunnelMode.entries[it]) }
                }
                if (state.showPicker) {
                    SplitTunnelSearch(query, onQueryChange)
                    SplitTunnelSelectionCount(state)
                } else if (state.mode == SplitTunnelMode.Off) {
                    MiuixEmptyState(
                        MiuixTaildroidIcons.Disabled,
                        R.string.split_tunnel_off_title,
                        R.string.split_tunnel_off_hint,
                        tone = StatusTone.NEUTRAL,
                        helperMaxLines = Int.MAX_VALUE,
                    )
                }
            }
        }
        if (state.showPicker) {
            if (state.visibleApps.isEmpty()) {
                item {
                    MiuixEmptyState(MiuixTaildroidIcons.Disabled, state.emptyPickerMessage(), state.emptyPickerHint(), helperMaxLines = 2)
                }
            }
            itemsIndexed(state.visibleApps, key = { _, app -> app.storageKey }) { index, app ->
                val top = if (index == 0) 18.dp else 0.dp
                val bottom = if (index == state.visibleApps.lastIndex) 18.dp else 0.dp
                MiuixSettingGroup(
                    modifier = Modifier.clip(RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom)),
                    cornerRadius = 0.dp,
                ) {
                    Column {
                        if (index > 0) HorizontalDivider(Modifier.padding(start = 62.dp, end = 14.dp))
                        SplitTunnelAppRow(app, app.storageKey in state.selected, state.enabled, actions.setPackage)
                    }
                }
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
        MiuixPageIconButton(MiuixTaildroidIcons.More, stringResource(R.string.more_actions), { expanded = true })
        WindowListPopup(
            show = expanded,
            alignment = PopupPositionProvider.Align.End,
            enableWindowDim = false,
            onDismissRequest = { expanded = false },
        ) {
            ListPopupColumn {
                Row(
                    Modifier
                        .widthIn(min = 214.dp, max = 280.dp)
                        .toggleable(state.showSystem, role = Role.Checkbox, onValueChange = showSystem)
                        .padding(horizontal = 12.dp, vertical = 11.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.split_tunnel_system))
                        Text(
                            stringResource(R.string.split_tunnel_system_hint),
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            style = MiuixTheme.textStyles.footnote1,
                        )
                    }
                    Checkbox(state = ToggleableState(state.showSystem), onClick = null)
                }
            }
        }
    }
}

@Composable
private fun SplitTunnelSearch(
    query: String,
    onQueryChange: (String) -> Unit,
) {
    val focus = LocalFocusManager.current
    SearchBar(
        inputField = {
            InputField(
                query,
                onQueryChange,
                { focus.clearFocus() },
                false,
                {},
                label = stringResource(R.string.split_tunnel_search),
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { onQueryChange("") }) {
                            Icon(MiuixIcons.Basic.Close, stringResource(R.string.clear_search))
                        }
                    }
                },
            )
        },
        onExpandedChange = {},
    ) {}
}

@Composable
private fun SplitTunnelSelectionCount(state: SplitTunnelUiState) {
    val color = MiuixTheme.colorScheme.onSurfaceVariantSummary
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
                style = MiuixTheme.textStyles.footnote1,
                color = color,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (state.showSystem) CompactPillMiuix(stringResource(R.string.split_tunnel_system_included), StatusTone.NEUTRAL)
        }
        Text(
            stringResource(R.string.split_tunnel_visible, state.visibleApps.size),
            style = MiuixTheme.textStyles.footnote1.merge(TaildroidDesignTokens.Numerals),
            color = color,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
private fun SplitTunnelAppRow(
    app: InstalledApp,
    checked: Boolean,
    enabled: Boolean,
    setPackage: (String, Boolean) -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .toggleable(checked, enabled = enabled, role = Role.Checkbox, onValueChange = { setPackage(app.storageKey, it) })
            .padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ProfileAppIcon(app) { mark, color -> Text(mark, color = color, fontSize = 10.sp, fontWeight = FontWeight.Bold) }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    app.label,
                    modifier = Modifier.weight(1f, fill = false),
                    style = MiuixTheme.textStyles.body1,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                app.profileKind.label?.let { CompactPillMiuix(stringResource(it), app.profileKind.tone) }
                if (app.isSystem) CompactPillMiuix(stringResource(R.string.split_tunnel_system_badge), StatusTone.NEUTRAL)
            }
            val color = MiuixTheme.colorScheme.onSurfaceVariantSummary
            val caption = MiuixTheme.textStyles.footnote1
            Text(
                app.packageName,
                color = color,
                style = caption,
                fontFamily = FontFamily.Monospace,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                stringResource(R.string.split_tunnel_uid_value, app.uid),
                color = color,
                style = caption.merge(TaildroidDesignTokens.Numerals),
                maxLines = 1,
            )
        }
        Checkbox(state = ToggleableState(checked), onClick = null, enabled = enabled)
    }
}
