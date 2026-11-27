package moe.kmou424.taildroid.ui.screen.about

import org.junit.Assert.assertEquals
import org.junit.Test

class AboutScrollMathTest {
    @Test
    fun collapsesVersionThenNameThenIconWhileRevealingTitle() {
        val shown = AboutHeroPart(1f, 1f)
        val hiddenText = AboutHeroPart(0f, 0.92f)
        val hiddenIcon = AboutHeroPart(0f, 0.90f)
        val fadingText = AboutHeroPart(2f / 3, 1f - 0.08f / 3)
        val fadingIcon = AboutHeroPart(2f / 3, 1f - 0.10f / 3)

        assertMotion(0f, 0f, shown, shown, shown, 1f, 0f)
        assertMotion(0.10f, -2.8f, fadingText, shown, shown, 0.90f, 0f)
        assertMotion(0.25f, -7f, hiddenText, fadingText, shown, 0.75f, 0f)
        assertMotion(0.40f, -11.2f, hiddenText, hiddenText, fadingIcon, 0.60f, 1f / 13)
        assertMotion(0.70f, -19.6f, hiddenText, hiddenText, hiddenIcon, 0.30f, 7f / 13)
        assertMotion(1f, -28f, hiddenText, hiddenText, hiddenIcon, 0f, 1f)
    }

    @Test
    fun clampsProgressAndUsesMeasuredSpacerUntilItScrollsAway() {
        assertEquals(computeHyperOsAboutMotion(0f), computeHyperOsAboutMotion(-0.25f))
        assertEquals(computeHyperOsAboutMotion(1f), computeHyperOsAboutMotion(1.25f))
        assertEquals(0.5f, aboutScrollProgress(0, 140, 280), TOLERANCE)
        assertEquals(0f, aboutScrollProgress(0, -12, 280), TOLERANCE)
        assertEquals(1f, aboutScrollProgress(0, 300, 280), TOLERANCE)
        assertEquals(1f, aboutScrollProgress(1, 0, 280), TOLERANCE)
        assertEquals(0f, aboutScrollProgress(0, 0, 0), TOLERANCE)
    }

    private fun assertMotion(
        progress: Float,
        translation: Float,
        version: AboutHeroPart,
        name: AboutHeroPart,
        icon: AboutHeroPart,
        backgroundAlpha: Float,
        titleAlpha: Float,
    ) {
        val actual = computeHyperOsAboutMotion(progress)
        assertEquals("translation at $progress", translation, actual.heroTranslationDp, TOLERANCE)
        assertPart("version at $progress", version, actual.version)
        assertPart("name at $progress", name, actual.name)
        assertPart("icon at $progress", icon, actual.icon)
        assertEquals("background at $progress", backgroundAlpha, actual.backgroundAlpha, TOLERANCE)
        assertEquals("title at $progress", titleAlpha, actual.titleAlpha, TOLERANCE)
    }

    private fun assertPart(
        label: String,
        expected: AboutHeroPart,
        actual: AboutHeroPart,
    ) {
        assertEquals("$label alpha", expected.alpha, actual.alpha, TOLERANCE)
        assertEquals("$label scale", expected.scale, actual.scale, TOLERANCE)
    }
}

private const val TOLERANCE = 0.0001f
