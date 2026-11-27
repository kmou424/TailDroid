package moe.kmou424.taildroid.ui.screen.overview

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.kmou424.taildroid.ModuleHealth
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.ui.component.dialog.ConfirmDialog
import moe.kmou424.taildroid.ui.component.miuix.MiuixPageScaffold
import moe.kmou424.taildroid.ui.component.miuix.MiuixSettingGroup
import moe.kmou424.taildroid.ui.component.statustag.StatusTagMiuix
import moe.kmou424.taildroid.ui.resolve
import moe.kmou424.taildroid.ui.theme.LocalTaildroidDarkTheme
import moe.kmou424.taildroid.ui.theme.StatusTone
import moe.kmou424.taildroid.ui.theme.TaildroidDesignTokens
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.CloudFill
import top.yukonga.miuix.kmp.icon.extended.Copy
import top.yukonga.miuix.kmp.icon.extended.Link
import top.yukonga.miuix.kmp.icon.extended.Location
import top.yukonga.miuix.kmp.icon.extended.Lock
import top.yukonga.miuix.kmp.icon.extended.MindMap
import top.yukonga.miuix.kmp.icon.extended.Ok
import top.yukonga.miuix.kmp.icon.extended.Tasks
import top.yukonga.miuix.kmp.icon.extended.Theme
import top.yukonga.miuix.kmp.preference.ArrowPreference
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
        actions = { IconButton(onClick = actions.appearance) { Icon(MiuixIcons.Theme, stringResource(R.string.appearance)) } },
        overlay = {
            if (confirm) ConfirmDialog(install, stringResource(R.string.confirm_install), install, actions.dismissInstall, actions.install)
        },
    ) {
        state.healthMessage?.let { message ->
            item {
                Card(Modifier.fillMaxWidth(), insideMargin = PaddingValues(16.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        StatusTagMiuix(stringResource(R.string.module_health), StatusTone.WARNING)
                        Text(message.resolve(), style = MiuixTheme.textStyles.body2)
                        if (!state.runtime.installable && state.runtime.health == ModuleHealth.Missing) {
                            Text(stringResource(R.string.module_unbundled))
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (state.canInstall) TextButton(install, actions.askInstall, enabled = !state.runtime.busy)
                            TextButton(stringResource(R.string.runtime), actions.runtime)
                        }
                    }
                }
            }
        }
        item { StatusCardMiuix(state, actions) }
        item {
            val peers = state.runtime.peers
            val ips = state.self?.ips.orEmpty()
            Card(Modifier.fillMaxWidth(), insideMargin = PaddingValues(16.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SummaryMiuix(
                        MiuixIcons.Link,
                        stringResource(R.string.tailscale_ip),
                        ips.joinToString("\n").ifEmpty { stringResource(R.string.unavailable) },
                        action = if (ips.isEmpty()) null else ({ actions.copy(ips.joinToString("\n")) }),
                        copy = true,
                    )
                    SummaryMiuix(
                        MiuixIcons.MindMap,
                        stringResource(R.string.online_peers),
                        stringResource(R.string.online_ratio, peers.count { it.online }, peers.size),
                        actions.peers,
                    )
                    SummaryMiuix(MiuixIcons.Location, stringResource(R.string.exit_node), exitNodeSummary(state.runtime), actions.exitNode)
                }
            }
        }
        item {
            SmallTitle(stringResource(R.string.network_service))
            MiuixSettingGroup {
                ArrowPreference(
                    stringResource(R.string.network_path),
                    summary = networkPath(state),
                    startAction = { Icon(MiuixIcons.CloudFill, null) },
                    onClick = actions.netcheck,
                )
                ArrowPreference(
                    stringResource(R.string.runtime),
                    summary = daemonSummary(state.runtime),
                    startAction = { Icon(MiuixIcons.Tasks, null) },
                    onClick = actions.runtime,
                )
            }
        }
    }
}

@Composable
private fun SummaryMiuix(
    icon: ImageVector,
    title: String,
    value: String,
    action: (() -> Unit)?,
    copy: Boolean = false,
) {
    val modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
    Row(
        if (action == null) modifier else modifier.clickable(onClick = action),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(24.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold)
            Text(value, style = MiuixTheme.textStyles.body2.merge(TaildroidDesignTokens.Numerals))
        }
        if (copy && action != null) Icon(MiuixIcons.Copy, stringResource(R.string.copy), Modifier.size(20.dp))
    }
}

@Composable
private fun StatusCardMiuix(
    state: OverviewUiState,
    actions: OverviewActions,
) {
    val running = state.backend == "Running"
    val dark = LocalTaildroidDarkTheme.current
    val colors = MiuixTheme.colorScheme
    val container = if (running) Color(if (dark) 0xFF1A3825 else 0xFFDFFAE4) else colors.surfaceContainer
    val foreground = if (running) Color(if (dark) 0xFFD7F9E2 else 0xFF0F3D20) else colors.onSurfaceContainer
    Card(
        Modifier.fillMaxWidth(),
        insideMargin = PaddingValues(18.dp),
        cornerRadius = 20.dp,
        colors = CardDefaults.defaultColors(color = container),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                val icon =
                    if (running) {
                        MiuixIcons.Ok
                    } else if (state.needsLogin) {
                        MiuixIcons.Lock
                    } else {
                        MiuixIcons.CloudFill
                    }
                Icon(icon, null, Modifier.size(30.dp), tint = foreground)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(state.title), color = foreground, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
                    state.self?.dnsName?.trimEnd('.')?.takeIf(String::isNotBlank)?.let {
                        Text(it, color = foreground, style = MiuixTheme.textStyles.body2)
                    }
                    StatusTagMiuix(state.path.label.resolve(), state.path.tone)
                }
            }
            Button(
                actions.power,
                Modifier.fillMaxWidth(),
                enabled = state.powerEnabled,
                cornerRadius = ButtonDefaults.CornerRadius,
                minHeight = 48.dp,
                colors = ButtonDefaults.buttonColorsPrimary(),
            ) { Text(stringResource(state.powerLabel)) }
            state.authUrl?.let { auth ->
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(stringResource(R.string.open_auth), { actions.open(auth) })
                    TextButton(stringResource(R.string.copy_auth), { actions.copy(auth) })
                }
            }
        }
    }
}
