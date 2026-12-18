package moe.kmou424.taildroid.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

class AppLanguageTest {
    @Test
    fun recognizesStoredTagsAndExplicitScriptsWithoutLosingRegion() {
        val expected =
            mapOf(
                "" to AppLanguage.System,
                "und" to AppLanguage.System,
                "fr-FR" to AppLanguage.System,
                "zh" to AppLanguage.Chinese,
                "zh-Hans" to AppLanguage.Chinese,
                "zh-Hans-CN" to AppLanguage.Chinese,
                "zh-Hans-SG" to AppLanguage.Chinese,
                "zh-Hans-MO" to AppLanguage.Chinese,
                "zh-Hant" to AppLanguage.TraditionalChinese,
                "zh-Hant-TW" to AppLanguage.TraditionalChinese,
                "zh-Hant-HK" to AppLanguage.TraditionalChinese,
                "zh-Hant-MO" to AppLanguage.TraditionalChinese,
                "zh-Hant-CN" to AppLanguage.TraditionalChinese,
                "zh-Latn" to AppLanguage.System,
                "en" to AppLanguage.English,
                "en-US" to AppLanguage.English,
                "en-GB" to AppLanguage.English,
            )
        for ((tag, language) in expected) {
            assertEquals(tag, language, AppLanguage.fromLocale(Locale.forLanguageTag(tag)))
        }
        assertEquals(AppLanguage.System, AppLanguage.fromLocale(null))
    }

    @Test
    fun explicitChoicesRoundTripThroughStoredLocaleTags() {
        val expected =
            mapOf(
                AppLanguage.System to "",
                AppLanguage.Chinese to "zh-Hans",
                AppLanguage.TraditionalChinese to "zh-Hant",
                AppLanguage.English to "en",
            )
        for ((choice, tag) in expected) {
            assertEquals(tag, choice.tag)
            assertEquals(choice, AppLanguage.fromLocale(Locale.forLanguageTag(choice.tag)))
        }
    }
}
