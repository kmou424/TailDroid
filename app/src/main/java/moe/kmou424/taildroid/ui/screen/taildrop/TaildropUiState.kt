package moe.kmou424.taildroid.ui.screen.taildrop

import moe.kmou424.taildroid.core.Peer
import moe.kmou424.taildroid.transfer.EXTERNAL_STORAGE_DOCUMENTS
import moe.kmou424.taildroid.transfer.ReceivedFile
import moe.kmou424.taildroid.transfer.SDCARD_ROOT
import moe.kmou424.taildroid.transfer.relativeSharedPath
import java.net.URI
import java.net.URISyntaxException

data class TaildropUiState(
    val folder: String,
    val receiveEnabled: Boolean,
    val autoReceive: Boolean,
    val busy: Boolean,
    val files: List<ReceivedFile> = emptyList(),
    val targets: List<Peer> = emptyList(),
    val choosing: Boolean = false,
    val settingsEnabled: Boolean = false,
    val autoReceiveSupported: Boolean = false,
)

data class TaildropActions(
    val receive: () -> Unit = {},
    val setAutoReceive: (Boolean) -> Unit = {},
    val setFolder: (String) -> Unit = {},
    val pick: () -> Unit = {},
    val open: (ReceivedFile, Boolean) -> Unit = { _, _ -> },
    val locate: (ReceivedFile) -> Unit = {},
    val select: (Peer) -> Unit = {},
    val dismiss: () -> Unit = {},
)

internal data class TaildropFolderEdit(
    val draft: String,
    val change: (String) -> Unit,
    val pick: () -> Unit,
    val save: () -> Unit,
    val dismiss: () -> Unit,
) {
    val valid = normalizeTaildropFolder(draft) != null
}

internal data class TaildropTargetPicker(
    val targets: List<Peer>,
    val sharedFiles: SharedFilesSummary? = null,
    val select: (Peer) -> Unit,
    val dismiss: () -> Unit,
) {
    val emptyShare get() = sharedFiles?.count == 0
}

internal data class SharedFilesSummary(
    val count: Int,
    val singleName: String? = null,
    val totalBytes: Long? = null,
)

private val folderCharacters = Regex("[A-Za-z0-9_./+=,@%' -]+")

internal fun normalizeTaildropFolder(draft: String): String? {
    val relative = draft.relativeSharedPath() ?: return null
    if (!relative.matches(folderCharacters)) return null
    if (relative.removeSuffix("/").split('/').any { it.isEmpty() || it == "." || it == ".." }) return null
    return draft.removeSuffix("/")
}

internal fun taildropFolderFromTreeUri(value: String): String? {
    val uri =
        try {
            URI(value)
        } catch (_: URISyntaxException) {
            return null
        }
    if (uri.scheme != "content" || uri.rawAuthority != EXTERNAL_STORAGE_DOCUMENTS) return null
    val encodedPath = uri.rawPath ?: return null
    if (!encodedPath.startsWith("/tree/") || '/' in encodedPath.removePrefix("/tree/")) return null
    val documentId = uri.path.removePrefix("/tree/")
    if (!documentId.startsWith("primary:")) return null
    val relative = documentId.removePrefix("primary:").takeIf(String::isNotEmpty) ?: return null
    return "$SDCARD_ROOT/$relative"
}
