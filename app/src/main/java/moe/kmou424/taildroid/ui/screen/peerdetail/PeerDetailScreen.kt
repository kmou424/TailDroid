package moe.kmou424.taildroid.ui.screen.peerdetail

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.core.Peer
import moe.kmou424.taildroid.ui.resolve
import moe.kmou424.taildroid.ui.screen.peers.PeerBadge
import moe.kmou424.taildroid.ui.theme.LocalTaildroidDarkTheme
import moe.kmou424.taildroid.ui.theme.LocalUiMode
import moe.kmou424.taildroid.ui.theme.StatusTone
import moe.kmou424.taildroid.ui.theme.TaildroidDesignTokens
import moe.kmou424.taildroid.ui.theme.UiMode
import moe.kmou424.taildroid.ui.trafficSummary

@Composable
fun PeerDetailScreen(
    state: PeerDetailUiState,
    actions: PeerDetailActions,
    active: Boolean,
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val peer = state.peer
    val livePing = state.livePing?.takeIf { it.peerId == peer?.id }
    if (active) {
        key(peer?.id) {
            val stopLivePing by rememberUpdatedState(actions.stopLivePing)
            val closeLivePing by rememberUpdatedState(actions.closeLivePing)
            DisposableEffect(lifecycleOwner) {
                val observer =
                    LifecycleEventObserver { _, event ->
                        if (event == Lifecycle.Event.ON_STOP) stopLivePing()
                    }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
            }
            DisposableEffect(peer?.id) {
                onDispose { closeLivePing() }
            }
        }
    }
    val resolved = state.copy(livePing = livePing.takeIf { active })
    when (LocalUiMode.current) {
        UiMode.Miuix -> PeerDetailMiuix(resolved, actions)
        UiMode.Material -> PeerDetailMaterial(resolved, actions)
    }
}

@Composable
internal fun PeerDetailUiState.pingSummary(): String =
    if (latestLatency == null) {
        stringResource(R.string.live_ping_hint)
    } else {
        stringResource(R.string.live_ping_cached, formattedLatency.orEmpty(), latestLatency.pathLabel().resolve())
    }

@Composable
fun Peer.trafficSummary(): String = trafficSummary(rxBytes, txBytes)

internal data class PeerDetailStyles(
    val title: TextStyle,
    val label: TextStyle,
    val value: TextStyle,
    val address: TextStyle,
)

@Composable
internal fun PeerIdentity(
    peer: Peer,
    state: PeerDetailUiState,
    actions: PeerDetailActions,
    styles: PeerDetailStyles,
    matrixBackground: Color,
    medallion: @Composable () -> Unit,
    livePath: @Composable () -> Unit,
    pill: @Composable (PeerBadge) -> Unit,
    divider: @Composable () -> Unit,
    copyIcon: @Composable () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            medallion()
            BasicText(state.title.resolve(), Modifier.weight(1f), style = styles.title.copy(fontWeight = FontWeight.Bold))
            if (!peer.isSelf) livePath()
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            state.badges.forEach { pill(it) }
        }
        val addresses = state.addresses
        if (addresses.isNotEmpty()) {
            val neutral = TaildroidDesignTokens.colors(StatusTone.NEUTRAL, LocalTaildroidDarkTheme.current)
            Column(Modifier.clip(RoundedCornerShape(12.dp)).background(matrixBackground)) {
                addresses.forEachIndexed { index, address ->
                    if (index > 0) divider()
                    val label = stringResource(address.protocol)
                    PeerCopyRow(
                        address.value,
                        label,
                        styles.address,
                        actions.copy,
                        leading = {
                            Box(
                                Modifier.width(76.dp).background(Color(neutral.background), RoundedCornerShape(6.dp)).padding(4.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                BasicText(label, style = styles.label.copy(color = Color(neutral.foreground), textAlign = TextAlign.Center))
                            }
                        },
                        copyIcon = copyIcon,
                    )
                }
            }
        }
    }
}

@Composable
internal fun PeerCopyRow(
    value: String,
    label: String,
    style: TextStyle,
    copy: (String, String) -> Unit,
    leading: @Composable () -> Unit = {},
    badge: @Composable () -> Unit = {},
    copyIcon: @Composable () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = TaildroidDesignTokens.TouchTarget)
            .clickable(onClickLabel = stringResource(R.string.copy), role = Role.Button) { copy(value, label) }
            .padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        leading()
        BasicText(value, Modifier.weight(1f), style = style.merge(TaildroidDesignTokens.Numerals))
        badge()
        copyIcon()
    }
}

@Composable
internal fun PeerSpecGrid(
    specs: List<PeerSpec>,
    styles: PeerDetailStyles,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        var index = 0
        while (index < specs.size) {
            val first = specs[index++]
            if (first.fullWidth) {
                PeerSpecCell(first, styles, Modifier.fillMaxWidth())
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    PeerSpecCell(first, styles, Modifier.weight(1f))
                    if (index < specs.size && !specs[index].fullWidth) {
                        PeerSpecCell(specs[index++], styles, Modifier.weight(1f))
                    } else {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun PeerSpecCell(
    spec: PeerSpec,
    styles: PeerDetailStyles,
    modifier: Modifier,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        BasicText(stringResource(spec.label), style = styles.label)
        val style = if (spec.monospace) styles.value.merge(TaildroidDesignTokens.Numerals) else styles.value
        BasicText(spec.value.resolve(), style = style.copy(fontWeight = FontWeight.Medium))
    }
}

@Composable
internal fun PeerQuickAction.summary(state: PeerDetailUiState): String? =
    if (kind == PeerActionKind.Ping) state.pingSummary() else subtitle?.let { stringResource(it) }
