package moe.kmou424.taildroid.ui.screen.accounts

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.ui.component.PageAction
import moe.kmou424.taildroid.ui.component.dialog.ConfirmDialog
import moe.kmou424.taildroid.ui.component.material.ExpressiveEditDialog
import moe.kmou424.taildroid.ui.component.material.ExpressiveRow
import moe.kmou424.taildroid.ui.component.material.ExpressiveScaffold
import moe.kmou424.taildroid.ui.component.material.ExpressiveSettingsGroup
import moe.kmou424.taildroid.ui.component.material.MaterialEmptyState
import moe.kmou424.taildroid.ui.component.material.MaterialOverflowMenu
import moe.kmou424.taildroid.ui.component.material.MaterialPageIconButton
import moe.kmou424.taildroid.ui.component.material.SegmentedList
import moe.kmou424.taildroid.ui.component.material.TonalCard
import moe.kmou424.taildroid.ui.component.statustag.StatusTagMaterial
import moe.kmou424.taildroid.ui.theme.StatusTone

@Composable
fun AccountsMaterial(
    state: AccountsUiState,
    actions: AccountsActions,
) {
    val operationBusy = state.busy && !state.loading
    ExpressiveScaffold(
        stringResource(R.string.accounts),
        back = actions.back,
        refresh = actions.refresh.takeIf { state.available },
        refreshing = state.busy,
        actions = {
            MaterialPageIconButton(
                Icons.Rounded.Add,
                stringResource(R.string.add_account),
                { actions.login("") },
                enabled = state.canManage,
                busy = state.addingAccount,
            )
            MaterialOverflowMenu(
                listOf(
                    PageAction(stringResource(R.string.refresh), Icons.Rounded.Refresh, state.canManage, run = actions.refresh),
                    PageAction(
                        stringResource(R.string.logout),
                        Icons.AutoMirrored.Rounded.Logout,
                        state.canSignOut,
                        destructive = true,
                        run = actions.confirmLogout,
                    ),
                ),
            )
        },
        overlay = {
            if (state.confirm) {
                val title = stringResource(R.string.logout)
                ConfirmDialog(title, stringResource(R.string.confirm_logout), title, actions.dismiss, actions.logout)
            }
            if (state.editingControlServer) ExpressiveEditDialog(state.controlServerRequest(actions), actions.dismissControlServer)
        },
    ) {
        if (operationBusy) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
        item {
            when {
                state.loading -> TonalCard { Text(stringResource(R.string.loading)) }
                state.rows.isEmpty() -> MaterialEmptyState(Icons.Rounded.AccountCircle, R.string.empty_accounts, state.emptyHint)
                else ->
                    SegmentedList(state.rows.size) { index ->
                        val account = state.rows[index]
                        ExpressiveRow(
                            index,
                            state.rows.size,
                            onClick = if (!account.active && state.canManage) ({ actions.select(account.id) }) else null,
                            leading = { Icon(Icons.Rounded.AccountCircle, null) },
                            supporting = account.tailnet.takeIf(String::isNotBlank)?.let { { Text(it) } },
                            trailing = {
                                if (account.active) {
                                    StatusTagMaterial(stringResource(R.string.active_account), StatusTone.POSITIVE)
                                } else {
                                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null)
                                }
                            },
                        ) { Text(account.name.ifBlank { account.id }) }
                    }
            }
        }
        item { ExpressiveSettingsGroup(state.controlServer(actions)) }
    }
}
