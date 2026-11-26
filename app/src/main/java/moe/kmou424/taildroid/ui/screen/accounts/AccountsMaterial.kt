package moe.kmou424.taildroid.ui.screen.accounts

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.ui.component.dialog.ConfirmDialog
import moe.kmou424.taildroid.ui.component.material.ExpressiveScaffold
import moe.kmou424.taildroid.ui.component.material.ExpressiveSettingsGroup

@Composable
fun AccountsMaterial(
    state: AccountsUiState,
    actions: AccountsActions,
) {
    ExpressiveScaffold(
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
        item { ExpressiveSettingsGroup(state.group(actions)) }
        item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(actions.add, enabled = state.available && !state.busy) { Text(stringResource(R.string.add_account)) }
                TextButton(
                    actions.confirmLogout,
                    enabled =
                        state.available &&
                            !state.busy &&
                            state.accounts.orEmpty().any {
                                it.active
                            },
                ) { Text(stringResource(R.string.logout)) }
            }
        }
    }
}
