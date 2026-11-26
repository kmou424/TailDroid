package moe.kmou424.taildroid.ui.screen.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import moe.kmou424.taildroid.ui.theme.LocalUiMode
import moe.kmou424.taildroid.ui.theme.UiMode

@Composable
fun SettingsScreen(
    state: SettingsUiState,
    actions: SettingsActions,
) {
    var edit by rememberSaveable { mutableStateOf<RuntimeEdit?>(null) }
    val bound = actions.copy(startEdit = { edit = it }, endEdit = { edit = null })
    val display = state.copy(edit = edit)
    when (LocalUiMode.current) {
        UiMode.Miuix -> SettingsMiuix(display, bound)
        UiMode.Material -> SettingsMaterial(display, bound)
    }
}
