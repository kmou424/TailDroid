package moe.kmou424.taildroid.ui.screen.overview

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import moe.kmou424.taildroid.ModuleHealth
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.ui.component.dialog.ConfirmDialog
import moe.kmou424.taildroid.ui.component.miuix.MiuixCircleIcon
import moe.kmou424.taildroid.ui.component.miuix.MiuixPageScaffold
import moe.kmou424.taildroid.ui.component.statustag.StatusTag
import moe.kmou424.taildroid.ui.resolve
import moe.kmou424.taildroid.ui.theme.StatusTone
import moe.kmou424.taildroid.ui.theme.TaildroidDesignTokens
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Link
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun OverviewMiuix(
    state: OverviewUiState,
    actions: OverviewActions,
    confirm: Boolean,
) {
    val install = stringResource(if (state.runtime.health == ModuleHealth.Mismatch) R.string.update_module else R.string.install_module)
    MiuixPageScaffold(
        title = stringResource(R.string.overview),
        refreshing = state.runtime.refreshing,
        refresh = actions.refresh,
        overlay = {
            if (confirm) {
                ConfirmDialog(
                    install,
                    stringResource(R.string.confirm_install),
                    install,
                    actions.dismissInstall,
                    actions.install,
                )
            }
        },
    ) {
        state.healthMessage?.let { message ->
            item {
                Card(Modifier.fillMaxWidth()) {
                    StatusTag(stringResource(R.string.module_health), StatusTone.WARNING)
                    Text(message.resolve(), style = MiuixTheme.textStyles.body2)
                    if (!state.runtime.installable &&
                        state.runtime.health == ModuleHealth.Missing
                    ) {
                        Text(stringResource(R.string.module_unbundled))
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (state.canInstall) TextButton(install, actions.askInstall, enabled = !state.runtime.busy)
                        TextButton(stringResource(R.string.doctor), actions.doctor)
                    }
                }
            }
        }
        item {
            Card(Modifier.fillMaxWidth(), colors = CardDefaults.defaultColors(color = MiuixTheme.colorScheme.primaryContainer)) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            stringResource(state.title),
                            Modifier.weight(1f),
                            color = MiuixTheme.colorScheme.onPrimaryContainer,
                            style = MiuixTheme.textStyles.headline1,
                        )
                        MiuixCircleIcon(MiuixIcons.Link)
                    }
                    StatusTag(state.path.label.resolve(), state.path.tone)
                    listOfNotNull(
                        state.runtime.tailscale
                            ?.tailnet
                            ?.name,
                        state.self?.dnsName?.trimEnd('.'),
                    ).filter(String::isNotBlank).forEach {
                        Text(it, color = MiuixTheme.colorScheme.onPrimaryContainer)
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        state.self?.ips.orEmpty().forEach { ip ->
                            TextButton(
                                ip,
                                { actions.copy(ip) },
                                textStyle = TaildroidDesignTokens.Numerals,
                                minHeight = TaildroidDesignTokens.TouchTarget,
                            )
                        }
                    }
                    TextButton(
                        stringResource(state.powerLabel),
                        actions.power,
                        enabled = state.powerEnabled,
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        minHeight = TaildroidDesignTokens.TouchTarget,
                    )
                    state.authUrl?.let { auth ->
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(stringResource(R.string.open_auth), { actions.open(auth) })
                            TextButton(stringResource(R.string.copy_auth), { actions.copy(auth) })
                        }
                    }
                }
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                overviewMeters(state, actions).chunked(2).forEach { meters ->
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        meters.forEach { meter ->
                            Card(Modifier.weight(1f).heightIn(min = 94.dp), onClick = meter.select, showIndication = true) {
                                Text(meter.title, style = MiuixTheme.textStyles.footnote1)
                                Text(meter.value, style = MiuixTheme.textStyles.body1.merge(TaildroidDesignTokens.Numerals))
                            }
                        }
                    }
                }
            }
        }
        item {
            Card(Modifier.fillMaxWidth()) {
                SmallTitle(stringResource(R.string.runtime))
                Text(state.module?.tailscaleVersion ?: stringResource(R.string.unavailable))
                state.module?.daemonPid?.let { Text(stringResource(R.string.daemon_pid, it), style = TaildroidDesignTokens.Numerals) }
                TextButton(stringResource(R.string.restart_daemon), actions.restart, enabled = !state.runtime.busy && state.module != null)
                Text(stringResource(R.string.standby), style = MiuixTheme.textStyles.body2)
                Box { StatusTag(stringResource(R.string.standard_always_on), StatusTone.NEUTRAL) }
            }
        }
    }
}
