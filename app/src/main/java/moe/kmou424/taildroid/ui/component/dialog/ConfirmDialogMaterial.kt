package moe.kmou424.taildroid.ui.component.dialog

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import moe.kmou424.taildroid.R

@Composable
fun ConfirmDialogMaterial(
    title: String,
    summary: String,
    confirm: String,
    dismiss: () -> Unit,
    action: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(title) },
        text = { Text(summary) },
        dismissButton = { TextButton(onClick = dismiss) { Text(stringResource(R.string.cancel)) } },
        confirmButton = { TextButton(onClick = action) { Text(confirm) } },
    )
}
