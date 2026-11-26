package moe.kmou424.taildroid.ui.screen.accounts

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.ui.component.dialog.ConfirmDialog
import moe.kmou424.taildroid.ui.component.miuix.MiuixPageScaffold
import moe.kmou424.taildroid.ui.component.miuix.MiuixSettingsGroup
import top.yukonga.miuix.kmp.basic.TextButton

@Composable
fun AccountsMiuix(
    state: AccountsUiState,
    actions: AccountsActions,
) {
    MiuixPageScaffold(
        stringResource(R.string.accounts),
        back = actions.back,
        refresh = actions.refresh.takeIf { state.available },
        refreshing = state.busy,
        overlay = {
            if (state.confirm) {
                val title = stringResource(R.string.logout)
                ConfirmDialog(title, stringResource(R.string.confirm_logout), title, actions.dismiss, actions.logout)
            }
        },
    ) {
        item { MiuixSettingsGroup(state.group(actions)) }
        item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(stringResource(R.string.add_account), actions.add, enabled = state.available && !state.busy)
                TextButton(
                    stringResource(R.string.logout),
                    actions.confirmLogout,
                    enabled =
                        state.available && !state.busy && state.accounts.orEmpty().any { it.active },
                )
            }
        }
    }
}
