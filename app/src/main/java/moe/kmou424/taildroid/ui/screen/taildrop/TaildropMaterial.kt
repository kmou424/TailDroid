package moe.kmou424.taildroid.ui.screen.taildrop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.ui.component.material.ExpressiveEditDialog
import moe.kmou424.taildroid.ui.component.material.ExpressiveRow
import moe.kmou424.taildroid.ui.component.material.ExpressiveScaffold
import moe.kmou424.taildroid.ui.component.material.ExpressiveSwitch
import moe.kmou424.taildroid.ui.component.material.SegmentedList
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
            if (state.editingFolder) ExpressiveEditDialog(state.folderRequest(actions), actions.dismissFolder)
            if (state.choosing) {
                ModalBottomSheet(onDismissRequest = actions.dismiss) {
                    Text(
                        stringResource(R.string.pick_peer),
                        Modifier.padding(horizontal = 20.dp),
                        style = MaterialTheme.typography.titleLarge,
                    )
                    if (state.targets.isEmpty()) Text(stringResource(R.string.no_online_peers), Modifier.padding(20.dp))
                    LazyColumn(
                        Modifier.fillMaxWidth().heightIn(max = 340.dp),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        itemsIndexed(state.targets, key = { _, peer -> peer.id }) { index, peer ->
                            ExpressiveRow(
                                index,
                                state.targets.size,
                                onClick = { actions.select(peer) },
                                supporting = peer.target?.let { { Text(it) } },
                                trailing = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null) },
                            ) { Text(peer.name) }
                        }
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
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        actions.pick,
                        Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        enabled = state.receiveEnabled,
                        shape = CircleShape,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Rounded.Upload, null, Modifier.size(18.dp))
                            Text(stringResource(R.string.pick_files))
                        }
                    }
                    FilledTonalButton(
                        actions.receive,
                        Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        enabled = state.receiveEnabled && !state.busy,
                        shape = CircleShape,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Rounded.Download, null, Modifier.size(18.dp))
                            Text(stringResource(R.string.receive_waiting))
                        }
                    }
                }
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    stringResource(R.string.receive_settings),
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.labelLarge,
                )
                SegmentedList(2) { index ->
                    if (index == 0) {
                        ExpressiveRow(
                            0,
                            2,
                            leading = { Icon(Icons.Rounded.Sync, null) },
                            supporting = { Text(stringResource(R.string.auto_receive_hint)) },
                            trailing = {
                                ExpressiveSwitch(
                                    state.autoReceive,
                                    actions.setAutoReceive,
                                    state.autoReceiveSupported && !state.busy,
                                )
                            },
                        ) { Text(stringResource(R.string.auto_receive)) }
                    } else {
                        ExpressiveRow(
                            1,
                            2,
                            onClick = actions.editFolder.takeIf { state.settingsEnabled && !state.busy },
                            leading = { Icon(Icons.Rounded.Folder, null) },
                            supporting = { Text(state.folder) },
                            trailing = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null) },
                        ) { Text(stringResource(R.string.receive_folder)) }
                    }
                }
            }
        }
        item {
            Text(
                stringResource(R.string.received_files),
                color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.labelLarge,
            )
        }
        if (state.files.isEmpty()) item { TonalCard { Text(stringResource(R.string.no_received_files)) } }
        if (state.files.isNotEmpty()) {
            item {
                SegmentedList(state.files.size) { index ->
                    val file = state.files[index]
                    ExpressiveRow(index, state.files.size, leading = { Icon(Icons.Rounded.Description, null) }, supporting = {
                        Column {
                            Text(file.displayMetadata())
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                TextButton({ actions.open(file, false) }) { Text(stringResource(R.string.open)) }
                                TextButton({ actions.open(file, true) }) { Text(stringResource(R.string.share)) }
                            }
                        }
                    }) { Text(file.name) }
                }
            }
        }
    }
}
