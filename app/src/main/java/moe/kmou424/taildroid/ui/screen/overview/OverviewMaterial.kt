package moe.kmou424.taildroid.ui.screen.overview

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import moe.kmou424.taildroid.ModuleHealth
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.ui.component.dialog.ConfirmDialog
import moe.kmou424.taildroid.ui.component.material.ExpressiveScaffold
import moe.kmou424.taildroid.ui.component.material.TonalCard
import moe.kmou424.taildroid.ui.component.statustag.StatusTag
import moe.kmou424.taildroid.ui.resolve
import moe.kmou424.taildroid.ui.theme.StatusTone
import moe.kmou424.taildroid.ui.theme.TaildroidDesignTokens

@Composable
fun OverviewMaterial(
    state: OverviewUiState,
    actions: OverviewActions,
    confirm: Boolean,
) {
    val install = stringResource(if (state.runtime.health == ModuleHealth.Mismatch) R.string.update_module else R.string.install_module)
    ExpressiveScaffold(
        title = stringResource(R.string.overview),
        refreshing = state.runtime.refreshing,
        refresh = actions.refresh,
        overlay = {
            if (confirm) ConfirmDialog(install, stringResource(R.string.confirm_install), install, actions.dismissInstall, actions.install)
        },
    ) {
        state.healthMessage?.let { message ->
            item {
                TonalCard {
                    StatusTag(stringResource(R.string.module_health), StatusTone.WARNING)
                    Text(message.resolve())
                    if (!state.runtime.installable &&
                        state.runtime.health == ModuleHealth.Missing
                    ) {
                        Text(stringResource(R.string.module_unbundled))
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (state.canInstall) FilledTonalButton(actions.askInstall, enabled = !state.runtime.busy) { Text(install) }
                        TextButton(actions.doctor) { Text(stringResource(R.string.doctor)) }
                    }
                }
            }
        }
        item {
            TonalCard(hero = true) {
                StatusTag(state.path.label.resolve(), state.path.tone)
                Text(stringResource(state.title), style = MaterialTheme.typography.headlineLarge)
                state.runtime.tailscale
                    ?.tailnet
                    ?.name
                    ?.takeIf(
                        String::isNotBlank,
                    )?.let { Text(it, style = MaterialTheme.typography.titleMedium) }
                state.self
                    ?.dnsName
                    ?.trimEnd('.')
                    ?.takeIf(String::isNotBlank)
                    ?.let { Text(it) }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    state.self?.ips.orEmpty().forEach { ip ->
                        AssistChip(onClick = { actions.copy(ip) }, label = { Text(ip, style = TaildroidDesignTokens.Numerals) })
                    }
                }
                Button(
                    onClick = actions.power,
                    enabled = state.powerEnabled,
                    modifier = Modifier.heightIn(min = TaildroidDesignTokens.TouchTarget),
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Filled.PowerSettingsNew, null)
                        Text(stringResource(state.powerLabel))
                    }
                }
                state.authUrl?.let { auth ->
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilledTonalButton(onClick = { actions.open(auth) }) { Text(stringResource(R.string.open_auth)) }
                        TextButton(onClick = { actions.copy(auth) }) { Text(stringResource(R.string.copy_auth)) }
                    }
                }
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                overviewMeters(state, actions).chunked(2).forEach { meters ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        meters.forEach { meter ->
                            val item = Modifier.weight(1f).heightIn(min = 96.dp)
                            TonalCard(
                                meter.select?.let {
                                    item
                                        .clip(
                                            androidx.compose.foundation.shape
                                                .RoundedCornerShape(20.dp),
                                        ).clickable(onClick = it)
                                }
                                    ?: item,
                            ) {
                                Text(meter.title, style = MaterialTheme.typography.labelLarge)
                                Text(meter.value, style = MaterialTheme.typography.titleMedium.merge(TaildroidDesignTokens.Numerals))
                            }
                        }
                    }
                }
            }
        }
        item {
            TonalCard(Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.runtime), style = MaterialTheme.typography.titleLarge)
                Text(state.module?.tailscaleVersion ?: stringResource(R.string.unavailable))
                state.module?.daemonPid?.let { Text(stringResource(R.string.daemon_pid, it), style = TaildroidDesignTokens.Numerals) }
                FilledTonalButton(
                    actions.restart,
                    enabled = !state.runtime.busy && state.module != null,
                ) { Text(stringResource(R.string.restart_daemon)) }
                Text(stringResource(R.string.standby))
                StatusTag(stringResource(R.string.standard_always_on), StatusTone.NEUTRAL)
            }
        }
    }
}
