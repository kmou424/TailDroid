package moe.kmou424.taildroid.ui.screen.taildrop

import android.text.format.DateFormat
import android.text.format.Formatter
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.transfer.ReceivedFile
import moe.kmou424.taildroid.ui.component.EditRequest
import moe.kmou424.taildroid.ui.text
import moe.kmou424.taildroid.ui.theme.LocalUiMode
import moe.kmou424.taildroid.ui.theme.UiMode
import java.util.Date

@Composable
fun TaildropScreen(
    state: TaildropUiState,
    actions: TaildropActions,
) {
    var edit by rememberSaveable { mutableStateOf(false) }
    val renderState = state.copy(editingFolder = edit)
    val callbacks = actions.copy(editFolder = { edit = true }, dismissFolder = { edit = false })
    when (LocalUiMode.current) {
        UiMode.Miuix -> TaildropMiuix(renderState, callbacks)
        UiMode.Material -> TaildropMaterial(renderState, callbacks)
    }
}

internal fun TaildropUiState.folderRequest(actions: TaildropActions) =
    EditRequest(text(R.string.receive_folder), folder, save = actions.setFolder)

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
