package moe.kmou424.taildroid.ui.screen.splittunnel

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.ui.component.material.ExpressiveRow
import moe.kmou424.taildroid.ui.component.material.ExpressiveScaffold
import moe.kmou424.taildroid.ui.component.material.ExpressiveSegments
import moe.kmou424.taildroid.ui.component.material.ExpressiveSwitch
import moe.kmou424.taildroid.ui.component.material.segmentedList
import moe.kmou424.taildroid.ui.theme.TaildroidDesignTokens

@Composable
internal fun SplitTunnelMaterial(
    state: SplitTunnelUiState,
    actions: SplitTunnelActions,
    search: TextFieldState,
) {
    ExpressiveScaffold(stringResource(R.string.split_tunnel), back = actions.back, itemSpacing = 0.dp) {
        item {
            val gap = TaildroidDesignTokens.MaterialSectionGap
            Column(
                Modifier.padding(bottom = gap),
                verticalArrangement = Arrangement.spacedBy(gap),
            ) {
                SplitTunnelNotice(state) { message, color -> Text(message, color = color, style = MaterialTheme.typography.bodySmall) }
                ExpressiveSegments(SplitTunnelMode.entries.map { stringResource(it.label) }, state.mode.ordinal, enabled = state.enabled) {
                    actions.setMode(SplitTunnelMode.entries[it])
                }
                if (state.showPicker) {
                    OutlinedTextField(
                        search,
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text(stringResource(R.string.split_tunnel_search)) },
                        leadingIcon = { Icon(Icons.Rounded.Search, null) },
                        lineLimits = TextFieldLineLimits.SingleLine,
                        enabled = state.enabled,
                        shape = CircleShape,
                    )
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            pluralStringResource(R.plurals.split_tunnel_selected, state.selected.size, state.selected.size),
                            Modifier.weight(1f),
                            style = MaterialTheme.typography.labelLarge,
                        )
                        FilterChip(
                            selected = state.showSystem,
                            onClick = { actions.showSystem(!state.showSystem) },
                            label = { Text(stringResource(R.string.split_tunnel_system)) },
                            enabled = state.enabled,
                        )
                    }
                }
            }
        }
        if (state.showPicker) {
            val apps = state.visibleApps
            if (apps.isEmpty()) {
                item { Text(stringResource(state.emptyPickerMessage()), Modifier.padding(horizontal = 8.dp)) }
            }
            segmentedList(apps.size, key = { apps[it].packageName }) { index ->
                val app = apps[index]
                val checked = app.packageName in state.selected
                ExpressiveRow(
                    index,
                    apps.size,
                    modifier =
                        Modifier.toggleable(checked, enabled = state.enabled, role = Role.Switch) {
                            actions.setPackage(app.packageName, it)
                        },
                    leading = { InstalledAppIcon(app.packageName) },
                    supporting = {
                        Text(stringResource(R.string.split_tunnel_package_uid, app.packageName, app.uid), fontFamily = FontFamily.Monospace)
                    },
                    trailing = { ExpressiveSwitch(checked, change = null, enabled = state.enabled) },
                ) { Text(app.label) }
            }
        }
    }
}
