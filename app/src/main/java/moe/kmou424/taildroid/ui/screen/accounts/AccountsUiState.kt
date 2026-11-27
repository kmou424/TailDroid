package moe.kmou424.taildroid.ui.screen.accounts

import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.core.Account

data class AccountsUiState(
    val accounts: List<Account>?,
    val available: Boolean,
    val busy: Boolean,
    val confirm: Boolean = false,
) {
    val rows get() = accounts.orEmpty()
    val canManage get() = available && !busy
    val canSignOut get() = canManage && rows.any { it.active }
    val loading get() = available && accounts == null && busy
    val emptyHint get() = if (available) R.string.empty_accounts_hint else R.string.empty_accounts_unavailable_hint
}

data class AccountsActions(
    val back: () -> Unit,
    val refresh: () -> Unit,
    val select: (String) -> Unit,
    val add: () -> Unit,
    val logout: () -> Unit,
    val confirmLogout: () -> Unit = {},
    val dismiss: () -> Unit = {},
)
