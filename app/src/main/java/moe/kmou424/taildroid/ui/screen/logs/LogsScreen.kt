package moe.kmou424.taildroid.ui.screen.logs

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import moe.kmou424.taildroid.core.LogSource
import moe.kmou424.taildroid.ui.theme.LocalUiMode
import moe.kmou424.taildroid.ui.theme.UiMode

@Composable
fun LogsScreen(
    state: LogsUiState,
    actions: LogsActions,
) {
    var source by rememberSaveable { mutableStateOf(state.source) }
    var query by rememberSaveable { mutableStateOf(state.filter) }
    val display = state.copy(source = source, filter = query)
    val bound =
        actions.copy(
            select = { next: LogSource ->
                source = next
                if (state.available && next !in state.data) actions.load(next)
            },
            search = { query = it },
        )
    when (LocalUiMode.current) {
        UiMode.Miuix -> LogsMiuix(display, bound)
        UiMode.Material -> LogsMaterial(display, bound)
    }
}
