package moe.kmou424.taildroid.ui.component

import androidx.compose.ui.graphics.vector.ImageVector

internal data class PageAction(
    val label: String,
    val icon: ImageVector,
    val enabled: Boolean = true,
    val destructive: Boolean = false,
    val run: () -> Unit,
)
