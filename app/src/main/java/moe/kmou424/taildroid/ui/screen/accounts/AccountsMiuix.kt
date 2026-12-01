package moe.kmou424.taildroid.ui.screen.accounts

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.ui.component.PageAction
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
import moe.kmou424.taildroid.ui.theme.StatusTone
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Icon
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
                enabled = state.canManage,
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
            if (state.confirm) {
                val title = stringResource(R.string.logout)
                ConfirmDialog(title, stringResource(R.string.confirm_logout), title, actions.dismiss, actions.logout)
            }
            if (state.editingControlServer) MiuixEditDialog(state.controlServerRequest(actions), actions.dismissControlServer)
        },
    ) {
        if (operationBusy) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
        item {
            when {
                state.loading -> MiuixSettingGroup { BasicComponent(title = stringResource(R.string.loading)) }
                state.rows.isEmpty() -> MiuixEmptyState(MiuixTaildroidIcons.AccountCircle, R.string.empty_accounts, state.emptyHint)
                else ->
                    MiuixSettingGroup {
                        state.rows.forEach { account ->
                            val name = account.name.ifBlank { account.id }
                            val tailnet = account.tailnet.takeIf(String::isNotBlank)
                            val icon: @Composable () -> Unit = { Icon(MiuixTaildroidIcons.AccountCircle, null) }
                            if (account.active) {
                                BasicComponent(
                                    title = name,
                                    summary = tailnet,
                                    startAction = icon,
                                    endActions = { StatusTagMiuix(stringResource(R.string.active_account), StatusTone.POSITIVE) },
                                )
                            } else {
                                ArrowPreference(
                                    name,
                                    summary = tailnet,
                                    startAction = icon,
                                    enabled = state.canManage,
                                    onClick = { actions.select(account.id) },
                                )
                            }
                        }
                    }
            }
        }
        item { MiuixSettingsGroup(state.controlServer(actions)) }
    }
}
