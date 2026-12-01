package moe.kmou424.taildroid.ui.screen.accounts

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import moe.kmou424.taildroid.ui.theme.LocalUiMode
import moe.kmou424.taildroid.ui.theme.UiMode

@Composable
fun AccountsScreen(
    state: AccountsUiState,
    actions: AccountsActions,
) {
    var confirm by rememberSaveable { mutableStateOf(false) }
    var confirmCancelLogin by rememberSaveable { mutableStateOf(false) }
    var editingControlServer by rememberSaveable { mutableStateOf(false) }
    val canCancel = state.pendingLogin != null
    LaunchedEffect(canCancel) {
        if (!canCancel) confirmCancelLogin = false
    }
    val resolved =
        state.copy(
            confirm = confirm,
            editingControlServer = editingControlServer,
            confirmCancelLogin = confirmCancelLogin,
        )
    val bound =
        actions.copy(
            confirmLogout = { confirm = true },
            dismiss = { confirm = false },
            logout = {
                confirm = false
                actions.logout()
            },
            requestCancelLogin = { if (canCancel) confirmCancelLogin = true },
            dismissCancelLogin = { confirmCancelLogin = false },
            cancelLogin = {
                confirmCancelLogin = false
                if (canCancel) actions.cancelLogin()
            },
            editControlServer = { if (state.canAddAccount) editingControlServer = true },
            dismissControlServer = { editingControlServer = false },
            login = { if (state.canAddAccount) actions.login(it) },
        )
    when (LocalUiMode.current) {
        UiMode.Miuix -> AccountsMiuix(resolved, bound)
        UiMode.Material -> AccountsMaterial(resolved, bound)
    }
}
