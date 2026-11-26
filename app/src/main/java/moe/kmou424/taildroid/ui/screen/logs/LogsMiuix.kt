package moe.kmou424.taildroid.ui.screen.logs

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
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
import moe.kmou424.taildroid.ui.component.miuix.MiuixPageScaffold
import moe.kmou424.taildroid.ui.theme.TaildroidDesignTokens
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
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
    MiuixPageScaffold(stringResource(R.string.logs), back = actions.back, refresh = {
        if (state.available) actions.load(state.source)
    }, refreshing = state.busy) {
        item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LogSource.entries.forEach { source ->
                    TextButton(
                        stringResource(if (source == LogSource.Daemon) R.string.daemon else R.string.service),
                        { actions.select(source) },
                        colors =
                            if (source ==
                                state.source
                            ) {
                                ButtonDefaults.textButtonColorsPrimary()
                            } else {
                                ButtonDefaults.textButtonColors()
                            },
                    )
                }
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
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(stringResource(R.string.copy_logs), { actions.copy(state.shown) }, enabled = state.shown.isNotBlank())
                TextButton(stringResource(R.string.export_logs), { actions.export(state.shown) }, enabled = state.shown.isNotBlank())
            }
        }
        item {
            Card(Modifier.fillMaxWidth()) {
                SelectionContainer {
                    Text(
                        state.shown.ifBlank { stringResource(if (state.busy) R.string.loading else R.string.empty) },
                        style = TaildroidDesignTokens.Numerals,
                    )
                }
            }
        }
    }
}
