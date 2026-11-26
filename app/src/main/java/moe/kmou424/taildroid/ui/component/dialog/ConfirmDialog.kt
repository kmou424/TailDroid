package moe.kmou424.taildroid.ui.component.dialog

import androidx.compose.runtime.Composable
import moe.kmou424.taildroid.ui.theme.LocalUiMode
import moe.kmou424.taildroid.ui.theme.UiMode

@Composable
fun ConfirmDialog(
    title: String,
    summary: String,
    confirm: String,
    dismiss: () -> Unit,
    action: () -> Unit,
) {
    when (LocalUiMode.current) {
        UiMode.Miuix -> ConfirmDialogMiuix(title, summary, confirm, dismiss, action)
        UiMode.Material -> ConfirmDialogMaterial(title, summary, confirm, dismiss, action)
    }
}
