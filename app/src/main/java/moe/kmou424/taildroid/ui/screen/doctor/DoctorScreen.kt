package moe.kmou424.taildroid.ui.screen.doctor

import androidx.compose.runtime.Composable
import moe.kmou424.taildroid.ui.theme.LocalUiMode
import moe.kmou424.taildroid.ui.theme.UiMode

@Composable
fun DoctorScreen(
    state: DoctorUiState,
    actions: DoctorActions,
) {
    when (LocalUiMode.current) {
        UiMode.Miuix -> DoctorMiuix(state, actions)
        UiMode.Material -> DoctorMaterial(state, actions)
    }
}
