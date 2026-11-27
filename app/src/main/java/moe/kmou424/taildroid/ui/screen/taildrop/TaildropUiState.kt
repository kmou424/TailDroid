package moe.kmou424.taildroid.ui.screen.taildrop

import moe.kmou424.taildroid.core.Peer
import moe.kmou424.taildroid.transfer.ReceivedFile

data class TaildropUiState(
    val folder: String,
    val receiveEnabled: Boolean,
    val autoReceive: Boolean,
    val busy: Boolean,
    val files: List<ReceivedFile> = emptyList(),
    val targets: List<Peer> = emptyList(),
    val choosing: Boolean = false,
    val shareOnly: Boolean = false,
    val emptyShare: Boolean = false,
    val settingsEnabled: Boolean = false,
    val autoReceiveSupported: Boolean = false,
    val editingFolder: Boolean = false,
)

data class TaildropActions(
    val receive: () -> Unit = {},
    val setAutoReceive: (Boolean) -> Unit = {},
    val setFolder: (String) -> Unit = {},
    val pick: () -> Unit = {},
    val open: (ReceivedFile, Boolean) -> Unit = { _, _ -> },
    val select: (Peer) -> Unit = {},
    val dismiss: () -> Unit = {},
    val editFolder: () -> Unit = {},
    val dismissFolder: () -> Unit = {},
)
