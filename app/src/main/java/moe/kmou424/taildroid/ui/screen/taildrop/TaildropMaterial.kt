package moe.kmou424.taildroid.ui.screen.taildrop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.ui.component.material.ExpressiveLink
import moe.kmou424.taildroid.ui.component.material.ExpressiveScaffold
import moe.kmou424.taildroid.ui.component.material.ExpressiveSwitch
import moe.kmou424.taildroid.ui.component.material.TonalCard

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TaildropMaterial(
    state: TaildropUiState,
    actions: TaildropActions,
) {
    ExpressiveScaffold(
        stringResource(R.string.taildrop),
        back = actions.dismiss.takeIf { state.shareOnly },
        overlay = {
            if (state.choosing) {
                ModalBottomSheet(onDismissRequest = actions.dismiss) {
                    Text(
                        stringResource(R.string.pick_peer),
                        Modifier.padding(horizontal = 20.dp),
                        style = MaterialTheme.typography.titleLarge,
                    )
                    if (state.targets.isEmpty()) Text(stringResource(R.string.no_online_peers), Modifier.padding(20.dp))
                    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 340.dp)) {
                        items(state.targets) { peer -> ExpressiveLink(peer.name, peer.target) { actions.select(peer) } }
                    }
                }
            }
        },
    ) {
        if (state.shareOnly) {
            item { Text(stringResource(if (state.emptyShare) R.string.share_empty else R.string.pick_peer)) }
            if (!state.emptyShare) item { FilledTonalButton(actions.pick) { Text(stringResource(R.string.pick_peer)) } }
            return@ExpressiveScaffold
        }
        item {
            TonalCard {
                Text(stringResource(R.string.receive), style = MaterialTheme.typography.titleLarge)
                Text(stringResource(R.string.receive_folder), style = MaterialTheme.typography.labelLarge)
                Text(state.folder)
                ExpressiveSwitch(
                    stringResource(R.string.receive_foreground),
                    state.foreground,
                    actions.foreground,
                    enabled = state.receiveEnabled,
                )
                Button(actions.receive, enabled = state.receiveEnabled && !state.busy) { Text(stringResource(R.string.receive_waiting)) }
            }
        }
        item {
            TonalCard {
                Text(stringResource(R.string.send), style = MaterialTheme.typography.titleLarge)
                FilledTonalButton(actions.pick, enabled = state.receiveEnabled) { Text(stringResource(R.string.pick_files)) }
            }
        }
        item { Text(stringResource(R.string.received_files), style = MaterialTheme.typography.titleLarge) }
        if (state.files.isEmpty()) item { Text(stringResource(R.string.no_received_files)) }
        items(state.files, key = { it.path }) { file ->
            TonalCard {
                Text(file.name, style = MaterialTheme.typography.titleMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton({ actions.open(file, false) }) { Text(stringResource(R.string.open)) }
                    TextButton({ actions.open(file, true) }) { Text(stringResource(R.string.share)) }
                }
            }
        }
    }
}
