package moe.kmou424.taildroid.ui.component.dialog

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.ui.component.miuix.MiuixDialog
import moe.kmou424.taildroid.ui.component.miuix.MiuixDialogAction

@Composable
fun ConfirmDialogMiuix(
    title: String,
    summary: String,
    confirm: String,
    dismiss: () -> Unit,
    action: () -> Unit,
) {
    MiuixDialog(title = title, dismiss = dismiss, summary = summary) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MiuixDialogAction(stringResource(R.string.cancel), dismiss, Modifier.weight(1f))
            MiuixDialogAction(confirm, action, Modifier.weight(1f))
        }
    }
}
