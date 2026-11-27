package moe.kmou424.taildroid.ui.screen.appearance

import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.ui.theme.AppLanguage
import moe.kmou424.taildroid.ui.theme.AppThemeSettings
import moe.kmou424.taildroid.ui.theme.ColorMode
import moe.kmou424.taildroid.ui.theme.UiMode

data class AppearanceUiState(
    val settings: AppThemeSettings,
) {
    val colorModes = listOf(R.string.color_mode_system, R.string.light, R.string.dark, R.string.amoled)
    val swatches =
        listOf(0 to R.string.dynamic_wallpaper) +
            AppThemeSettings.seeds.zip(
                listOf(R.string.seed_indigo, R.string.seed_teal, R.string.seed_ocean, R.string.seed_orchid, R.string.seed_terracotta),
            )
}

data class AppearanceActions(
    val back: () -> Unit,
    val ui: (UiMode) -> Unit,
    val color: (ColorMode) -> Unit,
    val seed: (Int) -> Unit,
    val floating: (Boolean) -> Unit,
    val language: (AppLanguage) -> Unit,
)
