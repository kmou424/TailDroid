package moe.kmou424.taildroid.ui.screen.subnets

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import moe.kmou424.taildroid.ui.theme.LocalUiMode
import moe.kmou424.taildroid.ui.theme.UiMode

@Composable
fun SubnetsScreen(
    state: SubnetsUiState,
    actions: SubnetsActions,
) {
    var editing by rememberSaveable { mutableStateOf(false) }
    val display = state.copy(editing = editing)
    val bound = actions.copy(edit = { editing = true }, dismiss = { editing = false })
    when (LocalUiMode.current) {
        UiMode.Miuix -> SubnetsMiuix(display, bound)
        UiMode.Material -> SubnetsMaterial(display, bound)
    }
}
