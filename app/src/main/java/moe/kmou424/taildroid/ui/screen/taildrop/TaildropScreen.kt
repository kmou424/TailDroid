package moe.kmou424.taildroid.ui.screen.taildrop

import androidx.compose.runtime.Composable
import moe.kmou424.taildroid.ui.theme.LocalUiMode
import moe.kmou424.taildroid.ui.theme.UiMode

@Composable
fun TaildropScreen(
    state: TaildropUiState,
    actions: TaildropActions,
) {
    when (LocalUiMode.current) {
        UiMode.Miuix -> TaildropMiuix(state, actions)
        UiMode.Material -> TaildropMaterial(state, actions)
    }
}
