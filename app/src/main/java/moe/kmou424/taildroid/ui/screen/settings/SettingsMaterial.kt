package moe.kmou424.taildroid.ui.screen.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Rule
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.ManageAccounts
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.ui.component.material.ExpressiveRow
import moe.kmou424.taildroid.ui.component.material.ExpressiveScaffold
import moe.kmou424.taildroid.ui.component.material.SegmentedList

@Composable
fun SettingsMaterial(
    state: SettingsUiState,
    actions: SettingsActions,
) {
    ExpressiveScaffold(stringResource(R.string.settings)) {
        state.groups.forEach { group ->
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        stringResource(group.label),
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.labelLarge,
                    )
                    SegmentedList(group.pages.size) { index ->
                        val page = group.pages[index]
                        ExpressiveRow(
                            index,
                            group.pages.size,
                            onClick = { actions.open(page) },
                            leading = { Icon(page.materialIcon(), null) },
                            supporting = state.summary(page)?.let { { Text(it) } },
                            trailing = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null) },
                        ) { Text(stringResource(page.label)) }
                    }
                }
            }
        }
    }
}

private fun SettingsPage.materialIcon() =
    when (this) {
        SettingsPage.Appearance -> Icons.Rounded.Palette
        SettingsPage.Accounts -> Icons.Rounded.ManageAccounts
        SettingsPage.CoreSettings -> Icons.Rounded.Tune
        SettingsPage.ExitNode -> Icons.Rounded.Public
        SettingsPage.SplitTunnel -> Icons.AutoMirrored.Rounded.Rule
        SettingsPage.Subnets -> Icons.Rounded.Route
        SettingsPage.NetworkAccess -> Icons.Rounded.Shield
        SettingsPage.Runtime -> Icons.Rounded.Memory
        SettingsPage.Netcheck -> Icons.Rounded.Bolt
        SettingsPage.Logs -> Icons.Rounded.Terminal
        SettingsPage.About -> Icons.Rounded.Info
    }
