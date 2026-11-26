package moe.kmou424.taildroid.ui.screen.logs

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.core.LogSource
import moe.kmou424.taildroid.ui.component.material.ExpressiveScaffold
import moe.kmou424.taildroid.ui.component.material.TonalCard
import moe.kmou424.taildroid.ui.theme.TaildroidDesignTokens

@Composable
fun LogsMaterial(
    state: LogsUiState,
    actions: LogsActions,
) {
    ExpressiveScaffold(stringResource(R.string.logs), back = actions.back, refresh = {
        if (state.available) actions.load(state.source)
    }, refreshing = state.busy) {
        item {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                LogSource.entries.forEachIndexed { index, source ->
                    SegmentedButton(
                        selected = source == state.source,
                        onClick = { actions.select(source) },
                        shape = SegmentedButtonDefaults.itemShape(index, LogSource.entries.size),
                    ) { Text(stringResource(if (source == LogSource.Daemon) R.string.daemon else R.string.service)) }
                }
            }
        }
        item {
            OutlinedTextField(state.filter, actions.search, modifier = Modifier.fillMaxWidth(), label = {
                Text(stringResource(R.string.filter_logs))
            }, singleLine = true)
        }
        item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton({ actions.copy(state.shown) }, enabled = state.shown.isNotBlank()) { Text(stringResource(R.string.copy_logs)) }
                TextButton(
                    { actions.export(state.shown) },
                    enabled = state.shown.isNotBlank(),
                ) { Text(stringResource(R.string.export_logs)) }
            }
        }
        item {
            TonalCard {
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
