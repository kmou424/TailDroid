package moe.kmou424.taildroid.ui.screen.overview

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import moe.kmou424.taildroid.ModuleHealth
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.ui.component.dialog.ConfirmDialog
import moe.kmou424.taildroid.ui.component.material.ExpressiveRow
import moe.kmou424.taildroid.ui.component.material.ExpressiveScaffold
import moe.kmou424.taildroid.ui.component.material.SegmentedList
import moe.kmou424.taildroid.ui.component.material.TonalCard
import moe.kmou424.taildroid.ui.component.statustag.StatusTagMaterial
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
        actions = {
            FilledTonalIconButton(onClick = actions.appearance) { Icon(Icons.Outlined.Palette, stringResource(R.string.appearance)) }
        },
        overlay = {
            if (confirm) ConfirmDialog(install, stringResource(R.string.confirm_install), install, actions.dismissInstall, actions.install)
        },
    ) {
        state.healthMessage?.let { message ->
            item {
                TonalCard {
                    StatusTagMaterial(stringResource(R.string.module_health), StatusTone.WARNING)
                    Text(message.resolve())
                    if (!state.runtime.installable && state.runtime.health == ModuleHealth.Missing) {
                        Text(stringResource(R.string.module_unbundled))
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (state.canInstall) FilledTonalButton(actions.askInstall, enabled = !state.runtime.busy) { Text(install) }
                        TextButton(actions.runtime) { Text(stringResource(R.string.runtime)) }
                    }
                }
            }
        }
        item { StatusCardMaterial(state, actions) }
        item {
            val peers = state.runtime.peers
            val ips = state.self?.ips.orEmpty()
            SegmentedList(3) { index ->
                when (index) {
                    0 ->
                        SummaryMaterial(
                            index,
                            3,
                            Icons.Rounded.Dns,
                            stringResource(R.string.tailscale_ip),
                            ips.joinToString("\n").ifEmpty { stringResource(R.string.unavailable) },
                            action = if (ips.isEmpty()) null else ({ actions.copy(ips.joinToString("\n")) }),
                            copy = true,
                        )
                    1 ->
                        SummaryMaterial(
                            index,
                            3,
                            Icons.Rounded.Hub,
                            stringResource(R.string.online_peers),
                            stringResource(R.string.online_ratio, peers.count { it.online }, peers.size),
                            actions.peers,
                        )
                    else ->
                        SummaryMaterial(
                            index,
                            3,
                            Icons.Rounded.Public,
                            stringResource(R.string.exit_node),
                            exitNodeSummary(state.runtime),
                            actions.exitNode,
                        )
                }
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    stringResource(R.string.network_service),
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.labelLarge,
                )
                SegmentedList(2) { index ->
                    if (index == 0) {
                        SummaryMaterial(
                            index,
                            2,
                            Icons.Rounded.Bolt,
                            stringResource(R.string.network_path),
                            networkPath(state),
                            actions.netcheck,
                        )
                    } else {
                        SummaryMaterial(
                            index,
                            2,
                            Icons.Rounded.Memory,
                            stringResource(R.string.runtime),
                            daemonSummary(state.runtime),
                            actions.runtime,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SummaryMaterial(
    index: Int,
    count: Int,
    icon: ImageVector,
    title: String,
    value: String,
    action: (() -> Unit)?,
    copy: Boolean = false,
) {
    ExpressiveRow(
        index,
        count,
        action,
        leading = { Icon(icon, null) },
        supporting = { Text(value, style = TaildroidDesignTokens.Numerals) },
        trailing =
            action?.let {
                {
                    Icon(
                        if (copy) Icons.Filled.ContentCopy else Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        if (copy) stringResource(R.string.copy) else null,
                    )
                }
            },
    ) { Text(title) }
}

@Composable
private fun StatusCardMaterial(
    state: OverviewUiState,
    actions: OverviewActions,
) {
    val colors = MaterialTheme.colorScheme
    val running = state.backend == "Running"
    TonalCard(
        hero = true,
        container = if (running) colors.primaryContainer else colors.surfaceContainerHigh,
        foreground = if (running) colors.onPrimaryContainer else colors.onSurface,
    ) {
        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Surface(
                Modifier.size(46.dp),
                shape = RoundedCornerShape(16.dp),
                color = if (running) colors.surface.copy(alpha = 0.55f) else colors.surfaceContainerHighest,
                contentColor = if (running) colors.onPrimaryContainer else colors.onSurface,
            ) {
                androidx.compose.foundation.layout.Box(contentAlignment = Alignment.Center) {
                    val icon =
                        when {
                            running -> Icons.Rounded.CheckCircle
                            state.needsLogin -> Icons.Rounded.VpnKey
                            else -> Icons.Rounded.CloudOff
                        }
                    Icon(icon, null)
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(stringResource(state.title), Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
                    StatusTagMaterial(state.path.label.resolve(), state.path.tone)
                }
                state.self
                    ?.dnsName
                    ?.trimEnd('.')
                    ?.takeIf(String::isNotBlank)
                    ?.let { Text(it, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace) }
            }
        }
        Button(actions.power, enabled = state.powerEnabled, shape = CircleShape, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Filled.PowerSettingsNew, null, Modifier.size(18.dp))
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
