package moe.kmou424.taildroid.ui.screen.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.ui.component.miuix.MiuixPageScaffold
import moe.kmou424.taildroid.ui.component.miuix.MiuixSettingGroup
import moe.kmou424.taildroid.ui.component.miuix.MiuixTaildroidIcons
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Info
import top.yukonga.miuix.kmp.icon.extended.Tune
import top.yukonga.miuix.kmp.preference.ArrowPreference

@Composable
fun SettingsMiuix(
    state: SettingsUiState,
    actions: SettingsActions,
) {
    MiuixPageScaffold(stringResource(R.string.settings)) {
        state.groups.forEach { group ->
            item {
                SmallTitle(stringResource(group.label))
                MiuixSettingGroup {
                    group.pages.forEach { page ->
                        ArrowPreference(
                            stringResource(page.label),
                            summary = state.summary(page),
                            startAction = { Icon(page.miuixIcon(), null) },
                            onClick = { actions.open(page) },
                        )
                    }
                }
            }
        }
    }
}

private fun SettingsPage.miuixIcon() =
    when (this) {
        SettingsPage.Appearance -> MiuixTaildroidIcons.Palette
        SettingsPage.Accounts -> MiuixTaildroidIcons.AccountCircle
        SettingsPage.CoreSettings -> MiuixIcons.Tune
        SettingsPage.ExitNode -> MiuixTaildroidIcons.Globe
        SettingsPage.SplitTunnel -> MiuixTaildroidIcons.MeshNodes
        SettingsPage.Subnets -> MiuixTaildroidIcons.Route
        SettingsPage.NetworkAccess -> MiuixTaildroidIcons.Shield
        SettingsPage.Runtime -> MiuixTaildroidIcons.Chip
        SettingsPage.Netcheck -> MiuixTaildroidIcons.Bolt
        SettingsPage.Logs -> MiuixTaildroidIcons.Terminal
        SettingsPage.About -> MiuixIcons.Info
    }
