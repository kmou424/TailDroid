package moe.kmou424.taildroid.ui.screen.accounts

import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.core.Account
import moe.kmou424.taildroid.ui.component.SettingEntry
import moe.kmou424.taildroid.ui.component.SettingSection
import moe.kmou424.taildroid.ui.text
import moe.kmou424.taildroid.ui.theme.StatusTone

data class AccountsUiState(
    val accounts: List<Account>?,
    val available: Boolean,
    val busy: Boolean,
    val confirm: Boolean = false,
) {
    fun group(actions: AccountsActions): SettingSection {
        val rows =
            accounts.orEmpty().map { account ->
                val title = text(account.name.ifBlank { account.id })
                val tailnet = account.tailnet.takeIf(String::isNotBlank)?.let(::text)
                if (account.active) {
                    SettingEntry.Badge(title, tailnet, text(R.string.active_account), StatusTone.POSITIVE)
                } else {
                    SettingEntry.Link(title, tailnet) { if (!busy) actions.select(account.id) }
                }
            }
        return SettingSection(
            null,
            rows.ifEmpty {
                listOf(
                    SettingEntry.Value(
                        text(R.string.accounts),
                        text(
                            if (available &&
                                accounts == null &&
                                busy
                            ) {
                                R.string.loading
                            } else {
                                R.string.empty
                            },
                        ),
                    ),
                )
            },
        )
    }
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
