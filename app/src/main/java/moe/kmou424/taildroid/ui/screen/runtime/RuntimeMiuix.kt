package moe.kmou424.taildroid.ui.screen.runtime

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.ui.component.PageAction
import moe.kmou424.taildroid.ui.component.SemanticBanner
import moe.kmou424.taildroid.ui.component.SemanticHero
import moe.kmou424.taildroid.ui.component.miuix.MiuixDialog
import moe.kmou424.taildroid.ui.component.miuix.MiuixDialogAction
import moe.kmou424.taildroid.ui.component.miuix.MiuixOverflowMenu
import moe.kmou424.taildroid.ui.component.miuix.MiuixPageIconButton
import moe.kmou424.taildroid.ui.component.miuix.MiuixPageScaffold
import moe.kmou424.taildroid.ui.component.miuix.MiuixSettingGroup
import moe.kmou424.taildroid.ui.component.miuix.MiuixSettingsGroup
import moe.kmou424.taildroid.ui.component.miuix.MiuixTaildroidIcons
import moe.kmou424.taildroid.ui.component.resolvedColorMode
import moe.kmou424.taildroid.ui.component.statustag.StatusTagMiuix
import moe.kmou424.taildroid.ui.resolve
import moe.kmou424.taildroid.ui.theme.StatusTone
import moe.kmou424.taildroid.ui.theme.TaildroidDesignTokens
import moe.kmou424.taildroid.ui.theme.UiMode
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.ChevronForward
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
            if (state.hasUnsavedChanges) {
                MiuixPageIconButton(
                    MiuixTaildroidIcons.CheckCircle,
                    stringResource(R.string.save),
                    actions.askSave,
                    enabled = state.canManageDaemon,
                )
            }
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
                },
            )
        },
        overlay = {
            RuntimeInstallDialog(state, actions)
            RuntimeChangesDialogMiuix(state, actions)
        },
    ) {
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
                    }
                },
            )
        }
        if (state.hasUnsavedChanges) {
            item {
                val palette = TaildroidDesignTokens.banner(StatusTone.WARNING, resolvedColorMode())
                SemanticBanner(
                    palette,
                    RoundedCornerShape(16.dp),
                    CircleShape,
                    actions.askSave,
                    icon = { Icon(MiuixTaildroidIcons.Info, null, tint = palette.foreground) },
                    title = {
                        Text(stringResource(R.string.runtime_unsaved), color = palette.foreground, fontWeight = FontWeight.SemiBold)
                    },
                    summary = { Text(state.pendingSummary(), color = palette.summary, style = MiuixTheme.textStyles.footnote1) },
                    chevron = { Icon(MiuixIcons.ChevronForward, null, tint = palette.summary) },
                )
            }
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
        item { MiuixSettingsGroup(state.behavior(actions)) }
        if (state.available || state.hasUnsavedChanges) {
            item { MiuixSettingsGroup(state.proxies(actions)) }
        }
        item { MiuixSettingsGroup(state.environment(actions)) }
    }
}

@Composable
private fun RuntimeChangesDialogMiuix(
    state: RuntimeUiState,
    actions: RuntimeActions,
) {
    val dialog = state.dialog ?: return
    val listenKey = dialog.listenKey
    if (listenKey != null) {
        val field = rememberTextFieldState(state.listenAddress)
        val error = state.listenError(field.text.toString())
        MiuixDialog(
            title = stringResource(runtimeSettingLabel(listenKey)),
            dismiss = actions.dismissDialog,
            summary = stringResource(R.string.proxy_disable_hint),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TextField(
                    state = field,
                    modifier = Modifier.fillMaxWidth(),
                    label = dialog.placeholder,
                    useLabelAsPlaceholder = true,
                    lineLimits = TextFieldLineLimits.SingleLine,
                )
                if (error != null) {
                    Text(
                        stringResource(error),
                        color = MiuixTheme.colorScheme.error,
                        style = MiuixTheme.textStyles.footnote1,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MiuixDialogAction(stringResource(R.string.cancel), actions.dismissDialog, Modifier.weight(1f))
                    TextButton(
                        stringResource(R.string.done),
                        { actions.stageListen(field.text.toString()) },
                        Modifier.weight(1f),
                        enabled = error == null,
                    )
                }
            }
        }
    } else if (state.hasUnsavedChanges) {
        val leaving = dialog == RuntimeDialog.Unsaved
        MiuixDialog(
            title = stringResource(if (leaving) R.string.runtime_unsaved else state.saveLabel),
            dismiss = actions.dismissDialog,
            summary = state.pendingSummary(),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(
                    stringResource(state.saveLabel),
                    actions.confirmSave,
                    Modifier.fillMaxWidth(),
                    enabled = state.canManageDaemon,
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                )
                if (leaving) {
                    MiuixDialogAction(stringResource(R.string.runtime_discard), actions.discardAndBack, Modifier.fillMaxWidth())
                }
                MiuixDialogAction(
                    stringResource(if (leaving) R.string.runtime_keep_editing else R.string.cancel),
                    actions.dismissDialog,
                    Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

private fun CapabilityRow.miuixIcon() =
    when (title) {
        R.string.kernel_tun -> MiuixTaildroidIcons.Chip
        R.string.doctor_wireguard -> MiuixTaildroidIcons.Shield
        R.string.split_tunnel_uid -> MiuixTaildroidIcons.MeshNodes
        R.string.capability_hot_reload -> MiuixTaildroidIcons.Bolt
        R.string.capability_ipv6 -> MiuixTaildroidIcons.Globe
        else -> MiuixTaildroidIcons.Standby
    }
