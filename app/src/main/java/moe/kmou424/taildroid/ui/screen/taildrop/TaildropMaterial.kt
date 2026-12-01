package moe.kmou424.taildroid.ui.screen.taildrop

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.core.DEFAULT_TAILDROP_DIR
import moe.kmou424.taildroid.core.taildropOnlineEligible
import moe.kmou424.taildroid.transfer.ReceivedFile
import moe.kmou424.taildroid.ui.component.PageAction
import moe.kmou424.taildroid.ui.component.material.ExpressiveRow
import moe.kmou424.taildroid.ui.component.material.ExpressiveScaffold
import moe.kmou424.taildroid.ui.component.material.ExpressiveSwitch
import moe.kmou424.taildroid.ui.component.material.MaterialActionMenu
import moe.kmou424.taildroid.ui.component.material.MaterialEmptyState
import moe.kmou424.taildroid.ui.component.material.MaterialPageIconButton
import moe.kmou424.taildroid.ui.component.material.SegmentedList
import moe.kmou424.taildroid.ui.component.resolvedColorMode
import moe.kmou424.taildroid.ui.component.statustag.StatusTagMaterial
import moe.kmou424.taildroid.ui.screen.peers.PeerIconMaterial
import moe.kmou424.taildroid.ui.theme.HeroKind
import moe.kmou424.taildroid.ui.theme.StatusTone
import moe.kmou424.taildroid.ui.theme.TaildroidDesignTokens
import moe.kmou424.taildroid.ui.theme.UiMode

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TaildropMaterial(
    state: TaildropUiState,
    actions: TaildropActions,
    editFolder: () -> Unit,
    folderEdit: TaildropFolderEdit?,
) {
    ExpressiveScaffold(
        stringResource(R.string.taildrop),
        actions = {
            MaterialPageIconButton(
                Icons.Rounded.Download,
                stringResource(R.string.receive_waiting),
                actions.receive,
                state.receiveEnabled && !state.busy,
            )
        },
        overlay = {
            if (folderEdit != null) TaildropFolderDialogMaterial(folderEdit)
            if (state.choosing) {
                TaildropTargetSheetMaterial(TaildropTargetPicker(state.targets, select = actions.select, dismiss = actions.dismiss))
            }
        },
    ) {
        item {
            val palette = TaildroidDesignTokens.hero(HeroKind.Offline, resolvedColorMode(), UiMode.Material)
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(Brush.linearGradient(listOf(palette.start, palette.end)), RoundedCornerShape(28.dp))
                    .padding(horizontal = 22.dp, vertical = 20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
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
                Text(
                    stringResource(state.sendHint),
                    Modifier.fillMaxWidth(),
                    color = palette.summary,
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Center,
                )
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
                            onClick = editFolder.takeIf { state.settingsEnabled && !state.busy },
                            leading = { Icon(Icons.Rounded.Folder, null) },
                            supporting = { Text(state.folder) },
                            trailing = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null) },
                        ) { Text(stringResource(R.string.receive_folder)) }
                    }
                }
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    stringResource(R.string.received_files),
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.labelLarge,
                )
                if (state.files.isEmpty()) {
                    MaterialEmptyState(Icons.Rounded.Description, R.string.no_received_files, R.string.empty_received_hint)
                } else {
                    SegmentedList(state.files.size) { index ->
                        val file = state.files[index]
                        key(file.path) {
                            ReceivedFileMaterial(file, index, state.files.size, actions)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TaildropTargetSheetMaterial(picker: TaildropTargetPicker) {
    ModalBottomSheet(
        onDismissRequest = picker.dismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        val colors = MaterialTheme.colorScheme
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(picker.title), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
            picker.sharedFiles?.takeIf { it.count > 0 }?.let {
                Text(
                    it.badgeText(),
                    Modifier
                        .weight(1f, fill = false)
                        .background(colors.secondaryContainer, CircleShape)
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                    color = colors.onSecondaryContainer,
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (picker.emptyShare || picker.targets.isEmpty()) {
            Box(Modifier.padding(16.dp)) {
                MaterialEmptyState(Icons.Rounded.Upload, picker.emptyTitle, picker.emptyHint, helperMaxLines = 2)
            }
        } else {
            LazyColumn(
                Modifier.fillMaxWidth().heightIn(max = 360.dp),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                itemsIndexed(picker.targets, key = { _, peer -> peer.id }) { index, peer ->
                    val online = peer.taildropOnlineEligible
                    ExpressiveRow(
                        index,
                        picker.targets.size,
                        onClick = { picker.select(peer) },
                        leading = { PeerIconMaterial(peer, online) },
                        supporting = {
                            Text(
                                listOfNotNull(peer.target, peer.os.takeIf(String::isNotBlank)).joinToString("  "),
                                style = MaterialTheme.typography.bodySmall.merge(TaildroidDesignTokens.Numerals),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        trailing = {
                            StatusTagMaterial(
                                stringResource(if (online) R.string.online else R.string.offline),
                                if (online) StatusTone.POSITIVE else StatusTone.NEUTRAL,
                            )
                        },
                    ) { Text(peer.name, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                }
            }
        }
    }
}

@Composable
private fun TaildropFolderDialogMaterial(edit: TaildropFolderEdit) {
    AlertDialog(
        onDismissRequest = edit.dismiss,
        title = { Text(stringResource(R.string.receive_folder)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    edit.draft,
                    edit.change,
                    Modifier.fillMaxWidth(),
                    singleLine = true,
                    isError = !edit.valid,
                    supportingText =
                        if (edit.valid) {
                            null
                        } else {
                            { Text(stringResource(R.string.taildrop_invalid_folder)) }
                        },
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(edit.pick) { Text(stringResource(R.string.taildrop_pick_folder)) }
                    FilledTonalButton(onClick = { edit.change(DEFAULT_TAILDROP_DIR) }, enabled = edit.draft != DEFAULT_TAILDROP_DIR) {
                        Text(stringResource(R.string.taildrop_reset_folder))
                    }
                }
            }
        },
        dismissButton = { TextButton(edit.dismiss) { Text(stringResource(R.string.cancel)) } },
        confirmButton = { TextButton(edit.save, enabled = edit.valid) { Text(stringResource(R.string.save)) } },
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ReceivedFileMaterial(
    file: ReceivedFile,
    index: Int,
    count: Int,
    actions: TaildropActions,
) {
    var expanded by remember { mutableStateOf(false) }
    val open = { actions.open(file, false) }
    val share = { actions.open(file, true) }
    val openLabel = stringResource(R.string.open)
    val shareLabel = stringResource(R.string.share)
    val actionLabel = stringResource(R.string.file_actions)
    Box {
        ExpressiveRow(
            index,
            count,
            modifier =
                Modifier.clip(ListItemDefaults.segmentedShapes(index, count).shape).combinedClickable(
                    onClickLabel = openLabel,
                    onClick = open,
                    onLongClickLabel = actionLabel,
                    onLongClick = { expanded = true },
                ),
            leading = { Icon(Icons.Rounded.Description, null) },
            supporting = {
                val metadata = file.displayMetadata()
                val style = MaterialTheme.typography.bodySmall.merge(TaildroidDesignTokens.Numerals)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(metadata.size, style = style, color = MaterialTheme.colorScheme.onSurface)
                    Text(metadata.timestamp, style = style, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            trailing = {
                FilledTonalIconButton(onClick = share) { Icon(Icons.Rounded.Share, shareLabel, Modifier.size(20.dp)) }
            },
        ) { Text(file.name) }
        Box(Modifier.align(Alignment.BottomEnd)) {
            MaterialActionMenu(
                expanded,
                { expanded = false },
                listOf(
                    PageAction(stringResource(R.string.taildrop_locate_file), Icons.Rounded.Folder, run = { actions.locate(file) }),
                    PageAction(shareLabel, Icons.Rounded.Share, run = share),
                ),
            )
        }
    }
}
