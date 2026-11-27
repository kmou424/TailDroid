package moe.kmou424.taildroid.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import moe.kmou424.taildroid.ui.screen.overview.runningStatusButtonColors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow

class TaildroidContrastTest {
    @Test
    fun allStaticPairsMeetWcagAaInLightAndDark() {
        val all = TaildroidDesignTokens.allStaticContrastPairs()
        val used = StatusTone.entries.flatMap { tone -> listOf(false, true).map { TaildroidDesignTokens.colors(tone, it) } }
        assertEquals(10, all.size)
        assertEquals(all.toSet(), used.toSet())
        for (tone in StatusTone.entries) {
            for (dark in listOf(false, true)) {
                val pair = TaildroidDesignTokens.colors(tone, dark)
                assertEquals(255, pair.foreground ushr 24)
                assertEquals(255, pair.background ushr 24)
                assertAa("$tone (${if (dark) "dark" else "light"})", pair.foreground, pair.background)
            }
        }
    }

    @Test
    fun allMaterialSeedsMeetWcagAaInLightDarkAndAmoled() {
        for (seed in AppThemeSettings.seeds) {
            for (mode in explicitModes) {
                val colors = materialSeedColorScheme(seed, dark = mode != ColorMode.Light, amoled = mode == ColorMode.Amoled)
                val label = "Material ${seed.toUInt().toString(16)} $mode"
                assertAa("$label primary", colors.onPrimary, colors.primary)
                assertAa("$label surface", colors.onSurface, colors.surface)
                assertAa("$label primaryContainer", colors.onPrimaryContainer, colors.primaryContainer)
                if (mode == ColorMode.Amoled) {
                    assertEquals(Color.Black, colors.background)
                    assertEquals(Color.Black, colors.surface)
                    assertEquals(Color.Black, colors.surfaceContainerLowest)
                    assertEquals(Color(0xFF0E1015), colors.surfaceContainerLow)
                    assertEquals(Color(0xFF161820), colors.surfaceContainer)
                    assertEquals(Color(0xFF1E212B), colors.surfaceContainerHigh)
                    assertEquals(Color(0xFF282B36), colors.surfaceContainerHighest)
                }
            }
        }
    }

    @Test
    fun miuixButtonsAndCardsMeetWcagAaInLightDarkAndAmoled() {
        for (mode in explicitModes) {
            val colors = miuixColorScheme(mode, dark = mode != ColorMode.Light)
            assertAa("Miuix $mode primary", colors.onPrimary, colors.primary)
            assertAa("Miuix $mode disabled primary", colors.disabledOnPrimaryButton, colors.disabledPrimaryButton)
            assertAa("Miuix $mode secondary", colors.onSecondaryVariant, colors.secondaryVariant)
            assertAa("Miuix $mode disabled secondary", colors.disabledOnSecondaryVariant, colors.disabledSecondaryVariant)
            assertAa("Miuix $mode card", colors.onSurfaceContainer, colors.surfaceContainer)
            assertNotEquals("Miuix $mode card and page", colors.surface, colors.surfaceContainer)
            if (mode == ColorMode.Light) {
                assertTrue(luminance(colors.surfaceContainer.toArgb()) > luminance(colors.surface.toArgb()))
            } else if (mode == ColorMode.Amoled) {
                assertEquals(Color.Black, colors.background)
                assertEquals(Color.Black, colors.surface)
            }
        }
    }

    @Test
    fun miuixRunningStatusButtonMeetsWcagAaInLightAndDark() {
        for (mode in listOf(ColorMode.Light, ColorMode.Dark)) {
            val pair = runningStatusButtonColors(dark = mode == ColorMode.Dark)
            assertAa("Miuix $mode running status button", pair.foreground, pair.background)
        }
    }

    private val explicitModes = listOf(ColorMode.Light, ColorMode.Dark, ColorMode.Amoled)

    private fun assertAa(
        label: String,
        foreground: Color,
        background: Color,
    ) = assertAa(label, foreground.toArgb(), background.toArgb())

    private fun assertAa(
        label: String,
        foreground: Int,
        background: Int,
    ) {
        val levels = listOf(luminance(foreground), luminance(background))
        val contrast = (levels.max() + 0.05) / (levels.min() + 0.05)
        assertTrue("$label: $contrast", contrast >= 4.5)
    }

    private fun luminance(color: Int): Double {
        fun channel(shift: Int): Double {
            val value = (color ushr shift and 0xFF) / 255.0
            return if (value <= 0.04045) value / 12.92 else ((value + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * channel(16) + 0.7152 * channel(8) + 0.0722 * channel(0)
    }
}
