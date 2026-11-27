package moe.kmou424.taildroid.ui.screen.logs

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.core.LogSource
import moe.kmou424.taildroid.ui.component.PageAction
import moe.kmou424.taildroid.ui.component.material.ExpressiveScaffold
import moe.kmou424.taildroid.ui.component.material.ExpressiveSegments
import moe.kmou424.taildroid.ui.component.material.MaterialEmptyState
import moe.kmou424.taildroid.ui.component.material.MaterialOverflowMenu
import moe.kmou424.taildroid.ui.component.material.TonalCard
import moe.kmou424.taildroid.ui.theme.TaildroidDesignTokens

@Composable
fun LogsMaterial(
    state: LogsUiState,
    actions: LogsActions,
) {
    val refresh = { if (state.available && !state.busy) actions.load(state.source) }
    ExpressiveScaffold(
        stringResource(R.string.logs),
        back = actions.back,
        refresh = refresh.takeIf { state.available },
        refreshing = state.busy,
        actions = {
            MaterialOverflowMenu(
                listOf(
                    PageAction(
                        stringResource(R.string.copy_logs),
                        Icons.Rounded.ContentCopy,
                        state.shown.isNotBlank(),
                    ) { actions.copy(state.shown) },
                    PageAction(
                        stringResource(R.string.export_logs),
                        Icons.Rounded.Share,
                        state.shown.isNotBlank(),
                    ) { actions.export(state.shown) },
                    PageAction(stringResource(R.string.refresh), Icons.Rounded.Refresh, state.available && !state.busy, run = refresh),
                ),
            )
        },
    ) {
        item {
            ExpressiveSegments(
                LogSource.entries.map { stringResource(if (it == LogSource.Daemon) R.string.daemon else R.string.service) },
                state.source.ordinal,
            ) {
                actions.select(LogSource.entries[it])
            }
        }
        item {
            OutlinedTextField(state.filter, actions.search, modifier = Modifier.fillMaxWidth(), label = {
                Text(stringResource(R.string.filter_logs))
            }, singleLine = true)
        }
        item {
            if (state.shown.isNotBlank()) {
                TonalCard { SelectionContainer { Text(state.shown, style = TaildroidDesignTokens.Numerals) } }
            } else if (state.busy) {
                TonalCard { Text(stringResource(R.string.loading)) }
            } else {
                MaterialEmptyState(
                    Icons.Rounded.Terminal,
                    if (state.filter.isBlank()) R.string.empty_logs else R.string.empty_logs_filter,
                    if (state.filter.isBlank()) R.string.empty_logs_hint else R.string.empty_logs_filter_hint,
                )
            }
        }
    }
}
