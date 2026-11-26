package moe.kmou424.taildroid.ui.screen.netcheck

import androidx.compose.runtime.Composable
import moe.kmou424.taildroid.ui.theme.LocalUiMode
import moe.kmou424.taildroid.ui.theme.UiMode

@Composable
fun NetcheckScreen(
    state: NetcheckUiState,
    actions: NetcheckActions,
) {
    when (LocalUiMode.current) {
        UiMode.Miuix -> NetcheckMiuix(state, actions)
        UiMode.Material -> NetcheckMaterial(state, actions)
    }
}
