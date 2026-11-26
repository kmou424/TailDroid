package moe.kmou424.taildroid.ui.screen.about

import androidx.compose.runtime.Composable
import moe.kmou424.taildroid.ui.theme.LocalUiMode
import moe.kmou424.taildroid.ui.theme.UiMode

@Composable
fun AboutScreen(
    state: AboutUiState,
    actions: AboutActions,
) {
    when (LocalUiMode.current) {
        UiMode.Miuix -> AboutMiuix(state, actions)
        UiMode.Material -> AboutMaterial(state, actions)
    }
}
