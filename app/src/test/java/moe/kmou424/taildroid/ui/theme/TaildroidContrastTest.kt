package moe.kmou424.taildroid.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import moe.kmou424.taildroid.ui.component.LogSyntax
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
                assertAa("$label active navigation slot", colors.onSecondaryContainer, colors.secondaryContainer)
                assertAa("$label empty state summary", colors.onSurfaceVariant, colors.surfaceContainer)
                assertAa("$label PeerDetail spec values", colors.onSurface, colors.surfaceContainer)
                assertAa("$label PeerDetail address matrix", colors.onSurface, colors.surfaceContainerHighest)
                assertAa("$label PeerDetail copy icon", colors.onSurfaceVariant, colors.surfaceContainerHighest)
                assertAa("$label PeerDetail section title", colors.primary, colors.surface)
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
            assertAa("Miuix $mode empty state summary", colors.onSurfaceVariantSummary, colors.surfaceContainer)
            assertAa("Miuix $mode PeerDetail address matrix", colors.onSurface, colors.surfaceContainerHigh)
            assertAa("Miuix $mode PeerDetail copy icon on route rows", colors.onSurface, colors.surfaceContainer)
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
    fun semanticBannersMeetWcagAaInLightDarkAndAmoled() {
        for (mode in explicitModes) {
            for (tone in listOf(StatusTone.WARNING, StatusTone.ERROR)) {
                val banner = TaildroidDesignTokens.banner(tone, mode)
                val label = "$tone banner $mode"
                assertAa("$label title", banner.foreground, banner.background)
                assertAa("$label summary and chevron", banner.summary, banner.background)
                assertAa("$label icon", banner.foreground, banner.badge)
            }
        }
    }

    @Test
    fun semanticHeroesMeetWcagAaInBothToolkitsAndAllPalettes() {
        for (ui in UiMode.entries) {
            for (mode in explicitModes) {
                for (kind in HeroKind.entries) {
                    val hero = TaildroidDesignTokens.hero(kind, mode, ui)
                    val label = "$ui $mode $kind hero"
                    for (step in 0..10) {
                        val stop = lerp(hero.start, hero.end, step / 10f)
                        assertAa("$label title ($step)", hero.foreground, stop)
                        assertAa("$label summary ($step)", hero.summary, stop)
                    }
                    assertAa("$label medallion", hero.icon, hero.badge)
                    assertAa("$label tonal action", hero.foreground, hero.badge)
                    hero.action?.let { assertAa("$label primary action", it.foreground, it.background) }
                }
            }
        }
    }

    @Test
    fun latencyReadoutsAndChartLabelsMeetWcagAaOnTheirActualSurfaces() {
        val tones = listOf(StatusTone.POSITIVE, StatusTone.INFO, StatusTone.WARNING, StatusTone.ERROR, StatusTone.NEUTRAL)
        for (mode in explicitModes) {
            val dark = mode != ColorMode.Light
            val miuix = miuixColorScheme(mode, dark = dark)
            val hero = TaildroidDesignTokens.hero(HeroKind.Authentication, mode, UiMode.Miuix)
            val cancel = TaildroidDesignTokens.colors(StatusTone.ERROR, dark)
            assertAa("Miuix $mode cancel login", Color(cancel.foreground), hero.badge)
            for (tone in tones) {
                val foreground = Color(TaildroidDesignTokens.colors(tone, dark).foreground)
                assertAa("Miuix $mode $tone latency", foreground, miuix.surfaceContainer)
                for (seed in AppThemeSettings.seeds) {
                    val material = materialSeedColorScheme(seed, dark = dark, amoled = mode == ColorMode.Amoled)
                    assertAa("Material $seed $mode $tone latency", foreground, material.surfaceContainer)
                    assertAa("Material $seed $mode $tone chart", foreground, material.surfaceContainerHighest)
                    assertAa("Material $seed $mode chart labels", material.onSurfaceVariant, material.surfaceContainerHighest)
                }
            }
        }
    }

    @Test
    fun logSyntaxTextMeetsWcagAaInLightDarkAndAmoled() {
        for (mode in explicitModes) {
            val palette = LogSyntax.palette(mode, isDark = mode != ColorMode.Light)
            val foregrounds =
                mapOf(
                    "base" to palette.base,
                    "lineNo" to palette.lineNo,
                    "timestamp" to palette.timestamp,
                    "subsystem" to palette.subsystem,
                    "info" to palette.info,
                    "verbose" to palette.verbose,
                    "warn" to palette.warn,
                    "error" to palette.error,
                    "network" to palette.network,
                    "key" to palette.key,
                    "string" to palette.string,
                )
            val backgrounds =
                mapOf(
                    "consoleBg" to palette.consoleBg,
                    "gutterBg" to palette.gutterBg,
                    "rowWarnBg" to palette.rowWarnBg,
                    "rowErrorBg" to palette.rowErrorBg,
                )
            for ((name, foreground) in foregrounds) {
                for ((surface, background) in backgrounds) {
                    assertAa("Logs $mode $name on $surface", foreground, background)
                }
            }
            assertAa("Logs $mode matchFg on matchBg", palette.matchFg, palette.matchBg)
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
