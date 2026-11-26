package moe.kmou424.taildroid.ui.screen.taildrop

import moe.kmou424.taildroid.core.Peer
import moe.kmou424.taildroid.transfer.ReceivedFile

data class TaildropUiState(
    val folder: String,
    val receiveEnabled: Boolean,
    val foreground: Boolean,
    val busy: Boolean,
    val files: List<ReceivedFile> = emptyList(),
    val targets: List<Peer> = emptyList(),
    val choosing: Boolean = false,
    val shareOnly: Boolean = false,
    val emptyShare: Boolean = false,
)

data class TaildropActions(
    val receive: () -> Unit = {},
    val foreground: (Boolean) -> Unit = {},
    val pick: () -> Unit = {},
    val open: (ReceivedFile, Boolean) -> Unit = { _, _ -> },
    val select: (Peer) -> Unit = {},
    val dismiss: () -> Unit = {},
)
