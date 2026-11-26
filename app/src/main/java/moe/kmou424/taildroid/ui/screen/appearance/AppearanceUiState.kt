package moe.kmou424.taildroid.ui.screen.appearance

import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.ui.component.SettingEntry
import moe.kmou424.taildroid.ui.component.SettingSection
import moe.kmou424.taildroid.ui.text
import moe.kmou424.taildroid.ui.theme.AppThemeSettings
import moe.kmou424.taildroid.ui.theme.ColorMode
import moe.kmou424.taildroid.ui.theme.UiMode

data class AppearanceUiState(
    val settings: AppThemeSettings,
) {
    fun styles(actions: AppearanceActions) =
        SettingSection(
            null,
            listOf(
                SettingEntry.Choice(
                    text(R.string.ui_style),
                    listOf(text(R.string.miuix), text(R.string.material)),
                    settings.uiMode.ordinal,
                ) { actions.ui(UiMode.entries[it]) },
                SettingEntry.Choice(
                    text(R.string.color_mode),
                    listOf(R.string.follow_system, R.string.light, R.string.dark, R.string.amoled).map { text(it) },
                    settings.colorMode.ordinal,
                ) { actions.color(ColorMode.entries[it]) },
            ),
        )

    val swatches =
        AppThemeSettings.seeds.zip(
            listOf(R.string.seed_indigo, R.string.seed_teal, R.string.seed_orchid, R.string.seed_terracotta),
        )
}

data class AppearanceActions(
    val back: () -> Unit,
    val ui: (UiMode) -> Unit,
    val color: (ColorMode) -> Unit,
    val seed: (Int) -> Unit,
)
