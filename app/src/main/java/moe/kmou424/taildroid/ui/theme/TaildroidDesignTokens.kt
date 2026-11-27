package moe.kmou424.taildroid.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp

enum class StatusTone { POSITIVE, INFO, WARNING, ERROR, NEUTRAL }

data class ContrastPair(
    val foreground: Int,
    val background: Int,
)

internal enum class HeroKind { Running, Offline, Authentication }

internal data class BannerPalette(
    val background: Color,
    val border: Color,
    val badge: Color,
    val foreground: Color,
    val summary: Color,
)

internal data class HeroPalette(
    val start: Color,
    val end: Color,
    val foreground: Color,
    val summary: Color,
    val badge: Color,
    val icon: Color,
    val action: ContrastPair? = null,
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

    internal fun banner(
        tone: StatusTone,
        mode: ColorMode,
    ): BannerPalette {
        require(tone == StatusTone.WARNING || tone == StatusTone.ERROR)
        return if (tone == StatusTone.WARNING) {
            when (mode) {
                ColorMode.Amoled -> banner(0x261C0D, 0x503A19, 0x3F2D14, 0xFFD699, 0xDFC299)
                ColorMode.Dark -> banner(0x2D2212, 0x5A431F, 0x473518, 0xFFD699, 0xDFC299)
                else -> banner(0xFFF6E5, 0xF3D49C, 0xFCE5BC, 0x6E3800, 0x6B4C2A)
            }
        } else {
            when (mode) {
                ColorMode.Amoled -> banner(0x261214, 0x502227, 0x401B20, 0xFFB4AB, 0xE6B8B3)
                ColorMode.Dark -> banner(0x2D1719, 0x5A2A2F, 0x492126, 0xFFB4AB, 0xE6B8B3)
                else -> banner(0xFFF0EE, 0xF6C8C2, 0xFADAD5, 0x8C1D18, 0x6E3531)
            }
        }
    }

    @Suppress("LongMethod")
    internal fun hero(
        kind: HeroKind,
        mode: ColorMode,
        ui: UiMode,
    ): HeroPalette {
        val miuix = ui == UiMode.Miuix
        return when (kind) {
            HeroKind.Authentication ->
                when (mode) {
                    ColorMode.Amoled -> hero(0x2A1D0D, 0x1D1308, 0xFFDFAD, 0xDFBE8C, 0x432F14, 0xFFD699, pair(0xFFFFFF, 0xA34807))
                    ColorMode.Dark -> hero(0x352612, 0x261A0C, 0xFFDFAD, 0xDFBE8C, 0x4C3718, 0xFFD699, pair(0xFFFFFF, 0xA34807))
                    else -> hero(0xFFF5E4, 0xFDE5C2, 0x5E3100, 0x7A4B16, 0xFAD8A5, 0x853900, pair(0xFFFFFF, 0xA34807))
                }
            HeroKind.Running ->
                if (miuix) {
                    when (mode) {
                        ColorMode.Amoled -> hero(0x132E1F, 0x0C1F14, 0xD7F9E2, 0x8DD1A6, 0x1D442E, 0x4ADE80, pair(0x072110, 0x4ADE80))
                        ColorMode.Dark -> hero(0x1A3B27, 0x12291C, 0xD7F9E2, 0x8DD1A6, 0x245036, 0x4ADE80, pair(0x072110, 0x4ADE80))
                        else -> hero(0xE4FCE9, 0xCEF3D8, 0x0F3D20, 0x2D6641, 0xC2EAD0, 0x146334, pair(0xFFFFFF, 0x148040))
                    }
                } else {
                    when (mode) {
                        ColorMode.Amoled -> hero(0x21326B, 0x16224A, 0xE2E8FF, 0xB4C2F5, 0x172345, 0xE2E8FF, pair(0x102678, 0xB5C4FF))
                        ColorMode.Dark -> hero(0x273A7A, 0x1D2B5B, 0xE2E8FF, 0xB9C7F8, 0x20305C, 0xE2E8FF, pair(0x102678, 0xB5C4FF))
                        else -> hero(0xE1E6FF, 0xD0DAFF, 0x0B1D63, 0x304282, 0xEEF1FF, 0x0B1D63, pair(0xFFFFFF, 0x3B5BDB))
                    }
                }
            HeroKind.Offline ->
                if (miuix) {
                    when (mode) {
                        ColorMode.Amoled -> hero(0x181C26, 0x11141C, 0xF4F6FA, 0x9BA5BA, 0x272F48, 0x8BB4FF)
                        ColorMode.Dark -> hero(0x212633, 0x181C26, 0xF1F3F8, 0x9BA5BA, 0x313A52, 0x8BB4FF)
                        else -> hero(0xEEF2F9, 0xE2E9F4, 0x141C2B, 0x4B5870, 0xD9E3F6, 0x2155B5)
                    }
                } else {
                    when (mode) {
                        ColorMode.Amoled -> hero(0x1D212E, 0x141720, 0xE8EAF4, 0x969CB0, 0x262E49, 0xB5C4FF)
                        ColorMode.Dark -> hero(0x232736, 0x1A1E2A, 0xE4E6F0, 0x9EA4B7, 0x2C3556, 0xB5C4FF)
                        else -> hero(0xEEF0FA, 0xE1E5F5, 0x191B23, 0x52586C, 0xDCE2FF, 0x2C4CC9)
                    }
                }
        }
    }

    private fun banner(
        background: Int,
        border: Int,
        badge: Int,
        foreground: Int,
        summary: Int,
    ) = BannerPalette(opaque(background), opaque(border), opaque(badge), opaque(foreground), opaque(summary))

    private fun hero(
        start: Int,
        end: Int,
        foreground: Int,
        summary: Int,
        badge: Int,
        icon: Int,
        action: ContrastPair? = null,
    ) = HeroPalette(opaque(start), opaque(end), opaque(foreground), opaque(summary), opaque(badge), opaque(icon), action)

    private fun opaque(rgb: Int) = Color(rgb or 0xFF000000.toInt())
}
