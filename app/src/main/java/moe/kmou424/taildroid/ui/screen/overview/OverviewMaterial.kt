package moe.kmou424.taildroid.ui.screen.overview

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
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
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.ui.component.SemanticBanner
import moe.kmou424.taildroid.ui.component.SemanticHero
import moe.kmou424.taildroid.ui.component.dialog.CancelLoginDialog
import moe.kmou424.taildroid.ui.component.material.ExpressiveRow
import moe.kmou424.taildroid.ui.component.material.ExpressiveScaffold
import moe.kmou424.taildroid.ui.component.material.SegmentedList
import moe.kmou424.taildroid.ui.component.resolvedColorMode
import moe.kmou424.taildroid.ui.component.statustag.StatusTagMaterial
import moe.kmou424.taildroid.ui.resolve
import moe.kmou424.taildroid.ui.theme.LocalTaildroidDarkTheme
import moe.kmou424.taildroid.ui.theme.StatusTone
import moe.kmou424.taildroid.ui.theme.TaildroidDesignTokens
import moe.kmou424.taildroid.ui.theme.UiMode

@Composable
fun OverviewMaterial(
    state: OverviewUiState,
    actions: OverviewActions,
) {
    ExpressiveScaffold(
        title = stringResource(R.string.overview),
        refreshing = state.runtime.refreshing,
        refresh = actions.refresh,
        actions = {
            FilledTonalIconButton(onClick = actions.appearance) { Icon(Icons.Outlined.Palette, stringResource(R.string.appearance)) }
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
                    RoundedCornerShape(20.dp),
                    RoundedCornerShape(14.dp),
                    actions.runtime,
                    icon = { Icon(Icons.Rounded.Shield, null, tint = palette.foreground) },
                    title = {
                        Text(
                            stringResource(alert.title),
                            color = palette.foreground,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                    },
                    summary = {
                        Text(
                            stringResource(alert.summary),
                            color = palette.summary,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    chevron = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(18.dp), tint = palette.summary) },
                )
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
        onClick = action,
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
    val palette = TaildroidDesignTokens.hero(state.heroKind, resolvedColorMode(), UiMode.Material)
    val icon =
        when (state.connection) {
            ConnectionState.Running -> Icons.Rounded.CheckCircle
            ConnectionState.NeedsLogin -> Icons.Rounded.Lock
            ConnectionState.Connecting -> Icons.Rounded.Bolt
            ConnectionState.Stopped -> Icons.Filled.PowerSettingsNew
            ConnectionState.DaemonDown -> Icons.Rounded.CloudOff
            ConnectionState.Unknown -> Icons.Rounded.Info
        }
    val colors = MaterialTheme.colorScheme
    SemanticHero(
        palette,
        RoundedCornerShape(28.dp),
        RoundedCornerShape(16.dp),
        46.dp,
        20.dp,
        icon = { Icon(icon, null, tint = palette.icon) },
        title = {
            Text(
                stringResource(state.title),
                color = palette.foreground,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
        },
        tag = { StatusTagMaterial(state.path.label.resolve(), state.path.tone) },
        subtitle = {
            Text(
                state.metadata ?: stringResource(state.fallbackSubtitle),
                color = palette.summary,
                style = MaterialTheme.typography.bodySmall,
                fontFamily = if (state.metadata != null) FontFamily.Monospace else null,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Button(
                onClick = { state.performHeroAction(actions) },
                enabled = state.heroActionEnabled,
                shape = CircleShape,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                colors =
                    ButtonDefaults.buttonColors(
                        containerColor = palette.action?.let { Color(it.background) } ?: colors.primary,
                        contentColor = palette.action?.let { Color(it.foreground) } ?: colors.onPrimary,
                        disabledContainerColor = palette.badge,
                        disabledContentColor = palette.foreground,
                    ),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    when {
                        state.heroActionBusy ->
                            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = LocalContentColor.current)
                        state.heroAction == HeroAction.Power -> Icon(Icons.Filled.PowerSettingsNew, null, Modifier.size(18.dp))
                        state.heroAction == HeroAction.SignIn -> Icon(Icons.Rounded.Lock, null, Modifier.size(18.dp))
                    }
                    Text(stringResource(state.heroActionLabel), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            state.authUrl?.let { auth ->
                FilledTonalIconButton(
                    onClick = { actions.copy(auth) },
                    modifier = Modifier.size(48.dp),
                    enabled = state.canCopyAuth,
                    colors =
                        IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = palette.badge,
                            contentColor = palette.foreground,
                        ),
                ) {
                    Icon(Icons.Filled.ContentCopy, stringResource(R.string.copy_auth), Modifier.size(18.dp))
                }
            }
            if (state.canCancelPendingLogin) {
                val error = TaildroidDesignTokens.colors(StatusTone.ERROR, LocalTaildroidDarkTheme.current)
                FilledTonalIconButton(
                    onClick = actions.confirmCancelLogin,
                    modifier = Modifier.size(TaildroidDesignTokens.TouchTarget),
                    enabled = state.canCancelPendingLoginButton,
                    colors =
                        IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = Color(error.background),
                            contentColor = Color(error.foreground),
                        ),
                ) {
                    Icon(Icons.Rounded.Close, stringResource(R.string.cancel_sign_in), Modifier.size(20.dp))
                }
            }
        }
    }
}
