package moe.kmou424.taildroid.ui.screen.runtime

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Rule
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeveloperBoard
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Nightlight
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.ui.component.PageAction
import moe.kmou424.taildroid.ui.component.SemanticBanner
import moe.kmou424.taildroid.ui.component.SemanticHero
import moe.kmou424.taildroid.ui.component.material.ExpressiveRow
import moe.kmou424.taildroid.ui.component.material.ExpressiveScaffold
import moe.kmou424.taildroid.ui.component.material.ExpressiveSettingsGroup
import moe.kmou424.taildroid.ui.component.material.MaterialOverflowMenu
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
            if (state.hasUnsavedChanges) {
                FilledTonalIconButton(onClick = actions.askSave, enabled = state.canManageDaemon) {
                    Icon(Icons.Rounded.Check, stringResource(R.string.save))
                }
            }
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
                },
            )
        },
        overlay = {
            RuntimeInstallDialog(state, actions)
            RuntimeChangesDialogMaterial(state, actions)
        },
    ) {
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
                    }
                },
            )
        }
        if (state.hasUnsavedChanges) {
            item {
                val palette = TaildroidDesignTokens.banner(StatusTone.WARNING, resolvedColorMode())
                SemanticBanner(
                    palette,
                    RoundedCornerShape(20.dp),
                    RoundedCornerShape(14.dp),
                    actions.askSave,
                    icon = { Icon(Icons.Rounded.Warning, null, tint = palette.foreground) },
                    title = {
                        Text(
                            stringResource(R.string.runtime_unsaved),
                            color = palette.foreground,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                    },
                    summary = { Text(state.pendingSummary(), color = palette.summary, style = MaterialTheme.typography.bodySmall) },
                    chevron = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = palette.summary) },
                )
            }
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
        item { ExpressiveSettingsGroup(state.behavior(actions)) }
        if (state.available || state.hasUnsavedChanges) {
            item { ExpressiveSettingsGroup(state.proxies(actions)) }
        }
        item { ExpressiveSettingsGroup(state.environment(actions)) }
    }
}

@Composable
private fun RuntimeChangesDialogMaterial(
    state: RuntimeUiState,
    actions: RuntimeActions,
) {
    val dialog = state.dialog ?: return
    val listenKey = dialog.listenKey
    if (listenKey != null) {
        val field = rememberTextFieldState(state.listenAddress)
        val error = state.listenError(field.text.toString())
        AlertDialog(
            onDismissRequest = actions.dismissDialog,
            title = { Text(stringResource(runtimeSettingLabel(listenKey))) },
            text = {
                OutlinedTextField(
                    state = field,
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text(dialog.placeholder) },
                    supportingText = { Text(stringResource(error ?: R.string.proxy_disable_hint)) },
                    isError = error != null,
                    lineLimits = TextFieldLineLimits.SingleLine,
                )
            },
            dismissButton = { TextButton(onClick = actions.dismissDialog) { Text(stringResource(R.string.cancel)) } },
            confirmButton = {
                TextButton(onClick = { actions.stageListen(field.text.toString()) }, enabled = error == null) {
                    Text(stringResource(R.string.done))
                }
            },
        )
    } else if (state.hasUnsavedChanges) {
        val leaving = dialog == RuntimeDialog.Unsaved
        AlertDialog(
            onDismissRequest = actions.dismissDialog,
            title = { Text(stringResource(if (leaving) R.string.runtime_unsaved else state.saveLabel)) },
            text = { Text(state.pendingSummary()) },
            confirmButton = {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                    TextButton(onClick = actions.dismissDialog) {
                        Text(stringResource(if (leaving) R.string.runtime_keep_editing else R.string.cancel))
                    }
                    if (leaving) {
                        TextButton(onClick = actions.discardAndBack) { Text(stringResource(R.string.runtime_discard)) }
                    }
                    Button(onClick = actions.confirmSave, enabled = state.canManageDaemon) { Text(stringResource(state.saveLabel)) }
                }
            },
        )
    }
}

private fun CapabilityRow.materialIcon() =
    when (title) {
        R.string.kernel_tun -> Icons.Rounded.Memory
        R.string.doctor_wireguard -> Icons.Rounded.DeveloperBoard
        R.string.split_tunnel_uid -> Icons.AutoMirrored.Rounded.Rule
        R.string.capability_hot_reload -> Icons.Rounded.Bolt
        R.string.capability_ipv6 -> Icons.Rounded.Public
        else -> Icons.Rounded.Sensors
    }
