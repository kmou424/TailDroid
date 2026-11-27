package moe.kmou424.taildroid.ui.theme

import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.preferencesOf
import org.junit.Assert.assertEquals
import org.junit.Test

class AppThemeSettingsTest {
    @Test
    fun defaultsAreSelectedFromMiuiProperty() {
        assertEquals(UiMode.Material, ThemePreferences.decode(emptyPreferences(), "").uiMode)
        assertEquals(UiMode.Material, ThemePreferences.decode(emptyPreferences(), "  ").uiMode)
        assertEquals(UiMode.Miuix, ThemePreferences.decode(emptyPreferences(), "V816").uiMode)
        assertEquals(ColorMode.System, AppThemeSettings().colorMode)
        assertEquals(0xFF3B5BDB.toInt(), AppThemeSettings().keyColor)
    }

    @Test
    fun persistedModesOverrideDeviceDefaultAndPreserveEveryColorMode() {
        assertEquals("miuix", UiMode.Miuix.stored)
        assertEquals("material", UiMode.Material.stored)
        for (ui in UiMode.entries) {
            for (color in ColorMode.entries) {
                for (seed in listOf(0) + AppThemeSettings.seeds) {
                    val stored =
                        preferencesOf(
                            ThemePreferences.ui to ui.stored,
                            ThemePreferences.color to color.name,
                            ThemePreferences.seed to seed,
                        )
                    assertEquals(
                        AppThemeSettings(ui, color, seed),
                        ThemePreferences.decode(
                            stored,
                            if (ui ==
                                UiMode.Material
                            ) {
                                "V14"
                            } else {
                                ""
                            },
                        ),
                    )
                }
            }
        }
    }

    @Test
    fun unknownPersistedValuesFallBackToCanonicalDefaults() {
        val invalid = preferencesOf(ThemePreferences.ui to "future", ThemePreferences.color to "later", ThemePreferences.seed to 123)
        assertEquals(AppThemeSettings(UiMode.Miuix), ThemePreferences.decode(invalid, "V14"))
    }

    @Test
    fun floatingBottomBarDefaultsOnAndPersistsBothValuesInEitherMode() {
        for (mode in UiMode.entries) {
            val ui = ThemePreferences.ui to mode.stored
            assertEquals(true, ThemePreferences.decode(preferencesOf(ui), "").floatingBottomBar)
            for (floating in listOf(true, false)) {
                val stored = preferencesOf(ui, ThemePreferences.floatingBottomBar to floating)
                assertEquals(floating, ThemePreferences.decode(stored, "").floatingBottomBar)
            }
        }
    }
}
