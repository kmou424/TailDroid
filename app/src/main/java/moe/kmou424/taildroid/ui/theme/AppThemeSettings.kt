package moe.kmou424.taildroid.ui.theme

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.IOException

enum class UiMode(
    val stored: String,
) {
    Miuix("miuix"),
    Material("material"),
    ;

    companion object {
        fun firstLaunch(miuiVersion: String) = if (miuiVersion.isNotBlank()) Miuix else Material

        fun decode(
            value: String?,
            fallback: UiMode,
        ) = entries.firstOrNull { it.stored == value } ?: fallback
    }
}

enum class ColorMode { System, Light, Dark, Amoled }

data class AppThemeSettings(
    val uiMode: UiMode = UiMode.Material,
    val colorMode: ColorMode = ColorMode.System,
    val keyColor: Int = DEFAULT_SEED,
    val floatingBottomBar: Boolean = true,
    val language: AppLanguage = AppLanguage.System,
) {
    companion object {
        const val DEFAULT_SEED = 0xFF3B5BDB.toInt()
        val seeds = listOf(DEFAULT_SEED, 0xFF007D68.toInt(), 0xFF0284C7.toInt(), 0xFF8D4386.toInt(), 0xFFB45116.toInt())

        fun decode(
            ui: String?,
            color: String?,
            key: Int?,
            miuiVersion: String,
            floating: Boolean? = null,
        ) = AppThemeSettings(
            UiMode.decode(ui, UiMode.firstLaunch(miuiVersion)),
            ColorMode.entries.firstOrNull { it.name == color } ?: ColorMode.System,
            key?.takeIf { it == 0 || it in seeds } ?: DEFAULT_SEED,
            floating ?: true,
        )
    }
}

private val Context.appearance by preferencesDataStore("appearance")

internal object ThemePreferences {
    val ui = stringPreferencesKey("ui_mode")
    val color = stringPreferencesKey("color_mode")
    val seed = intPreferencesKey("key_color")
    val floatingBottomBar = booleanPreferencesKey("floating_bottom_bar")

    fun decode(
        prefs: Preferences,
        miuiVersion: String,
    ): AppThemeSettings = AppThemeSettings.decode(prefs[ui], prefs[color], prefs[seed], miuiVersion, prefs[floatingBottomBar])
}

class ThemeSettingsStore(
    context: Context,
) {
    private val store = context.applicationContext.appearance
    private val miuiVersion by lazy {
        try {
            ProcessBuilder(
                "/system/bin/getprop",
                "ro.miui.ui.version.name",
            ).start().inputStream.bufferedReader().use { it.readText().trim() }
        } catch (_: IOException) {
            ""
        }
    }

    val settings =
        store.data.catch { if (it is IOException) emit(emptyPreferences()) else throw it }.map { prefs ->
            val version = if (prefs[ThemePreferences.ui] == null) withContext(Dispatchers.IO) { miuiVersion } else ""
            ThemePreferences.decode(prefs, version)
        }

    suspend fun setUiMode(mode: UiMode) {
        store.edit { it[ThemePreferences.ui] = mode.stored }
    }

    suspend fun setColorMode(mode: ColorMode) {
        store.edit { it[ThemePreferences.color] = mode.name }
    }

    suspend fun setFloatingBottomBar(floating: Boolean) {
        store.edit { it[ThemePreferences.floatingBottomBar] = floating }
    }

    suspend fun setKeyColor(value: Int) {
        require(value == 0 || value in AppThemeSettings.seeds)
        store.edit { it[ThemePreferences.seed] = value }
    }
}
