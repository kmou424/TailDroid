package moe.kmou424.taildroid.ui.screen.taildrop

import android.content.ActivityNotFoundException
import android.provider.DocumentsContract
import android.text.format.DateFormat
import android.text.format.Formatter
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.transfer.EXTERNAL_STORAGE_DOCUMENTS
import moe.kmou424.taildroid.transfer.ReceivedFile
import moe.kmou424.taildroid.transfer.relativeSharedPath
import moe.kmou424.taildroid.ui.component.dialog.ConfirmDialog
import moe.kmou424.taildroid.ui.theme.LocalUiMode
import moe.kmou424.taildroid.ui.theme.UiMode
import java.util.Date

@Composable
fun TaildropScreen(
    state: TaildropUiState,
    actions: TaildropActions,
) {
    val context = LocalContext.current
    var pendingDelete by remember { mutableStateOf<ReceivedFile?>(null) }
    val treePicker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            if (uri != null) {
                val folder = taildropFolderFromTreeUri(uri.toString())?.let(::normalizeTaildropFolder)
                if (folder == null) {
                    Toast.makeText(context, R.string.taildrop_unsupported_folder, Toast.LENGTH_SHORT).show()
                } else if (folder != state.folder) {
                    actions.setFolder(folder)
                }
            }
        }
    val pickFolder = {
        val initialUri =
            state.folder.relativeSharedPath()?.let { relative ->
                DocumentsContract.buildDocumentUri(EXTERNAL_STORAGE_DOCUMENTS, "primary:$relative")
            }
        try {
            treePicker.launch(initialUri)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(context, R.string.unavailable, Toast.LENGTH_SHORT).show()
        }
    }
    val confirmDelete: (ReceivedFile) -> Unit = { pendingDelete = it }
    when (LocalUiMode.current) {
        UiMode.Miuix -> TaildropMiuix(state, actions, pickFolder, confirmDelete)
        UiMode.Material -> TaildropMaterial(state, actions, pickFolder, confirmDelete)
    }
    pendingDelete?.let { file ->
        ConfirmDialog(
            title = stringResource(R.string.taildrop_delete_title),
            summary = stringResource(R.string.taildrop_delete_confirm, file.name),
            confirm = stringResource(R.string.delete),
            dismiss = { pendingDelete = null },
            action = {
                pendingDelete = null
                actions.delete(file)
            },
        )
    }
}

@Composable
internal fun TaildropShareOverlay(picker: TaildropTargetPicker) {
    when (LocalUiMode.current) {
        UiMode.Miuix -> TaildropShareOverlayMiuix(picker)
        UiMode.Material -> TaildropTargetSheetMaterial(picker)
    }
}

internal val TaildropTargetPicker.title: Int
    get() = if (sharedFiles == null) R.string.pick_peer else R.string.taildrop_send_to_device

internal val TaildropTargetPicker.emptyTitle: Int
    get() = if (emptyShare) R.string.taildrop_no_shared_files else R.string.taildrop_no_targets

internal val TaildropTargetPicker.emptyHint: Int
    get() = if (emptyShare) R.string.share_empty else R.string.taildrop_no_targets_hint

@Composable
internal fun SharedFilesSummary.badgeText(): String {
    val label = singleName ?: pluralStringResource(R.plurals.taildrop_shared_files, count, count)
    val size = totalBytes ?: return label
    return stringResource(R.string.taildrop_files_with_size, label, Formatter.formatShortFileSize(LocalContext.current, size))
}

internal val TaildropUiState.sendHint: Int
    get() =
        when {
            !receiveEnabled -> R.string.socket_unavailable
            autoReceive -> R.string.send_auto_receive_hint
            else -> R.string.send_manual_receive_hint
        }

internal data class ReceivedFileMetadata(
    val size: String,
    val timestamp: String,
)

@Composable
internal fun ReceivedFile.displayMetadata(): ReceivedFileMetadata {
    val context = LocalContext.current
    val time = Date(modified * 1000L)
    val stamp = "${DateFormat.getMediumDateFormat(context).format(time)} ${DateFormat.getTimeFormat(context).format(time)}"
    return ReceivedFileMetadata(Formatter.formatShortFileSize(context, sizeBytes), stamp)
}
