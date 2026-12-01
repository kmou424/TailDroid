package moe.kmou424.taildroid.ui.screen.peerdetail

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.core.PingPath
import moe.kmou424.taildroid.core.PingSample
import moe.kmou424.taildroid.ui.component.PingChartColors
import moe.kmou424.taildroid.ui.component.PingLatencyChart
import moe.kmou424.taildroid.ui.formatLatencyMs
import moe.kmou424.taildroid.ui.resolve
import moe.kmou424.taildroid.ui.theme.StatusTone
import moe.kmou424.taildroid.ui.theme.TaildroidDesignTokens

internal fun livePingChartColors(
    surface: Color,
    label: Color,
    dark: Boolean,
) = PingChartColors(
    surface = surface,
    grid = label.copy(alpha = 0.26f),
    label = label,
    directGreen = Color(TaildroidDesignTokens.colors(StatusTone.POSITIVE, dark).foreground),
    derpBlue = Color(TaildroidDesignTokens.colors(StatusTone.INFO, dark).foreground),
    timeoutRed = Color(TaildroidDesignTokens.colors(StatusTone.ERROR, dark).foreground),
    areaAlpha = 0.18f,
    lineColor = Color(TaildroidDesignTokens.colors(StatusTone.INFO, dark).foreground),
)

@Composable
internal fun LivePingContent(
    model: LivePingUiModel,
    dark: Boolean,
    chartColors: PingChartColors,
    foreground: Color,
    titleStyle: TextStyle,
    captionStyle: TextStyle,
    modifier: Modifier = Modifier,
    headerActions: @Composable () -> Unit,
    footer: @Composable () -> Unit,
) {
    val caption = captionStyle.copy(color = chartColors.label)
    val numerals = caption.merge(TaildroidDesignTokens.Numerals)
    Column(
        modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                PingText(model.session.peerName, titleStyle.copy(color = foreground))
                PingText(model.session.targetIp, numerals)
            }
            headerActions()
        }

        PingLatencyChart(model.session.samples, model.session.totalProbes, chartColors, model.session.sessionId)

        val latest = model.stats.latest?.let(::formatLatencyMs) ?: "--"
        val average = model.stats.average?.let(::formatLatencyMs) ?: "--"
        val minMax =
            model.stats.min?.let { min ->
                stringResource(
                    R.string.live_ping_min_max_value,
                    formatLatencyMs(min).removeSuffix(" ms"),
                    formatLatencyMs(checkNotNull(model.stats.max)),
                )
            } ?: "--"
        val values = numerals.copy(color = foreground, fontWeight = FontWeight.SemiBold)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            PingStat(R.string.live_ping_latest, latest, chartColors.surface, caption, values, Modifier.weight(1f))
            PingStat(R.string.live_ping_average, average, chartColors.surface, caption, values, Modifier.weight(1f))
            PingStat(R.string.live_ping_min_max, minMax, chartColors.surface, caption, values, Modifier.weight(1.45f))
        }
        val loss = model.lossPercent?.let { stringResource(R.string.live_ping_loss_value, it) } ?: "--"
        PingText(stringResource(R.string.live_ping_loss, loss), numerals, modifier = Modifier.align(Alignment.End))

        PingVerdictCard(model.verdict, dark, caption)

        PingReplies(model.session.samples, dark, chartColors.surface, caption)

        footer()
    }
}

@Composable
private fun PingText(
    value: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
    maxLines: Int = 1,
) {
    BasicText(value, modifier = modifier, style = style, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
}

@Composable
private fun PingStat(
    label: Int,
    value: String,
    surface: Color,
    caption: TextStyle,
    numerals: TextStyle,
    modifier: Modifier,
) {
    Column(modifier.background(surface, RoundedCornerShape(12.dp)).padding(horizontal = 7.dp, vertical = 6.dp)) {
        PingText(stringResource(label), caption)
        PingText(value, numerals)
    }
}

@Composable
private fun PingVerdictCard(
    verdict: PingVerdict,
    dark: Boolean,
    caption: TextStyle,
) {
    val colors = TaildroidDesignTokens.colors(verdict.tone, dark)
    val style = caption.copy(color = Color(colors.foreground), fontSize = 12.sp, lineHeight = 16.sp)
    val height = maxOf(68.dp, with(LocalDensity.current) { (16.sp * 3).toDp() } + 16.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .height(height)
            .background(Color(colors.background), RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        PingText(verdict.title.resolve(), style.copy(fontWeight = FontWeight.Bold))
        verdict.detail?.let { PingText(it.resolve(), style, maxLines = 2) }
    }
}

@Composable
private fun PingReplies(
    samples: List<PingSample>,
    dark: Boolean,
    surface: Color,
    caption: TextStyle,
) {
    val listState = rememberLazyListState()
    val newest = listState.firstVisibleItemIndex == 0
    LaunchedEffect(samples.lastOrNull()?.seq) {
        if (newest || samples.isEmpty()) listState.scrollToItem(0)
    }
    LazyColumn(
        Modifier.fillMaxWidth().height(116.dp).background(surface, RoundedCornerShape(14.dp)),
        state = listState,
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 3.dp),
    ) {
        if (samples.isEmpty()) {
            item {
                Box(Modifier.heightIn(min = 22.dp), contentAlignment = Alignment.CenterStart) {
                    PingText(stringResource(R.string.live_ping_first_reply), caption)
                }
            }
        } else {
            items(samples.asReversed(), key = PingSample::seq) { sample ->
                PingReplyRow(sample, dark, caption)
            }
        }
    }
}

@Composable
private fun PingReplyRow(
    sample: PingSample,
    dark: Boolean,
    caption: TextStyle,
) {
    val tone =
        when {
            sample.timedOut -> StatusTone.ERROR
            sample.path == PingPath.Direct -> StatusTone.POSITIVE
            sample.path == PingPath.Unknown -> StatusTone.NEUTRAL
            else -> StatusTone.INFO
        }
    val color = Color(TaildroidDesignTokens.colors(tone, dark).foreground)
    val numerals = caption.merge(TaildroidDesignTokens.Numerals)
    val value =
        if (sample.timedOut) stringResource(R.string.live_ping_timeout) else sample.latencyMs?.let(::formatLatencyMs).orEmpty()
    Row(
        Modifier.fillMaxWidth().heightIn(min = 22.dp),
        horizontalArrangement = Arrangement.spacedBy(7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PingText("#${sample.seq.toString().padEnd(2)}", numerals.copy(color = color))
        if (!sample.timedOut) {
            PingText(sample.path.label().resolve(), caption.copy(color = color, fontWeight = FontWeight.SemiBold))
        }
        Box(Modifier.weight(1f)) {
            if (!sample.timedOut) PingText(sample.routeLabel(), numerals)
        }
        PingText(value, numerals.copy(color = color))
    }
}
