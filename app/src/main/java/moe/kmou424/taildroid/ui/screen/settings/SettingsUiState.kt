package moe.kmou424.taildroid.ui.screen.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import moe.kmou424.taildroid.BuildConfig
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.RuntimeState
import moe.kmou424.taildroid.ui.screen.overview.daemonSummary
import moe.kmou424.taildroid.ui.screen.overview.exitNodeSummary
import moe.kmou424.taildroid.ui.theme.AppThemeSettings
import moe.kmou424.taildroid.ui.theme.UiMode

enum class SettingsPage(
    val label: Int,
) {
    Appearance(R.string.appearance),
    Accounts(R.string.accounts),
    ExitNode(R.string.exit_node),
    Subnets(R.string.subnet_routes),
    NetworkAccess(R.string.network_access),
    Runtime(R.string.runtime),
    Netcheck(R.string.netcheck),
    Logs(R.string.logs),
    About(R.string.about),
}

data class SettingsGroup(
    val label: Int,
    val pages: List<SettingsPage>,
)

data class SettingsUiState(
    val runtime: RuntimeState,
    val appearance: AppThemeSettings,
) {
    val groups =
        listOf(
            SettingsGroup(R.string.personalization, listOf(SettingsPage.Appearance)),
            SettingsGroup(
                R.string.tailscale_section,
                listOf(SettingsPage.Accounts, SettingsPage.ExitNode, SettingsPage.Subnets, SettingsPage.NetworkAccess),
            ),
            SettingsGroup(R.string.service_diagnostics, listOf(SettingsPage.Runtime, SettingsPage.Netcheck, SettingsPage.Logs)),
            SettingsGroup(R.string.about_section, listOf(SettingsPage.About)),
        )

    @Composable
    fun summary(page: SettingsPage): String? =
        when (page) {
            SettingsPage.Appearance ->
                stringResource(
                    R.string.daemon_summary,
                    stringResource(if (appearance.uiMode == UiMode.Miuix) R.string.miuix else R.string.material),
                    stringResource(appearance.language.label),
                )
            SettingsPage.ExitNode -> exitNodeSummary(runtime)
            SettingsPage.Subnets ->
                runtime.preferences?.let { preferences ->
                    stringResource(
                        R.string.subnet_summary,
                        stringResource(if (preferences.acceptRoutes) R.string.yes else R.string.no),
                        preferences.advertiseRoutes
                            .orEmpty()
                            .joinToString()
                            .ifEmpty { stringResource(R.string.none) },
                    )
                }
            SettingsPage.Runtime -> daemonSummary(runtime)
            SettingsPage.About -> "v${BuildConfig.VERSION_NAME}"
            else -> null
        }
}

data class SettingsActions(
    val open: (SettingsPage) -> Unit,
)
