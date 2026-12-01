package moe.kmou424.taildroid.ui.screen.runtime

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.ui.component.PageAction
import moe.kmou424.taildroid.ui.component.SemanticHero
import moe.kmou424.taildroid.ui.component.miuix.MiuixOverflowMenu
import moe.kmou424.taildroid.ui.component.miuix.MiuixPageScaffold
import moe.kmou424.taildroid.ui.component.miuix.MiuixSettingGroup
import moe.kmou424.taildroid.ui.component.miuix.MiuixSettingsGroup
import moe.kmou424.taildroid.ui.component.miuix.MiuixTaildroidIcons
import moe.kmou424.taildroid.ui.component.miuix.ModuleHealthBannerMiuix
import moe.kmou424.taildroid.ui.component.resolvedColorMode
import moe.kmou424.taildroid.ui.component.statustag.StatusTagMiuix
import moe.kmou424.taildroid.ui.resolve
import moe.kmou424.taildroid.ui.theme.StatusTone
import moe.kmou424.taildroid.ui.theme.TaildroidDesignTokens
import moe.kmou424.taildroid.ui.theme.UiMode
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun RuntimeMiuix(
    state: RuntimeUiState,
    actions: RuntimeActions,
) {
    MiuixPageScaffold(
        stringResource(R.string.runtime),
        back = actions.back,
        refreshing = state.runtime.busy || state.runtime.refreshing,
        refresh = actions.refresh,
        actions = {
            MiuixOverflowMenu(
                buildList {
                    add(
                        PageAction(
                            stringResource(R.string.restart_daemon),
                            MiuixTaildroidIcons.Refresh,
                            state.canManageDaemon,
                            run = actions.restart,
                        ),
                    )
                    add(
                        PageAction(
                            stringResource(R.string.recheck_environment),
                            MiuixTaildroidIcons.CheckCircle,
                            state.canManageDaemon,
                            run = actions.check,
                        ),
                    )
                    if (state.canInstallModule) {
                        add(
                            PageAction(
                                stringResource(state.installLabel),
                                MiuixTaildroidIcons.DownloadArrow,
                                !state.runtime.busy,
                                run = actions.askInstall,
                            ),
                        )
                    }
                    if (state.canRebootForModule) {
                        add(
                            PageAction(
                                stringResource(R.string.reboot_device),
                                MiuixTaildroidIcons.Power,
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
            item { ModuleHealthBannerMiuix(notice, state.moduleNoticeAction(actions)) }
        }
        item {
            val palette = TaildroidDesignTokens.hero(state.heroKind, resolvedColorMode(), UiMode.Miuix)
            SemanticHero(
                palette,
                RoundedCornerShape(20.dp),
                CircleShape,
                44.dp,
                18.dp,
                icon = { Icon(MiuixTaildroidIcons.Chip, null, tint = palette.icon) },
                title = {
                    Text(
                        stringResource(state.daemonTitle),
                        color = palette.foreground,
                        style = MiuixTheme.textStyles.title3,
                        fontWeight = FontWeight.Bold,
                    )
                },
                tag = { StatusTagMiuix(stringResource(state.daemonLabel), state.daemonTone) },
                subtitle = {
                    val style = MiuixTheme.textStyles.footnote1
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
            SmallTitle(stringResource(R.string.session_standby))
            MiuixSettingGroup {
                BasicComponent(
                    title = stringResource(R.string.traffic),
                    startAction = { Icon(MiuixTaildroidIcons.Traffic, null) },
                    endActions = {
                        Text(
                            state.sessionTraffic(),
                            style = MiuixTheme.textStyles.footnote1.merge(TaildroidDesignTokens.Numerals),
                        )
                    },
                )
                BasicComponent(
                    title = stringResource(R.string.standby),
                    startAction = { Icon(MiuixTaildroidIcons.Standby, null) },
                    endActions = { StatusTagMiuix(stringResource(R.string.standard_always_on), StatusTone.NEUTRAL) },
                )
            }
        }
        item {
            SmallTitle(stringResource(R.string.device_capabilities))
            MiuixSettingGroup {
                state.capabilityRows.forEach { row ->
                    BasicComponent(
                        title = stringResource(row.title),
                        summary = row.detail?.resolve(),
                        startAction = { Icon(row.miuixIcon(), null) },
                        endActions = { StatusTagMiuix(stringResource(row.status), row.tone) },
                    )
                }
            }
        }
        item { MiuixSettingsGroup(state.environment(actions)) }
    }
}

private fun CapabilityRow.miuixIcon() =
    when (title) {
        R.string.capability_tun -> MiuixTaildroidIcons.Chip
        R.string.doctor_wireguard -> MiuixTaildroidIcons.Shield
        R.string.split_tunnel_uid -> MiuixTaildroidIcons.MeshNodes
        R.string.capability_hot_reload -> MiuixTaildroidIcons.Bolt
        R.string.capability_ipv6 -> MiuixTaildroidIcons.Globe
        else -> MiuixTaildroidIcons.Standby
    }
