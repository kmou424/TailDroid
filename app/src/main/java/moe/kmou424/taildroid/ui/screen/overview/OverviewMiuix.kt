package moe.kmou424.taildroid.ui.screen.overview

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.ui.component.SemanticBanner
import moe.kmou424.taildroid.ui.component.SemanticHero
import moe.kmou424.taildroid.ui.component.dialog.CancelLoginDialog
import moe.kmou424.taildroid.ui.component.miuix.MiuixPageIconButton
import moe.kmou424.taildroid.ui.component.miuix.MiuixPageScaffold
import moe.kmou424.taildroid.ui.component.miuix.MiuixTaildroidIcons
import moe.kmou424.taildroid.ui.component.resolvedColorMode
import moe.kmou424.taildroid.ui.component.statustag.StatusTagMiuix
import moe.kmou424.taildroid.ui.resolve
import moe.kmou424.taildroid.ui.theme.LocalTaildroidDarkTheme
import moe.kmou424.taildroid.ui.theme.StatusTone
import moe.kmou424.taildroid.ui.theme.TaildroidDesignTokens
import moe.kmou424.taildroid.ui.theme.UiMode
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.ChevronForward
import top.yukonga.miuix.kmp.icon.extended.Copy
import top.yukonga.miuix.kmp.theme.LocalContentColor
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun OverviewMiuix(
    state: OverviewUiState,
    actions: OverviewActions,
) {
    MiuixPageScaffold(
        title = stringResource(R.string.overview),
        refreshing = state.runtime.refreshing,
        refresh = actions.refresh,
        actions = {
            MiuixPageIconButton(MiuixTaildroidIcons.Palette, stringResource(R.string.appearance), actions.appearance)
        },
        overlay = {
            if (state.cancelConfirmOpen) {
                CancelLoginDialog(state.previousAccountName, actions.dismissCancelLogin, actions.cancelLogin)
            }
        },
    ) {
        state.alert?.let { alert ->
            item {
                val palette = TaildroidDesignTokens.banner(alert.tone, resolvedColorMode())
                SemanticBanner(
                    palette,
                    RoundedCornerShape(18.dp),
                    CircleShape,
                    actions.runtime,
                    icon = { Icon(MiuixTaildroidIcons.Shield, null, tint = palette.foreground) },
                    title = {
                        Text(stringResource(alert.title), color = palette.foreground, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    },
                    summary = {
                        Text(
                            stringResource(alert.summary),
                            color = palette.summary,
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    chevron = { Icon(MiuixIcons.ChevronForward, null, Modifier.size(18.dp), tint = palette.summary) },
                )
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
    val palette = TaildroidDesignTokens.hero(state.heroKind, resolvedColorMode(), UiMode.Miuix)
    val icon =
        when (state.connection) {
            ConnectionState.Running -> MiuixTaildroidIcons.CheckCircle
            ConnectionState.NeedsLogin -> MiuixTaildroidIcons.Lock
            ConnectionState.Connecting -> MiuixTaildroidIcons.Bolt
            ConnectionState.Stopped -> MiuixTaildroidIcons.Power
            ConnectionState.DaemonDown -> MiuixTaildroidIcons.CloudOff
            ConnectionState.Unknown -> MiuixTaildroidIcons.Info
        }
    val buttonColors = ButtonDefaults.buttonColorsPrimary()
    SemanticHero(
        palette,
        RoundedCornerShape(20.dp),
        CircleShape,
        44.dp,
        18.dp,
        icon = { Icon(icon, null, tint = palette.icon) },
        title = {
            Text(stringResource(state.title), color = palette.foreground, fontSize = 21.sp, fontWeight = FontWeight.Bold)
        },
        tag = { StatusTagMiuix(state.path.label.resolve(), state.path.tone) },
        subtitle = {
            Text(
                state.metadata ?: stringResource(state.fallbackSubtitle),
                color = palette.summary,
                style = MiuixTheme.textStyles.body2,
                fontFamily = if (state.metadata != null) FontFamily.Monospace else null,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Button(
                { state.performHeroAction(actions) },
                Modifier.weight(1f),
                enabled = state.heroActionEnabled,
                cornerRadius = 16.dp,
                minHeight = 48.dp,
                insideMargin = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                colors =
                    palette.action?.let { buttonColors.copy(color = Color(it.background), contentColor = Color(it.foreground)) }
                        ?: buttonColors,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    when {
                        state.heroActionBusy -> InfiniteProgressIndicator(color = LocalContentColor.current, size = 18.dp)
                        state.heroAction == HeroAction.Power -> Icon(MiuixTaildroidIcons.Power, null, Modifier.size(18.dp))
                        state.heroAction == HeroAction.SignIn -> Icon(MiuixTaildroidIcons.Lock, null, Modifier.size(18.dp))
                    }
                    Text(stringResource(state.heroActionLabel), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            state.authUrl?.let { auth ->
                IconButton(
                    onClick = { actions.copy(auth) },
                    enabled = state.canCopyAuth,
                    backgroundColor = palette.badge,
                    cornerRadius = 16.dp,
                    minWidth = 48.dp,
                    minHeight = 48.dp,
                ) {
                    Icon(MiuixTaildroidIcons.Copy, stringResource(R.string.copy_auth), Modifier.size(18.dp), tint = palette.foreground)
                }
            }
            if (state.canCancelPendingLogin) {
                val error = TaildroidDesignTokens.colors(StatusTone.ERROR, LocalTaildroidDarkTheme.current)
                IconButton(
                    onClick = actions.confirmCancelLogin,
                    enabled = state.canCancelPendingLoginButton,
                    backgroundColor = palette.badge,
                    cornerRadius = 16.dp,
                    minWidth = TaildroidDesignTokens.TouchTarget,
                    minHeight = TaildroidDesignTokens.TouchTarget,
                ) {
                    Icon(
                        MiuixTaildroidIcons.Close,
                        stringResource(R.string.cancel_sign_in),
                        Modifier.size(20.dp),
                        tint = Color(error.foreground),
                    )
                }
            }
        }
    }
}
