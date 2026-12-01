package moe.kmou424.taildroid.ui.screen.taildrop

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.core.DEFAULT_TAILDROP_DIR
import moe.kmou424.taildroid.core.Peer
import moe.kmou424.taildroid.core.taildropOnlineEligible
import moe.kmou424.taildroid.transfer.ReceivedFile
import moe.kmou424.taildroid.ui.component.PageAction
import moe.kmou424.taildroid.ui.component.miuix.MiuixActionMenu
import moe.kmou424.taildroid.ui.component.miuix.MiuixDialog
import moe.kmou424.taildroid.ui.component.miuix.MiuixDialogAction
import moe.kmou424.taildroid.ui.component.miuix.MiuixEmptyState
import moe.kmou424.taildroid.ui.component.miuix.MiuixPageIconButton
import moe.kmou424.taildroid.ui.component.miuix.MiuixPageScaffold
import moe.kmou424.taildroid.ui.component.miuix.MiuixSettingGroup
import moe.kmou424.taildroid.ui.component.miuix.MiuixSheet
import moe.kmou424.taildroid.ui.component.miuix.MiuixTaildroidIcons
import moe.kmou424.taildroid.ui.component.resolvedColorMode
import moe.kmou424.taildroid.ui.component.statustag.StatusTagMiuix
import moe.kmou424.taildroid.ui.screen.peers.PeerIconMiuix
import moe.kmou424.taildroid.ui.theme.HeroKind
import moe.kmou424.taildroid.ui.theme.StatusTone
import moe.kmou424.taildroid.ui.theme.TaildroidDesignTokens
import moe.kmou424.taildroid.ui.theme.UiMode
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Folder
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun TaildropMiuix(
    state: TaildropUiState,
    actions: TaildropActions,
    editFolder: () -> Unit,
    folderEdit: TaildropFolderEdit?,
) {
    MiuixPageScaffold(
        stringResource(R.string.taildrop),
        actions = {
            MiuixPageIconButton(
                MiuixTaildroidIcons.DownloadArrow,
                stringResource(R.string.receive_waiting),
                actions.receive,
                state.receiveEnabled && !state.busy,
            )
        },
        overlay = {
            if (folderEdit != null) TaildropFolderDialogMiuix(folderEdit)
            if (state.choosing) {
                TaildropTargetSheetMiuix(
                    TaildropTargetPicker(state.targets, select = actions.select, dismiss = actions.dismiss),
                )
            }
        },
    ) {
        item {
            val palette = TaildroidDesignTokens.hero(HeroKind.Offline, resolvedColorMode(), UiMode.Miuix)
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(Brush.linearGradient(listOf(palette.start, palette.end)), RoundedCornerShape(20.dp))
                    .padding(horizontal = 20.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Button(
                    actions.pick,
                    Modifier.fillMaxWidth(),
                    enabled = state.receiveEnabled,
                    minHeight = 48.dp,
                    cornerRadius = ButtonDefaults.CornerRadius,
                    colors = ButtonDefaults.buttonColorsPrimary(),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(MiuixTaildroidIcons.UploadArrow, null, Modifier.size(18.dp))
                        Text(stringResource(R.string.pick_files))
                    }
                }
                Text(
                    stringResource(state.sendHint),
                    Modifier.fillMaxWidth(),
                    color = palette.summary,
                    style = MiuixTheme.textStyles.footnote1,
                    textAlign = TextAlign.Center,
                )
            }
        }
        item {
            SmallTitle(stringResource(R.string.receive_settings))
            MiuixSettingGroup {
                SwitchPreference(
                    checked = state.autoReceive,
                    onCheckedChange = actions.setAutoReceive,
                    title = stringResource(R.string.auto_receive),
                    summary = stringResource(R.string.auto_receive_hint),
                    startAction = { Icon(MiuixTaildroidIcons.Refresh, null) },
                    enabled = state.autoReceiveSupported && !state.busy,
                )
                ArrowPreference(
                    stringResource(R.string.receive_folder),
                    summary = state.folder,
                    onClick = editFolder,
                    startAction = { Icon(MiuixIcons.Folder, null) },
                    enabled = state.settingsEnabled && !state.busy,
                )
            }
        }
        item {
            SmallTitle(stringResource(R.string.received_files))
            if (state.files.isEmpty()) {
                MiuixEmptyState(MiuixTaildroidIcons.File, R.string.no_received_files, R.string.empty_received_hint)
            } else {
                MiuixSettingGroup {
                    state.files.forEachIndexed { index, file ->
                        key(file.path) {
                            if (index != 0) HorizontalDivider(Modifier.padding(start = 52.dp, end = 16.dp))
                            ReceivedFileMiuix(file, actions)
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun TaildropShareOverlayMiuix(picker: TaildropTargetPicker) {
    BackHandler(onBack = picker.dismiss)
    Scaffold(modifier = Modifier.fillMaxSize(), containerColor = Color.Transparent) {
        TaildropTargetSheetMiuix(picker)
    }
}

@Composable
private fun TaildropTargetSheetMiuix(picker: TaildropTargetPicker) {
    MiuixSheet(title = null, dismiss = picker.dismiss) { padding ->
        Column(Modifier.fillMaxWidth().padding(padding), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val colors = MiuixTheme.colorScheme
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(picker.title), Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                picker.sharedFiles?.takeIf { it.count > 0 }?.let {
                    Text(
                        it.badgeText(),
                        Modifier
                            .weight(1f, fill = false)
                            .background(colors.secondaryContainer, CircleShape)
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        color = colors.onSecondaryContainer,
                        style = MiuixTheme.textStyles.footnote1,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (picker.emptyShare || picker.targets.isEmpty()) {
                MiuixEmptyState(MiuixTaildroidIcons.UploadArrow, picker.emptyTitle, picker.emptyHint, helperMaxLines = 2)
            } else {
                MiuixSettingGroup {
                    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 360.dp)) {
                        items(picker.targets, key = { it.id }) { peer ->
                            TaildropTargetRowMiuix(peer) { picker.select(peer) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TaildropTargetRowMiuix(
    peer: Peer,
    select: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = select).padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val online = peer.taildropOnlineEligible
        PeerIconMiuix(peer, online)
        Column(Modifier.weight(1f)) {
            Text(peer.name, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
            Text(
                listOfNotNull(peer.target, peer.os.takeIf(String::isNotBlank)).joinToString("  "),
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                style = MiuixTheme.textStyles.footnote1.merge(TaildroidDesignTokens.Numerals),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        StatusTagMiuix(
            stringResource(if (online) R.string.online else R.string.offline),
            if (online) StatusTone.POSITIVE else StatusTone.NEUTRAL,
        )
    }
}

@Composable
private fun TaildropFolderDialogMiuix(edit: TaildropFolderEdit) {
    MiuixDialog(title = stringResource(R.string.receive_folder), dismiss = edit.dismiss) {
        val colors = MiuixTheme.colorScheme
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            TextField(
                edit.draft,
                edit.change,
                Modifier.fillMaxWidth().then(if (edit.valid) Modifier else Modifier.border(1.dp, colors.error, RoundedCornerShape(12.dp))),
                singleLine = true,
            )
            if (!edit.valid) {
                Text(stringResource(R.string.taildrop_invalid_folder), color = colors.error, style = MiuixTheme.textStyles.footnote1)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(stringResource(R.string.taildrop_pick_folder), edit.pick)
                TextButton(
                    stringResource(R.string.taildrop_reset_folder),
                    { edit.change(DEFAULT_TAILDROP_DIR) },
                    enabled = edit.draft != DEFAULT_TAILDROP_DIR,
                )
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MiuixDialogAction(stringResource(R.string.cancel), edit.dismiss, Modifier.weight(1f))
                TextButton(
                    stringResource(R.string.save),
                    edit.save,
                    Modifier.weight(1f),
                    enabled = edit.valid,
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                )
            }
        }
    }
}

@Composable
private fun ReceivedFileMiuix(
    file: ReceivedFile,
    actions: TaildropActions,
) {
    var expanded by remember { mutableStateOf(false) }
    val open = { actions.open(file, false) }
    val share = { actions.open(file, true) }
    val openLabel = stringResource(R.string.open)
    val shareLabel = stringResource(R.string.share)
    val colors = MiuixTheme.colorScheme
    val metadata = file.displayMetadata()
    Box {
        BasicComponent(
            title = file.name,
            summary = "${metadata.size}  ${metadata.timestamp}",
            modifier =
                Modifier.combinedClickable(
                    onClickLabel = openLabel,
                    onClick = open,
                    onLongClickLabel =
                        stringResource(
                            R.string.file_actions,
                        ),
                    onLongClick = {
                        expanded =
                            true
                    },
                ),
            startAction = { Icon(MiuixTaildroidIcons.File, null) },
            endActions = {
                IconButton(
                    onClick = share,
                    backgroundColor = colors.onSurface.copy(alpha = 0.07f),
                    cornerRadius = 24.dp,
                    minHeight = 48.dp,
                    minWidth = 48.dp,
                ) { Icon(MiuixTaildroidIcons.Share, shareLabel, Modifier.size(20.dp), tint = colors.onSurfaceVariantSummary) }
            },
        )
        MiuixActionMenu(
            expanded,
            { expanded = false },
            listOf(
                PageAction(stringResource(R.string.taildrop_locate_file), MiuixIcons.Folder, run = { actions.locate(file) }),
                PageAction(shareLabel, MiuixTaildroidIcons.Share, run = share),
            ),
        )
    }
}
