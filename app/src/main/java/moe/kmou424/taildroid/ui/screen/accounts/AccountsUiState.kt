package moe.kmou424.taildroid.ui.screen.accounts

import moe.kmou424.taildroid.BusyAction
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.core.Account
import moe.kmou424.taildroid.core.PendingLoginState
import moe.kmou424.taildroid.ui.component.EditRequest
import moe.kmou424.taildroid.ui.component.SettingEntry
import moe.kmou424.taildroid.ui.component.SettingSection
import moe.kmou424.taildroid.ui.text

data class AccountsUiState(
    val accounts: List<Account>?,
    val available: Boolean,
    val busy: Boolean,
    val confirm: Boolean = false,
    val controlUrl: String? = null,
    val editingControlServer: Boolean = false,
    val busyAction: BusyAction? = null,
    val pendingLogin: PendingLoginState? = null,
    val previousAccountName: String? = null,
    val confirmCancelLogin: Boolean = false,
) {
    val rows get() = accounts.orEmpty()
    val canManage get() = available && !busy
    val canAddAccount get() = canManage && pendingLogin == null
    val newSignIn get() = pendingLogin.takeUnless { it is PendingLoginState.PendingReauth }
    val canOpenPendingAuth: Boolean get() = !busy
    val canCancelPendingLogin: Boolean get() = pendingLogin != null && busyAction != BusyAction.AccountMutation
    val showCancelLoginConfirmation get() = pendingLogin != null && confirmCancelLogin
    val canSignOut get() = canManage && rows.any { it.active }
    val loading get() = available && accounts == null && busy
    val addingAccount get() = busyAction == BusyAction.AddAccount
    val emptyHint get() = if (available) R.string.empty_accounts_hint else R.string.empty_accounts_unavailable_hint

    internal fun reauthFor(account: Account) = (pendingLogin as? PendingLoginState.PendingReauth)?.takeIf { it.accountId == account.id }

    internal fun canSelect(account: Account) = canManage && !account.active && reauthFor(account) == null

    fun controlServer(actions: AccountsActions): SettingSection =
        SettingSection(
            text(R.string.control_server_section),
            listOf(
                SettingEntry.Link(
                    text(R.string.control_server),
                    controlUrl?.let { if (it.isDefaultControlUrl()) text(R.string.control_server_default) else text(it) },
                    enabled = canAddAccount,
                    click = actions.editControlServer,
                ),
            ),
        )

    fun controlServerRequest(actions: AccountsActions): EditRequest =
        EditRequest(text(R.string.control_server), controlUrl.orEmpty(), text(R.string.control_server_hint), actions.login)
}

internal val PendingLoginState.summary
    get() = if (authUrl == null) R.string.pending_sign_in_requesting else R.string.pending_sign_in_open

internal val PendingLoginState.tag
    get() = if (this is PendingLoginState.PendingReauth) R.string.pending_reauth_tag else R.string.pending_sign_in_tag

private fun String.isDefaultControlUrl(): Boolean {
    val normalized = trimEnd('/')
    return isBlank() ||
        normalized.equals("https://controlplane.tailscale.com", ignoreCase = true) ||
        normalized.equals("https://login.tailscale.com", ignoreCase = true)
}

data class AccountsActions(
    val back: () -> Unit,
    val refresh: () -> Unit,
    val select: (String) -> Unit,
    val login: (String) -> Unit,
    val logout: () -> Unit,
    val openAuth: (String) -> Unit = {},
    val cancelLogin: () -> Unit = {},
    val requestCancelLogin: () -> Unit = {},
    val dismissCancelLogin: () -> Unit = {},
    val confirmLogout: () -> Unit = {},
    val dismiss: () -> Unit = {},
    val editControlServer: () -> Unit = {},
    val dismissControlServer: () -> Unit = {},
)
