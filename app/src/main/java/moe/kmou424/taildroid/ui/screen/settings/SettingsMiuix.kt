package moe.kmou424.taildroid.ui.screen.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.ui.component.miuix.MiuixPageScaffold
import moe.kmou424.taildroid.ui.component.miuix.MiuixSettingGroup
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.CloudFill
import top.yukonga.miuix.kmp.icon.extended.ContactsCircle
import top.yukonga.miuix.kmp.icon.extended.File
import top.yukonga.miuix.kmp.icon.extended.Info
import top.yukonga.miuix.kmp.icon.extended.Link
import top.yukonga.miuix.kmp.icon.extended.Location
import top.yukonga.miuix.kmp.icon.extended.Lock
import top.yukonga.miuix.kmp.icon.extended.Tasks
import top.yukonga.miuix.kmp.icon.extended.Theme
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
        SettingsPage.Appearance -> MiuixIcons.Theme
        SettingsPage.Accounts -> MiuixIcons.ContactsCircle
        SettingsPage.ExitNode -> MiuixIcons.Location
        SettingsPage.Subnets -> MiuixIcons.Link
        SettingsPage.NetworkAccess -> MiuixIcons.Lock
        SettingsPage.Runtime -> MiuixIcons.Tasks
        SettingsPage.Netcheck -> MiuixIcons.CloudFill
        SettingsPage.Logs -> MiuixIcons.File
        SettingsPage.About -> MiuixIcons.Info
    }
