package moe.kmou424.taildroid.ui.screen.logs

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import moe.kmou424.taildroid.core.LogSource
import moe.kmou424.taildroid.ui.component.LogSeverityFilter
import moe.kmou424.taildroid.ui.theme.LocalUiMode
import moe.kmou424.taildroid.ui.theme.UiMode

@Composable
fun LogsScreen(
    state: LogsUiState,
    actions: LogsActions,
) {
    var source by rememberSaveable { mutableStateOf(state.source) }
    var query by rememberSaveable { mutableStateOf(state.filter) }
    var severity by rememberSaveable { mutableStateOf(state.severity) }
    var wrapLines by rememberSaveable { mutableStateOf(state.wrapLines) }
    val display = state.copy(source = source, filter = query, severity = severity, wrapLines = wrapLines)
    val bound =
        actions.copy(
            select = { next: LogSource ->
                if (source != next) severity = LogSeverityFilter.All
                source = next
                if (state.available && next !in state.data) actions.load(next)
            },
            search = { query = it },
            selectSeverity = { severity = it },
            toggleWrap = { wrapLines = !wrapLines },
        )
    when (LocalUiMode.current) {
        UiMode.Miuix -> LogsMiuix(display, bound)
        UiMode.Material -> LogsMaterial(display, bound)
    }
}
