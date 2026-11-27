package moe.kmou424.taildroid.ui.screen.logs

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.core.LogSource
import moe.kmou424.taildroid.ui.component.PageAction
import moe.kmou424.taildroid.ui.component.miuix.MiuixEmptyState
import moe.kmou424.taildroid.ui.component.miuix.MiuixOverflowMenu
import moe.kmou424.taildroid.ui.component.miuix.MiuixPageScaffold
import moe.kmou424.taildroid.ui.component.miuix.MiuixSegments
import moe.kmou424.taildroid.ui.component.miuix.MiuixTaildroidIcons
import moe.kmou424.taildroid.ui.theme.TaildroidDesignTokens
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField

@Composable
fun LogsMiuix(
    state: LogsUiState,
    actions: LogsActions,
) {
    val query = rememberTextFieldState(state.filter)
    val search by rememberUpdatedState(actions.search)
    LaunchedEffect(query) {
        snapshotFlow { query.text.toString() }.collect { search(it) }
    }
    val refresh = { if (state.available && !state.busy) actions.load(state.source) }
    MiuixPageScaffold(
        stringResource(R.string.logs),
        back = actions.back,
        refresh = refresh.takeIf { state.available },
        refreshing = state.busy,
        actions = {
            MiuixOverflowMenu(
                listOf(
                    PageAction(
                        stringResource(R.string.copy_logs),
                        MiuixTaildroidIcons.Copy,
                        state.shown.isNotBlank(),
                    ) { actions.copy(state.shown) },
                    PageAction(
                        stringResource(R.string.export_logs),
                        MiuixTaildroidIcons.Share,
                        state.shown.isNotBlank(),
                    ) { actions.export(state.shown) },
                    PageAction(
                        stringResource(R.string.refresh),
                        MiuixTaildroidIcons.Refresh,
                        state.available && !state.busy,
                        run = refresh,
                    ),
                ),
            )
        },
    ) {
        item {
            MiuixSegments(
                LogSource.entries.map { stringResource(if (it == LogSource.Daemon) R.string.daemon else R.string.service) },
                state.source.ordinal,
            ) {
                actions.select(LogSource.entries[it])
            }
        }
        item {
            TextField(
                query,
                modifier = Modifier.fillMaxWidth(),
                label = stringResource(R.string.filter_logs),
                lineLimits = TextFieldLineLimits.SingleLine,
            )
        }
        item {
            if (state.shown.isNotBlank()) {
                Card(Modifier.fillMaxWidth(), insideMargin = PaddingValues(16.dp)) {
                    SelectionContainer { Text(state.shown, style = TaildroidDesignTokens.Numerals) }
                }
            } else if (state.busy) {
                Card(Modifier.fillMaxWidth(), insideMargin = PaddingValues(16.dp)) { Text(stringResource(R.string.loading)) }
            } else {
                MiuixEmptyState(
                    MiuixTaildroidIcons.Terminal,
                    if (state.filter.isBlank()) R.string.empty_logs else R.string.empty_logs_filter,
                    if (state.filter.isBlank()) R.string.empty_logs_hint else R.string.empty_logs_filter_hint,
                )
            }
        }
    }
}
