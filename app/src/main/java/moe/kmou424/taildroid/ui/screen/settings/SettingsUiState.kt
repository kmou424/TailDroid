package moe.kmou424.taildroid.ui.screen.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import moe.kmou424.taildroid.BuildConfig
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.RuntimeState
import moe.kmou424.taildroid.core.ModuleConfig
import moe.kmou424.taildroid.ui.screen.coresettings.magicDnsModeLabel
import moe.kmou424.taildroid.ui.screen.coresettings.tailnetModeLabel
import moe.kmou424.taildroid.ui.screen.overview.daemonSummary
import moe.kmou424.taildroid.ui.screen.overview.exitNodeSummary
import moe.kmou424.taildroid.ui.screen.splittunnel.SplitTunnelMode
import moe.kmou424.taildroid.ui.screen.splittunnel.SplitTunnelUiState
import moe.kmou424.taildroid.ui.theme.AppThemeSettings
import moe.kmou424.taildroid.ui.theme.UiMode

enum class SettingsPage(
    val label: Int,
) {
    Appearance(R.string.appearance),
    Accounts(R.string.accounts),
    CoreSettings(R.string.core_settings),
    ExitNode(R.string.exit_node),
    SplitTunnel(R.string.split_tunnel),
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
                R.string.connection_core,
                listOf(SettingsPage.Accounts, SettingsPage.CoreSettings, SettingsPage.NetworkAccess),
            ),
            SettingsGroup(
                R.string.traffic_routing,
                listOf(SettingsPage.ExitNode, SettingsPage.SplitTunnel, SettingsPage.Subnets),
            ),
            SettingsGroup(R.string.service_diagnostics, listOf(SettingsPage.Runtime, SettingsPage.Netcheck, SettingsPage.Logs)),
            SettingsGroup(R.string.about_section, listOf(SettingsPage.About)),
        )

    @Composable
    fun summary(page: SettingsPage): String? =
        when (page) {
            SettingsPage.Appearance ->
                stringResource(
                    R.string.appearance_summary,
                    stringResource(if (appearance.uiMode == UiMode.Miuix) R.string.miuix else R.string.material),
                    stringResource(appearance.language.label),
                )
            SettingsPage.CoreSettings -> coreSettingsSummary(LocalResources.current::getString)
            SettingsPage.ExitNode -> exitNodeSummary(runtime)
            SettingsPage.SplitTunnel -> splitTunnelSummary()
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

    internal fun coreSettingsSummary(label: (Int) -> String): String {
        val config = runtime.module?.config ?: ModuleConfig()
        val tailnet = label(R.string.tailnet_mode_summary).format(label(tailnetModeLabel(config.tunMode)))
        val prefs = runtime.preferences ?: return tailnet
        val dnsMode = if (prefs.acceptDns) magicDnsModeLabel(config.effectiveDnsMode) else R.string.proxy_off
        val dns = label(R.string.magic_dns_summary).format(label(dnsMode))
        return "$tailnet\n$dns"
    }

    @Composable
    private fun splitTunnelSummary(): String {
        val split = SplitTunnelUiState(runtime)
        if (split.unsupported) return stringResource(R.string.unsupported)
        val count = split.selected.size
        return when (split.mode) {
            SplitTunnelMode.Off -> stringResource(R.string.split_tunnel_off)
            SplitTunnelMode.Exclude -> pluralStringResource(R.plurals.split_tunnel_summary_exclude, count, count)
            SplitTunnelMode.Include -> pluralStringResource(R.plurals.split_tunnel_summary_include, count, count)
        }
    }
}

data class SettingsActions(
    val open: (SettingsPage) -> Unit,
)
