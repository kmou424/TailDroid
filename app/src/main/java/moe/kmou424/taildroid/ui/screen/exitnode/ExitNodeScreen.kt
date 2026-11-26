package moe.kmou424.taildroid.ui.screen.exitnode

import androidx.compose.runtime.Composable
import moe.kmou424.taildroid.ui.theme.LocalUiMode
import moe.kmou424.taildroid.ui.theme.UiMode

@Composable
fun ExitNodeScreen(
    state: ExitNodeUiState,
    actions: ExitNodeActions,
) {
    when (LocalUiMode.current) {
        UiMode.Miuix -> ExitNodeMiuix(state, actions)
        UiMode.Material -> ExitNodeMaterial(state, actions)
    }
}
