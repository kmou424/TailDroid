package moe.kmou424.taildroid.ui.component

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.core.PingPath
import moe.kmou424.taildroid.core.PingSample
import moe.kmou424.taildroid.ui.formatLatencyMs
import moe.kmou424.taildroid.ui.theme.TaildroidDesignTokens
import kotlin.math.roundToInt

internal data class PingChartColors(
    val surface: Color,
    val grid: Color,
    val label: Color,
    val directGreen: Color,
    val derpBlue: Color,
    val timeoutRed: Color,
    val areaAlpha: Float,
    val lineColor: Color,
)

private enum class ChartMarker { Direct, Relay, Timeout, Unknown }

private val axisLeft = 32.dp
private val axisRight = 13.dp

@Composable
internal fun PingLatencyChart(
    samples: List<PingSample>,
    totalProbes: Int,
    colors: PingChartColors,
    sessionId: Long,
) {
    val slots = maxOf(1, totalProbes, samples.size)
    val valid =
        remember(samples) {
            samples.filterNot(PingSample::timedOut).mapNotNull { it.latencyMs?.takeIf(Double::isFinite)?.coerceAtLeast(0.0) }
        }
    var peakCeiling by remember(sessionId) { mutableDoubleStateOf(pingCeiling(0.0)) }
    val ceiling = sessionPingCeiling(peakCeiling, if (samples.isEmpty()) null else valid.maxOrNull() ?: 0.0)
    SideEffect { peakCeiling = ceiling }
    val average = valid.takeIf { it.isNotEmpty() }?.average()
    val averageLabel = average?.let { stringResource(R.string.live_ping_chart_average, it) }
    val measurer = rememberTextMeasurer()
    val axisStyle = TaildroidDesignTokens.Numerals.copy(color = colors.label, fontSize = 10.sp)
    val legendStyle = TextStyle(color = colors.label, fontSize = 11.sp)
    val waiting = stringResource(R.string.live_ping_waiting)
    val timeout = stringResource(R.string.live_ping_timeout)
    var inspectedSeq by remember(sessionId) { mutableIntStateOf(0) }
    SideEffect { if (samples.isEmpty()) inspectedSeq = 0 }
    val inspectable by rememberUpdatedState(samples)
    val inspected = samples.firstOrNull { it.seq == inspectedSeq }
    val inspection =
        inspected?.let {
            val value = if (it.timedOut) timeout else it.latencyMs?.let(::formatLatencyMs).orEmpty()
            "#${it.seq}: $value"
        }
    val description = inspection ?: if (samples.isEmpty()) waiting else stringResource(R.string.live_ping_chart)
    Column(
        Modifier
            .fillMaxWidth()
            .height(168.dp)
            .background(colors.surface, RoundedCornerShape(16.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ChartLegendItem(R.string.direct, ChartMarker.Direct, colors, legendStyle)
            ChartLegendItem(R.string.live_ping_chart_relay, ChartMarker.Relay, colors, legendStyle)
            ChartLegendItem(R.string.live_ping_timeout, ChartMarker.Timeout, colors, legendStyle)
            BasicText("ms", Modifier.weight(1f), axisStyle.copy(textAlign = TextAlign.End))
        }
        Canvas(
            Modifier
                .fillMaxWidth()
                .weight(1f)
                .semantics { contentDescription = description }
                .pointerInput(slots, sessionId) {
                    detectTapGestures { tap ->
                        val plotWidth = (size.width - axisLeft.toPx() - axisRight.toPx()).coerceAtLeast(1f)
                        val fraction = ((tap.x - axisLeft.toPx()) / plotWidth).coerceIn(0f, 1f)
                        val seq = 1 + (fraction * (slots - 1)).roundToInt()
                        inspectedSeq = if (seq == inspectedSeq || inspectable.none { it.seq == seq }) 0 else seq
                    }
                },
        ) {
            val left = axisLeft.toPx()
            val right = (size.width - axisRight.toPx()).coerceAtLeast(left + 1f)
            val top = 9.dp.toPx()
            val bottom = (size.height - 19.dp.toPx()).coerceAtLeast(top)

            fun xPosition(seq: Double) = left + (right - left) * (seq - 1).toFloat() / (slots - 1).coerceAtLeast(1)

            fun x(seq: Int) = xPosition(seq.toDouble())

            fun y(ms: Double) = bottom - (bottom - top) * (ms / ceiling).coerceIn(0.0, 1.0).toFloat()

            val dash = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx()))
            for (tick in listOf(0.0, ceiling / 2, ceiling)) {
                val position = y(tick)
                drawLine(colors.grid, Offset(left, position), Offset(right, position), 1.dp.toPx(), pathEffect = dash)
                val label = measurer.measure(tick.roundToInt().toString(), axisStyle, softWrap = false)
                drawText(label, topLeft = Offset(left - label.size.width - 4.dp.toPx(), position - label.size.height / 2f))
            }
            val first = measurer.measure("#1", axisStyle)
            val last = measurer.measure("#$slots", axisStyle)
            val labelTop = bottom + 3.dp.toPx()
            drawText(first, topLeft = Offset(left, labelTop))
            if (slots > 1) drawText(last, topLeft = Offset(right - last.size.width, labelTop))

            if (average != null) {
                val position = y(average)
                val averageDash = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx()))
                drawLine(
                    colors.label.copy(alpha = 0.4f),
                    Offset(left, position),
                    Offset(right, position),
                    1.dp.toPx(),
                    pathEffect = averageDash,
                )
            }
            val segment = mutableListOf<PingChartPoint>()
            for (sample in samples) {
                val latency = sample.latencyMs
                if (sample.timedOut || latency == null) {
                    drawLatencySegment(segment, bottom, colors, ::xPosition, ::y)
                    segment.clear()
                } else {
                    segment += PingChartPoint(sample.seq.toDouble(), latency.coerceAtLeast(0.0))
                }
            }
            drawLatencySegment(segment, bottom, colors, ::xPosition, ::y)

            for (sample in samples) {
                val position =
                    if (sample.timedOut) {
                        Offset(x(sample.seq), bottom - 6.dp.toPx())
                    } else {
                        Offset(x(sample.seq), y(sample.latencyMs ?: continue))
                    }
                if (inspected?.seq == sample.seq) {
                    drawCircle(colors.label, radius = 7.dp.toPx(), center = position, style = Stroke(1.dp.toPx()))
                }
                val highlighted = inspected?.seq == sample.seq || samples.last().seq == sample.seq
                drawMarker(sample.marker(), position, colors, if (highlighted) 4.5.dp.toPx() else 2.8.dp.toPx())
            }
            if (average != null && averageLabel != null) {
                val label = measurer.measure(averageLabel, axisStyle)
                val labelY = (y(average) - label.size.height - 2.dp.toPx()).coerceAtLeast(0f)
                drawText(label, topLeft = Offset(right - label.size.width, labelY))
            }
            if (samples.isEmpty() || inspection != null) {
                val caption = measurer.measure(inspection ?: waiting, if (inspection == null) legendStyle else axisStyle)
                val center = (left + right) / 2f
                val captionY = if (inspection == null) (top + bottom - caption.size.height) / 2f else labelTop
                drawText(caption, topLeft = Offset(center - caption.size.width / 2f, captionY))
            }
        }
    }
}

