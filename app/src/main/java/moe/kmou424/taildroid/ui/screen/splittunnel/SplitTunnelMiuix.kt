package moe.kmou424.taildroid.ui.screen.splittunnel

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.ui.component.miuix.MiuixPageScaffold
import moe.kmou424.taildroid.ui.component.miuix.MiuixSettingGroup
import moe.kmou424.taildroid.ui.theme.TaildroidDesignTokens
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.TabRowWithContour
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Search
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun SplitTunnelMiuix(
    state: SplitTunnelUiState,
    actions: SplitTunnelActions,
    search: TextFieldState,
) {
    MiuixPageScaffold(stringResource(R.string.split_tunnel), back = actions.back, itemSpacing = 0.dp) {
        item {
            Column(
                Modifier.padding(bottom = TaildroidDesignTokens.MiuixGutter),
                verticalArrangement = Arrangement.spacedBy(TaildroidDesignTokens.MiuixGutter),
            ) {
                SplitTunnelNotice(state) { message, color -> Text(message, color = color, style = MiuixTheme.textStyles.footnote1) }
                TabRowWithContour(
                    SplitTunnelMode.entries.map { stringResource(it.label) },
                    state.mode.ordinal,
                    { if (state.enabled) actions.setMode(SplitTunnelMode.entries[it]) },
                    modifier =
                        if (state.enabled) {
                            Modifier
                        } else {
                            Modifier.alpha(0.45f).clearAndSetSemantics { disabled() }
                        },
                )
                if (state.showPicker) {
                    TextField(
                        search,
                        modifier = Modifier.fillMaxWidth(),
                        label = stringResource(R.string.split_tunnel_search),
                        leadingIcon = { Icon(MiuixIcons.Search, null) },
                        enabled = state.enabled,
                        lineLimits = TextFieldLineLimits.SingleLine,
                    )
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            pluralStringResource(R.plurals.split_tunnel_selected, state.selected.size, state.selected.size),
                            Modifier.weight(1f),
                            style = MiuixTheme.textStyles.footnote1,
                        )
                        Row(
                            Modifier
                                .toggleable(
                                    state.showSystem,
                                    enabled = state.enabled,
                                    role = Role.Switch,
                                    onValueChange = actions.showSystem,
                                ).padding(vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(stringResource(R.string.split_tunnel_system), style = MiuixTheme.textStyles.footnote1)
                            Switch(state.showSystem, onCheckedChange = null, enabled = state.enabled)
                        }
                    }
                }
            }
        }
        if (state.showPicker) {
            if (state.visibleApps.isEmpty()) {
                item { Text(stringResource(state.emptyPickerMessage()), Modifier.padding(horizontal = 8.dp)) }
            }
            itemsIndexed(state.visibleApps, key = { _, app -> app.packageName }) { index, app ->
                val top = if (index == 0) 16.dp else 0.dp
                val bottom = if (index == state.visibleApps.lastIndex) 16.dp else 0.dp
                MiuixSettingGroup(
                    modifier = Modifier.clip(RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom)),
                    cornerRadius = 0.dp,
                ) {
                    val checked = app.packageName in state.selected
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .toggleable(
                                checked,
                                enabled = state.enabled,
                                role = Role.Switch,
                                onValueChange = { actions.setPackage(app.packageName, it) },
                            ).padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        InstalledAppIcon(app.packageName)
                        Column(Modifier.weight(1f)) {
                            Text(app.label, style = MiuixTheme.textStyles.body1)
                            Text(
                                stringResource(R.string.split_tunnel_package_uid, app.packageName, app.uid),
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                style = MiuixTheme.textStyles.footnote1,
                                fontFamily = FontFamily.Monospace,
                            )
                        }
                        Switch(checked, onCheckedChange = null, enabled = state.enabled)
                    }
                }
            }
        }
    }
}
