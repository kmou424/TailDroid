package moe.kmou424.taildroid.ui.screen.appearance

import androidx.compose.runtime.Composable
import moe.kmou424.taildroid.ui.theme.LocalUiMode
import moe.kmou424.taildroid.ui.theme.UiMode

@Composable
fun AppearanceScreen(
    state: AppearanceUiState,
    actions: AppearanceActions,
) {
    when (LocalUiMode.current) {
        UiMode.Miuix -> AppearanceMiuix(state, actions)
        UiMode.Material -> AppearanceMaterial(state, actions)
    }
}
