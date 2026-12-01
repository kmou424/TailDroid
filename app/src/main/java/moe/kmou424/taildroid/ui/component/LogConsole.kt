package moe.kmou424.taildroid.ui.component

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val codeStyle = TextStyle(fontFamily = FontFamily.Monospace, fontFeatureSettings = "tnum", fontSize = 11.sp, lineHeight = 16.sp)
internal val logControlStyle = TextStyle(fontFeatureSettings = "tnum", fontSize = 12.sp)
private val codePadding = 8.dp

internal class LogConsoleWidths(
    val gutter: Dp,
    val code: Dp,
)

@Composable
internal fun rememberLogConsoleWidths(
    lineCount: Int,
    lines: List<LogLine>,
    query: String,
    palette: LogSyntaxPalette,
    wrapLines: Boolean,
): LogConsoleWidths {
    val measure = rememberTextMeasurer(cacheSize = 0)
    val density = LocalDensity.current
    val digits = lineCount.toString().length
    val gutter =
        remember(measure, density, digits) {
            val width = measure.measure("0".repeat(digits), style = codeStyle).size.width
            maxOf(40.dp, with(density) { width.toDp() } + codePadding * 2)
        }
    val code =
        if (wrapLines) {
            0.dp
        } else {
            // All virtual rows must report the same scroll range, including short rows.
            remember(measure, density, lines, query, palette) {
                val width =
                    lines.maxOfOrNull { line ->
                        if (query.isBlank()) {
                            measure.measure(line.raw, style = codeStyle, softWrap = false, maxLines = 1).size.width
                        } else {
                            val text = LogSyntax.highlightLogLine(line.raw, query, palette)
                            measure.measure(text, style = codeStyle, softWrap = false, maxLines = 1).size.width
                        }
                    } ?: 0
                with(density) { width.toDp() } + codePadding * 2
            }
        }
    return remember(gutter, code) { LogConsoleWidths(gutter, code) }
}

@Composable
internal fun LogConsoleHeader(
    label: String,
    palette: LogSyntaxPalette,
    radius: Dp,
    controls: @Composable () -> Unit,
) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = radius, topEnd = radius)).background(palette.gutterBg)) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicText(label, Modifier.weight(1f), style = logControlStyle.copy(color = palette.base))
            controls()
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(palette.divider))
    }
}

@Composable
internal fun LogLineRow(
    line: LogLine,
    query: String,
    palette: LogSyntaxPalette,
    widths: LogConsoleWidths,
    bottomRadius: Dp,
    wrapLines: Boolean,
    horizontalScroll: ScrollState,
    onCopy: () -> Unit,
) {
    val text = remember(line.raw, query, palette) { LogSyntax.highlightLogLine(line.raw, query, palette) }
    val (background, bar) =
        when (line.level) {
            LogLevel.Warn -> palette.rowWarnBg to palette.warnBar
            LogLevel.Error -> palette.rowErrorBg to palette.errorBar
            else -> palette.consoleBg to Color.Transparent
        }
    val shape = if (bottomRadius > 0.dp) RoundedCornerShape(bottomStart = bottomRadius, bottomEnd = bottomRadius) else null
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(
            Modifier
                .fillMaxWidth()
                .then(if (shape == null) Modifier else Modifier.clip(shape))
                .background(background)
                .drawBehind {
                    val width = widths.gutter.roundToPx().toFloat()
                    drawRect(palette.gutterBg, size = Size(width, size.height))
                    drawRect(bar, size = Size(2.5.dp.toPx(), size.height))
                    val dividerWidth = 1.dp.toPx()
                    drawRect(palette.divider, Offset(width - dividerWidth, 0f), Size(dividerWidth, size.height))
                }.clickable(onClick = onCopy),
        ) {
            BasicText(
                line.number.toString(),
                Modifier.width(widths.gutter).padding(horizontal = codePadding, vertical = 4.dp),
                style = codeStyle.copy(color = palette.lineNo, textAlign = TextAlign.End),
            )
            val codeModifier =
                if (wrapLines) {
                    Modifier.weight(1f)
                } else {
                    Modifier.weight(1f).horizontalScroll(horizontalScroll).width(widths.code)
                }
            BasicText(
                text,
                codeModifier.padding(horizontal = codePadding, vertical = 4.dp),
                style = codeStyle.copy(color = palette.base),
                softWrap = wrapLines,
                maxLines = if (wrapLines) Int.MAX_VALUE else 1,
            )
        }
    }
}
