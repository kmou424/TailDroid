package moe.kmou424.taildroid.ui.screen.runtime

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Rule
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeveloperBoard
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Nightlight
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.ui.component.PageAction
import moe.kmou424.taildroid.ui.component.SemanticHero
import moe.kmou424.taildroid.ui.component.material.ExpressiveRow
import moe.kmou424.taildroid.ui.component.material.ExpressiveScaffold
import moe.kmou424.taildroid.ui.component.material.ExpressiveSettingsGroup
import moe.kmou424.taildroid.ui.component.material.MaterialOverflowMenu
import moe.kmou424.taildroid.ui.component.material.ModuleHealthBannerMaterial
import moe.kmou424.taildroid.ui.component.material.SegmentedList
import moe.kmou424.taildroid.ui.component.resolvedColorMode
import moe.kmou424.taildroid.ui.component.statustag.StatusTagMaterial
import moe.kmou424.taildroid.ui.resolve
import moe.kmou424.taildroid.ui.theme.StatusTone
import moe.kmou424.taildroid.ui.theme.TaildroidDesignTokens
import moe.kmou424.taildroid.ui.theme.UiMode

@Composable
fun RuntimeMaterial(
    state: RuntimeUiState,
    actions: RuntimeActions,
) {
    ExpressiveScaffold(
        stringResource(R.string.runtime),
        back = actions.back,
        refreshing = state.runtime.busy || state.runtime.refreshing,
        refresh = actions.refresh,
        actions = {
            MaterialOverflowMenu(
                buildList {
                    add(
                        PageAction(
                            stringResource(R.string.restart_daemon),
                            Icons.Rounded.Refresh,
                            state.canManageDaemon,
                            run = actions.restart,
                        ),
                    )
                    add(
                        PageAction(
                            stringResource(R.string.recheck_environment),
                            Icons.Rounded.CheckCircle,
                            state.canManageDaemon,
                            run = actions.check,
                        ),
                    )
                    if (state.canInstallModule) {
                        add(
                            PageAction(
                                stringResource(state.installLabel),
                                Icons.Rounded.Download,
                                !state.runtime.busy,
                                run = actions.askInstall,
                            ),
                        )
                    }
                    if (state.canRebootForModule) {
                        add(
                            PageAction(
                                stringResource(R.string.reboot_device),
                                Icons.Rounded.PowerSettingsNew,
                                !state.runtime.busy,
                                run = actions.askReboot,
                            ),
                        )
                    }
                },
            )
        },
        overlay = { RuntimeActionDialog(state, actions) },
    ) {
        state.moduleNotice?.let { notice ->
            item { ModuleHealthBannerMaterial(notice, state.moduleNoticeAction(actions)) }
        }
        item {
            val palette = TaildroidDesignTokens.hero(state.heroKind, resolvedColorMode(), UiMode.Material)
            SemanticHero(
                palette,
                RoundedCornerShape(28.dp),
                RoundedCornerShape(16.dp),
                46.dp,
                20.dp,
                icon = { Icon(Icons.Rounded.Memory, null, tint = palette.icon) },
                title = {
                    Text(
                        stringResource(state.daemonTitle),
                        color = palette.foreground,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                },
                tag = { StatusTagMaterial(stringResource(state.daemonLabel), state.daemonTone) },
                subtitle = {
                    val style = MaterialTheme.typography.bodySmall
                    Column {
                        state.daemonIdentity()?.let {
                            Text(it, color = palette.summary, style = style.merge(TaildroidDesignTokens.Numerals))
                        }
                        Text(stringResource(state.socketLabel), color = palette.summary, style = style)
                        state.moduleVersions.forEach {
                            Text(it.resolve(), color = palette.summary, style = style.merge(TaildroidDesignTokens.Numerals))
                        }
                    }
                },
            )
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    stringResource(R.string.session_standby),
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.labelLarge,
                )
                SegmentedList(2) { index ->
                    if (index == 0) {
                        ExpressiveRow(
                            0,
                            2,
                            leading = { Icon(Icons.Rounded.SwapVert, null) },
                            trailing = {
                                Text(
                                    state.sessionTraffic(),
                                    style = MaterialTheme.typography.bodySmall.merge(TaildroidDesignTokens.Numerals),
                                )
                            },
                        ) { Text(stringResource(R.string.traffic)) }
                    } else {
                        ExpressiveRow(
                            1,
                            2,
                            leading = { Icon(Icons.Rounded.Nightlight, null) },
                            trailing = { StatusTagMaterial(stringResource(R.string.standard_always_on), StatusTone.NEUTRAL) },
                        ) { Text(stringResource(R.string.standby)) }
                    }
                }
            }
        }
        item {
            val rows = state.capabilityRows
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    stringResource(R.string.device_capabilities),
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.labelLarge,
                )
                SegmentedList(rows.size) { index ->
                    val row = rows[index]
                    ExpressiveRow(
                        index,
                        rows.size,
                        leading = { Icon(row.materialIcon(), null) },
                        supporting = row.detail?.let { { Text(it.resolve(), fontFamily = FontFamily.Monospace) } },
                        trailing = { StatusTagMaterial(stringResource(row.status), row.tone) },
                    ) { Text(stringResource(row.title)) }
                }
            }
        }
        item { ExpressiveSettingsGroup(state.environment(actions)) }
    }
}

private fun CapabilityRow.materialIcon() =
    when (title) {
        R.string.capability_tun -> Icons.Rounded.Memory
        R.string.doctor_wireguard -> Icons.Rounded.DeveloperBoard
        R.string.split_tunnel_uid -> Icons.AutoMirrored.Rounded.Rule
        R.string.capability_hot_reload -> Icons.Rounded.Bolt
        R.string.capability_ipv6 -> Icons.Rounded.Public
        else -> Icons.Rounded.Sensors
    }
