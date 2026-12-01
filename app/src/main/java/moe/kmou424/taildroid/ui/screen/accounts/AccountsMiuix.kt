package moe.kmou424.taildroid.ui.screen.accounts

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.core.PendingLoginState
import moe.kmou424.taildroid.ui.component.PageAction
import moe.kmou424.taildroid.ui.component.dialog.CancelLoginDialog
import moe.kmou424.taildroid.ui.component.dialog.ConfirmDialog
import moe.kmou424.taildroid.ui.component.miuix.MiuixEditDialog
import moe.kmou424.taildroid.ui.component.miuix.MiuixEmptyState
import moe.kmou424.taildroid.ui.component.miuix.MiuixOverflowMenu
import moe.kmou424.taildroid.ui.component.miuix.MiuixPageIconButton
import moe.kmou424.taildroid.ui.component.miuix.MiuixPageScaffold
import moe.kmou424.taildroid.ui.component.miuix.MiuixSettingGroup
import moe.kmou424.taildroid.ui.component.miuix.MiuixSettingsGroup
import moe.kmou424.taildroid.ui.component.miuix.MiuixTaildroidIcons
import moe.kmou424.taildroid.ui.component.statustag.StatusTagMiuix
import moe.kmou424.taildroid.ui.theme.LocalTaildroidDarkTheme
import moe.kmou424.taildroid.ui.theme.StatusTone
import moe.kmou424.taildroid.ui.theme.TaildroidDesignTokens
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.preference.ArrowPreference

@Composable
fun AccountsMiuix(
    state: AccountsUiState,
    actions: AccountsActions,
) {
    val operationBusy = state.busy && !state.loading
    MiuixPageScaffold(
        stringResource(R.string.accounts),
        back = actions.back,
        refresh = actions.refresh.takeIf { state.available },
        refreshing = state.busy,
        actions = {
            MiuixPageIconButton(
                MiuixTaildroidIcons.Add,
                stringResource(R.string.add_account),
                { actions.login("") },
                enabled = state.canAddAccount,
                busy = state.addingAccount,
            )
            MiuixOverflowMenu(
                listOf(
                    PageAction(stringResource(R.string.refresh), MiuixTaildroidIcons.Refresh, state.canManage, run = actions.refresh),
                    PageAction(
                        stringResource(R.string.logout),
                        MiuixTaildroidIcons.SignOut,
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
            if (state.editingControlServer) MiuixEditDialog(state.controlServerRequest(actions), actions.dismissControlServer)
        },
    ) {
        if (operationBusy) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
        item {
            val pending = state.newSignIn
            when {
                pending != null || state.rows.isNotEmpty() ->
                    MiuixSettingGroup {
                        if (pending != null) PendingAccountMiuix(stringResource(R.string.pending_sign_in), pending, state, actions)
                        state.rows.forEach { account ->
                            val name = account.name.ifBlank { account.id }
                            val tailnet = account.tailnet.takeIf(String::isNotBlank)
                            val icon: @Composable () -> Unit = { Icon(MiuixTaildroidIcons.AccountCircle, null) }
                            val reauth = state.reauthFor(account)
                            when {
                                reauth != null -> PendingAccountMiuix(name, reauth, state, actions)
                                account.active ->
                                    BasicComponent(
                                        title = name,
                                        summary = tailnet,
                                        startAction = icon,
                                        endActions = { StatusTagMiuix(stringResource(R.string.active_account), StatusTone.POSITIVE) },
                                    )
                                else ->
                                    ArrowPreference(
                                        name,
                                        summary = tailnet,
                                        startAction = icon,
                                        enabled = state.canSelect(account),
                                        onClick = { actions.select(account.id) },
                                    )
                            }
                        }
                    }
                state.loading -> MiuixSettingGroup { BasicComponent(title = stringResource(R.string.loading)) }
                else -> MiuixEmptyState(MiuixTaildroidIcons.AccountCircle, R.string.empty_accounts, state.emptyHint)
            }
        }
        item { MiuixSettingsGroup(state.controlServer(actions)) }
    }
}

@Composable
private fun PendingAccountMiuix(
    title: String,
    pending: PendingLoginState,
    state: AccountsUiState,
    actions: AccountsActions,
) {
    val dark = LocalTaildroidDarkTheme.current
    val warning = TaildroidDesignTokens.colors(StatusTone.WARNING, dark)
    val error = TaildroidDesignTokens.colors(StatusTone.ERROR, dark)
    val authUrl = pending.authUrl?.takeIf { state.canOpenPendingAuth }
    BasicComponent(
        title = title,
        summary = stringResource(pending.summary),
        modifier = authUrl?.let { Modifier.clickable(role = Role.Button) { actions.openAuth(it) } } ?: Modifier,
        startAction = {
            Box(Modifier.size(36.dp).background(Color(warning.background), CircleShape), contentAlignment = Alignment.Center) {
                if (pending is PendingLoginState.StartingAttempt) {
                    InfiniteProgressIndicator(color = Color(warning.foreground), size = 18.dp)
                } else {
                    Icon(MiuixTaildroidIcons.Lock, null, tint = Color(warning.foreground))
                }
            }
        },
        endActions = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                StatusTagMiuix(stringResource(pending.tag), StatusTone.WARNING)
                IconButton(
                    onClick = actions.requestCancelLogin,
                    enabled = state.canCancelPendingLogin,
                    backgroundColor = Color(error.background),
                    minWidth = TaildroidDesignTokens.TouchTarget,
                    minHeight = TaildroidDesignTokens.TouchTarget,
                ) {
                    Icon(
                        MiuixTaildroidIcons.Close,
                        stringResource(R.string.cancel_sign_in),
                        Modifier.size(20.dp),
                        tint = Color(error.foreground),
                    )
                }
            }
        },
    )
}
