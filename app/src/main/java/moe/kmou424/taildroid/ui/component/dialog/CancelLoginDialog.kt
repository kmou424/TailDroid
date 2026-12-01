package moe.kmou424.taildroid.ui.component.dialog

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import moe.kmou424.taildroid.R

@Composable
internal fun CancelLoginDialog(
    previousAccountName: String?,
    dismiss: () -> Unit,
    confirm: () -> Unit,
) {
    ConfirmDialog(
        title = stringResource(R.string.cancel_sign_in),
        summary =
            if (previousAccountName == null) {
                stringResource(R.string.cancel_sign_in_local)
            } else {
                stringResource(R.string.cancel_sign_in_restore, previousAccountName)
            },
        confirm = stringResource(R.string.cancel_sign_in_confirm),
        dismiss = dismiss,
        action = confirm,
    )
}
