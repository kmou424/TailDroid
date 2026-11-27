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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.kmou424.taildroid.ModuleHealth
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.ui.component.dialog.ConfirmDialog
import moe.kmou424.taildroid.ui.component.miuix.MiuixPageScaffold
import moe.kmou424.taildroid.ui.component.miuix.MiuixSettingGroup
import moe.kmou424.taildroid.ui.component.miuix.MiuixTaildroidIcons
import moe.kmou424.taildroid.ui.component.miuix.supportsMiuixGlass
import moe.kmou424.taildroid.ui.component.statustag.StatusTagMiuix
import moe.kmou424.taildroid.ui.resolve
import moe.kmou424.taildroid.ui.theme.ColorMode
import moe.kmou424.taildroid.ui.theme.ContrastPair
import moe.kmou424.taildroid.ui.theme.LocalTaildroidColorMode
import moe.kmou424.taildroid.ui.theme.LocalTaildroidDarkTheme
import moe.kmou424.taildroid.ui.theme.StatusTone
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.ChevronForward
import top.yukonga.miuix.kmp.icon.extended.Copy
import top.yukonga.miuix.kmp.icon.extended.Lock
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
        actions = {
            val icon: @Composable () -> Unit = { Icon(MiuixTaildroidIcons.Palette, stringResource(R.string.appearance)) }
            if (supportsMiuixGlass()) {
                GlassIconButton(onClick = actions.appearance, content = icon)
            } else {
                val colors = MiuixTheme.colorScheme
                IconButton(
                    onClick = actions.appearance,
                    backgroundColor = colors.onSurface.copy(alpha = 0.07f),
                    cornerRadius = 24.dp,
                    minWidth = 48.dp,
                    minHeight = 48.dp,
                    content = icon,
                )
            }
        },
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
            Card(Modifier.fillMaxWidth(), cornerRadius = 18.dp, insideMargin = PaddingValues(16.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    SummaryMiuix(
                        MiuixTaildroidIcons.IpStack,
                        stringResource(R.string.tailscale_ip),
                        ips.joinToString("\n").ifEmpty { stringResource(R.string.unavailable) },
                        action = if (ips.isEmpty()) null else ({ actions.copy(ips.joinToString("\n")) }),
                        copy = true,
                        monospace = true,
                    )
                    SummaryMiuix(
                        MiuixTaildroidIcons.MeshNodes,
                        stringResource(R.string.online_peers),
                        stringResource(R.string.online_ratio, peers.count { it.online }, peers.size),
                        actions.peers,
                        monospace = true,
                    )
                    SummaryMiuix(
                        MiuixTaildroidIcons.Globe,
                        stringResource(R.string.exit_node),
                        exitNodeSummary(state.runtime),
                        actions.exitNode,
                    )
                }
            }
        }
        item {
            SmallTitle(stringResource(R.string.network_service))
            MiuixSettingGroup {
                ArrowPreference(
                    stringResource(R.string.network_path),
                    summary = networkPath(state),
                    startAction = { Icon(MiuixTaildroidIcons.Bolt, null) },
                    onClick = actions.netcheck,
                )
                ArrowPreference(
                    stringResource(R.string.runtime),
                    summary = daemonSummary(state.runtime),
                    startAction = { Icon(MiuixTaildroidIcons.Chip, null) },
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
    monospace: Boolean = false,
) {
    val colors = MiuixTheme.colorScheme
    val modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
    Row(
        if (action == null) modifier else modifier.clickable(onClick = action),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(24.dp), tint = colors.onSurface.copy(alpha = 0.82f))
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold)
            Text(
                value,
                color = colors.onSurfaceVariantSummary,
                fontSize = 13.sp,
                fontFamily = if (monospace) FontFamily.Monospace else null,
            )
        }
        if (action != null) {
            Icon(
                if (copy) MiuixIcons.Copy else MiuixIcons.ChevronForward,
                if (copy) stringResource(R.string.copy) else null,
                Modifier.size(20.dp),
                tint = colors.onSurfaceVariantSummary,
            )
        }
    }
}

@Composable
private fun StatusCardMiuix(
    state: OverviewUiState,
    actions: OverviewActions,
) {
    val running = state.backend == "Running"
    val dark = LocalTaildroidDarkTheme.current
    val amoled = LocalTaildroidColorMode.current == ColorMode.Amoled
    val colors = MiuixTheme.colorScheme
    val container =
        when {
            !running -> colors.surfaceContainer
            amoled -> Color(0xFF132C1D)
            dark -> Color(0xFF1A3825)
            else -> Color(0xFFDFFAE4)
        }
    val foreground = if (running) Color(if (dark) 0xFFD7F9E2 else 0xFF0F3D20) else colors.onSurfaceContainer
    val summary = if (running) Color(if (dark) 0xFF8DD1A6 else 0xFF2D6641) else colors.onSurfaceVariantSummary
    val buttonColors = ButtonDefaults.buttonColorsPrimary()
    val powerColors =
        if (running) {
            val pair = runningStatusButtonColors(dark)
            buttonColors.copy(color = Color(pair.background), contentColor = Color(pair.foreground))
        } else {
            buttonColors
        }
    Card(
        Modifier.fillMaxWidth(),
        insideMargin = PaddingValues(18.dp),
        cornerRadius = 20.dp,
        colors = CardDefaults.defaultColors(color = container),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                val icon =
                    when {
                        running -> MiuixTaildroidIcons.CheckCircle
                        state.needsLogin -> MiuixIcons.Lock
                        else -> MiuixTaildroidIcons.CloudOff
                    }
                Icon(icon, null, Modifier.size(30.dp), tint = foreground)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            stringResource(state.title),
                            Modifier.weight(1f),
                            color = foreground,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        StatusTagMiuix(state.path.label.resolve(), state.path.tone)
                    }
                    state.self?.dnsName?.trimEnd('.')?.takeIf(String::isNotBlank)?.let {
                        Text(it, color = summary, style = MiuixTheme.textStyles.body2, fontFamily = FontFamily.Monospace)
                    }
                }
            }
            Button(
                actions.power,
                Modifier.fillMaxWidth(),
                enabled = state.powerEnabled,
                cornerRadius = 16.dp,
                minHeight = 46.dp,
                colors = powerColors,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(MiuixTaildroidIcons.Power, null, Modifier.size(18.dp))
                    Text(stringResource(state.powerLabel))
                }
            }
            state.authUrl?.let { auth ->
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(stringResource(R.string.open_auth), { actions.open(auth) })
                    TextButton(stringResource(R.string.copy_auth), { actions.copy(auth) })
                }
            }
        }
    }
}

internal fun runningStatusButtonColors(dark: Boolean): ContrastPair =
    if (dark) {
        ContrastPair(foreground = 0xFF072110.toInt(), background = 0xFF4ADE80.toInt())
    } else {
        ContrastPair(foreground = 0xFFFFFFFF.toInt(), background = 0xFF148040.toInt())
    }
