package moe.kmou424.taildroid.ui.screen.peers

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import moe.kmou424.taildroid.ui.theme.LocalUiMode
import moe.kmou424.taildroid.ui.theme.UiMode

@Composable
fun PeersScreen(
    state: PeersUiState,
    actions: PeersActions,
) {
    var query by rememberSaveable { mutableStateOf(state.query) }
    var filter by rememberSaveable { mutableStateOf(state.filter) }
    val display = state.copy(query = query, filter = filter)
    val bound = actions.copy(search = { query = it }, filter = { filter = it })
    when (LocalUiMode.current) {
        UiMode.Miuix -> PeersMiuix(display, bound)
        UiMode.Material -> PeersMaterial(display, bound)
    }
}