@Composable
private fun ChartLegendItem(
    label: Int,
    marker: ChartMarker,
    colors: PingChartColors,
    style: TextStyle,
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Canvas(Modifier.size(10.dp)) { drawMarker(marker, center, colors, 3.5.dp.toPx()) }
        BasicText(stringResource(label), style = style, maxLines = 1)
    }
}

private fun DrawScope.drawLatencySegment(
    points: List<PingChartPoint>,
    baseline: Float,
    colors: PingChartColors,
    x: (Double) -> Float,
    y: (Double) -> Float,
) {
    if (points.size < 2) return
    val firstX = x(points.first().x)
    val lastX = x(points.last().x)
    val line =
        Path().apply {
            moveTo(firstX, y(points.first().y))
            for (curve in monotonePingCurves(points)) {
                cubicTo(x(curve.control1.x), y(curve.control1.y), x(curve.control2.x), y(curve.control2.y), x(curve.end.x), y(curve.end.y))
            }
        }
    if (baseline > 0f) {
        val area =
            Path().apply {
                addPath(line)
                lineTo(lastX, baseline)
                lineTo(firstX, baseline)
                close()
            }
        drawPath(area, Brush.verticalGradient(listOf(colors.lineColor.copy(alpha = colors.areaAlpha), Color.Transparent), endY = baseline))
    }
    drawPath(line, colors.lineColor, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
}

private fun PingSample.marker(): ChartMarker =
    when {
        timedOut -> ChartMarker.Timeout
        path == PingPath.Direct -> ChartMarker.Direct
        path == PingPath.Unknown -> ChartMarker.Unknown
        else -> ChartMarker.Relay
    }

private fun DrawScope.drawMarker(
    marker: ChartMarker,
    point: Offset,
    colors: PingChartColors,
    radius: Float,
) {
    val outline = Stroke(1.dp.toPx())
    when (marker) {
        ChartMarker.Direct -> {
            drawCircle(colors.directGreen, radius, point)
            drawCircle(colors.surface, radius, point, style = outline)
        }
        ChartMarker.Relay -> {
            val diamond =
                Path().apply {
                    moveTo(point.x, point.y - radius)
                    lineTo(point.x + radius, point.y)
                    lineTo(point.x, point.y + radius)
                    lineTo(point.x - radius, point.y)
                    close()
                }
            drawPath(diamond, colors.derpBlue)
            drawPath(diamond, colors.surface, style = outline)
        }
        ChartMarker.Timeout -> {
            val half = radius * 0.8f
            val stroke = 1.7.dp.toPx()
            drawLine(colors.timeoutRed, point - Offset(half, half), point + Offset(half, half), stroke, StrokeCap.Round)
            drawLine(colors.timeoutRed, point - Offset(-half, half), point + Offset(-half, half), stroke, StrokeCap.Round)
        }
        ChartMarker.Unknown -> drawCircle(colors.label, radius, point, style = outline)
    }
}
