package moe.kmou424.taildroid.ui.theme

import org.junit.Assert.assertEquals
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
                val levels = listOf(luminance(pair.foreground), luminance(pair.background))
                val contrast = (levels.max() + 0.05) / (levels.min() + 0.05)
                assertTrue("$tone (${if (dark) "dark" else "light"}): $contrast", contrast >= 4.5)
            }
        }
    }

    private fun luminance(color: Int): Double {
        fun channel(shift: Int): Double {
            val value = (color ushr shift and 0xFF) / 255.0
            return if (value <= 0.04045) value / 12.92 else ((value + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * channel(16) + 0.7152 * channel(8) + 0.0722 * channel(0)
    }
}
