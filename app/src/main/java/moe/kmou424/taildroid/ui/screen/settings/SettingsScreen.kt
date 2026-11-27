package moe.kmou424.taildroid.ui.screen.settings

import androidx.compose.runtime.Composable
import moe.kmou424.taildroid.ui.theme.LocalUiMode
import moe.kmou424.taildroid.ui.theme.UiMode

@Composable
fun SettingsScreen(
    state: SettingsUiState,
    actions: SettingsActions,
) {
    when (LocalUiMode.current) {
        UiMode.Miuix -> SettingsMiuix(state, actions)
        UiMode.Material -> SettingsMaterial(state, actions)
    }
}
