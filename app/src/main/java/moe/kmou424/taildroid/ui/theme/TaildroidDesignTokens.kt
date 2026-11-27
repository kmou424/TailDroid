package moe.kmou424.taildroid.ui.theme

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp

enum class StatusTone { POSITIVE, INFO, WARNING, ERROR, NEUTRAL }

data class ContrastPair(
    val foreground: Int,
    val background: Int,
)

object TaildroidDesignTokens {
    val Small = 4.dp
    val Gap = 8.dp
    val MiuixGutter = 12.dp
    val MaterialGutter = 16.dp
    val MaterialSectionGap = 16.dp
    val OuterRadius = 20.dp
    val HeroRadius = 28.dp
    val IconSize = 24.dp
    val TouchTarget = 48.dp
    val Numerals = TextStyle(fontFeatureSettings = "tnum", fontFamily = FontFamily.Monospace)

    private fun pair(
        foreground: Int,
        background: Int,
    ) = ContrastPair(
        foreground or 0xFF000000.toInt(),
        background or 0xFF000000.toInt(),
    )

    private val light =
        mapOf(
            StatusTone.POSITIVE to pair(0x0E4F28, 0xD8F5E2),
            StatusTone.INFO to pair(0x174EA6, 0xDCE8FF),
            StatusTone.WARNING to pair(0x7D3400, 0xFFEED6),
            StatusTone.ERROR to pair(0x93000A, 0xFFDAD6),
            StatusTone.NEUTRAL to pair(0x334155, 0xECEFF4),
        )
    private val dark =
        mapOf(
            StatusTone.POSITIVE to pair(0xA6F4C5, 0x143524),
            StatusTone.INFO to pair(0xA8C7FA, 0x172C4D),
            StatusTone.WARNING to pair(0xFFD699, 0x3A2510),
            StatusTone.ERROR to pair(0xFFB4AB, 0x42171B),
            StatusTone.NEUTRAL to pair(0xDCE1EA, 0x23262C),
        )

    fun colors(
        tone: StatusTone,
        isDark: Boolean,
    ) = (if (isDark) dark else light).getValue(tone)

    fun allStaticContrastPairs(): List<ContrastPair> = light.values.toList() + dark.values
}
