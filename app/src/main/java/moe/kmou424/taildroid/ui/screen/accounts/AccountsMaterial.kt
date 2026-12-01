package moe.kmou424.taildroid.ui.screen.accounts

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.core.PendingLoginState
import moe.kmou424.taildroid.ui.component.PageAction
import moe.kmou424.taildroid.ui.component.dialog.CancelLoginDialog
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
import moe.kmou424.taildroid.ui.theme.LocalTaildroidDarkTheme
import moe.kmou424.taildroid.ui.theme.StatusTone
import moe.kmou424.taildroid.ui.theme.TaildroidDesignTokens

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
                enabled = state.canAddAccount,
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
            if (state.showCancelLoginConfirmation) {
                CancelLoginDialog(state.previousAccountName, actions.dismissCancelLogin, actions.cancelLogin)
            }
            if (state.confirm) {
                val title = stringResource(R.string.logout)
                ConfirmDialog(title, stringResource(R.string.confirm_logout), title, actions.dismiss, actions.logout)
            }
            if (state.editingControlServer) ExpressiveEditDialog(state.controlServerRequest(actions), actions.dismissControlServer)
        },
    ) {
        if (operationBusy) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
        item {
            val pending = state.newSignIn
            val extra = if (pending != null) 1 else 0
            val count = state.rows.size + extra
            when {
                count > 0 ->
                    SegmentedList(count) { index ->
                        if (index == 0 && pending != null) {
                            PendingAccountMaterial(index, count, stringResource(R.string.pending_sign_in), pending, state, actions)
                        } else {
                            val account = state.rows[index - extra]
                            val name = account.name.ifBlank { account.id }
                            val reauth = state.reauthFor(account)
                            if (reauth != null) {
                                PendingAccountMaterial(index, count, name, reauth, state, actions)
                            } else {
                                ExpressiveRow(
                                    index,
                                    count,
                                    onClick = if (state.canSelect(account)) ({ actions.select(account.id) }) else null,
                                    leading = { Icon(Icons.Rounded.AccountCircle, null) },
                                    supporting = account.tailnet.takeIf(String::isNotBlank)?.let { { Text(it) } },
                                    trailing = {
                                        if (account.active) {
                                            StatusTagMaterial(stringResource(R.string.active_account), StatusTone.POSITIVE)
                                        } else {
                                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null)
                                        }
                                    },
                                ) { Text(name) }
                            }
                        }
                    }
                state.loading -> TonalCard { Text(stringResource(R.string.loading)) }
                else -> MaterialEmptyState(Icons.Rounded.AccountCircle, R.string.empty_accounts, state.emptyHint)
            }
        }
        item { ExpressiveSettingsGroup(state.controlServer(actions)) }
    }
}

@Composable
private fun PendingAccountMaterial(
    index: Int,
    count: Int,
    title: String,
    pending: PendingLoginState,
    state: AccountsUiState,
    actions: AccountsActions,
) {
    val dark = LocalTaildroidDarkTheme.current
    val warning = TaildroidDesignTokens.colors(StatusTone.WARNING, dark)
    val error = TaildroidDesignTokens.colors(StatusTone.ERROR, dark)
    ExpressiveRow(
        index,
        count,
        onClick = pending.authUrl?.takeIf { state.canOpenPendingAuth }?.let { { actions.openAuth(it) } },
        leading = {
            Box(
                Modifier.size(36.dp).background(Color(warning.background), RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center,
            ) {
                if (pending is PendingLoginState.StartingAttempt) {
                    CircularProgressIndicator(Modifier.size(18.dp), color = Color(warning.foreground), strokeWidth = 2.dp)
                } else {
                    Icon(Icons.Rounded.Lock, null, tint = Color(warning.foreground))
                }
            }
        },
        supporting = { Text(stringResource(pending.summary)) },
        trailing = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                StatusTagMaterial(stringResource(pending.tag), StatusTone.WARNING)
                FilledTonalIconButton(
                    onClick = actions.requestCancelLogin,
                    modifier = Modifier.size(TaildroidDesignTokens.TouchTarget),
                    enabled = state.canCancelPendingLogin,
                    colors =
                        IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = Color(error.background),
                            contentColor = Color(error.foreground),
                        ),
                ) {
                    Icon(Icons.Rounded.Close, stringResource(R.string.cancel_sign_in), Modifier.size(20.dp))
                }
            }
        },
    ) { Text(title) }
}
