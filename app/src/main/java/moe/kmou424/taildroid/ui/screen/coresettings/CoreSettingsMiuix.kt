package moe.kmou424.taildroid.ui.screen.coresettings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.ui.component.SemanticBanner
import moe.kmou424.taildroid.ui.component.miuix.MiuixDialog
import moe.kmou424.taildroid.ui.component.miuix.MiuixDialogAction
import moe.kmou424.taildroid.ui.component.miuix.MiuixPageIconButton
import moe.kmou424.taildroid.ui.component.miuix.MiuixPageScaffold
import moe.kmou424.taildroid.ui.component.miuix.MiuixSettingsGroup
import moe.kmou424.taildroid.ui.component.miuix.MiuixTaildroidIcons
import moe.kmou424.taildroid.ui.component.resolvedColorMode
import moe.kmou424.taildroid.ui.theme.StatusTone
import moe.kmou424.taildroid.ui.theme.TaildroidDesignTokens
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.ChevronForward
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun CoreSettingsMiuix(
    state: CoreSettingsUiState,
    actions: CoreSettingsActions,
) {
    MiuixPageScaffold(
        stringResource(R.string.core_settings),
        back = actions.back,
        actions = {
            if (state.dirty) {
                MiuixPageIconButton(MiuixTaildroidIcons.CheckCircle, stringResource(R.string.save), actions.askSave, state.canSave)
            }
        },
        overlay = { CoreSettingsDialogsMiuix(state, actions) },
    ) {
        state.warnings(actions).forEach { warning ->
            item {
                val palette = TaildroidDesignTokens.banner(StatusTone.WARNING, resolvedColorMode())
                SemanticBanner(
                    palette,
                    RoundedCornerShape(16.dp),
                    CircleShape,
                    warning.onClick,
                    icon = { Icon(MiuixTaildroidIcons.Info, null, tint = palette.foreground) },
                    title = {
                        Text(stringResource(warning.title), color = palette.foreground, fontWeight = FontWeight.SemiBold)
                    },
                    summary = {
                        Text(
                            stringResource(warning.summary),
                            color = palette.summary,
                            style = MiuixTheme.textStyles.footnote1,
                        )
                    },
                    chevron = { Icon(MiuixIcons.ChevronForward, null, tint = palette.summary) },
                )
            }
        }
        state.sections(actions).forEach { section -> item { MiuixSettingsGroup(section) } }
    }
}

@Composable
private fun CoreSettingsDialogsMiuix(
    state: CoreSettingsUiState,
    actions: CoreSettingsActions,
) {
    val dialog = state.dialog ?: return
    if (dialog.listener != null) {
        val field = rememberTextFieldState(state.listenAddress)
        val error = state.listenError(field.text.toString())
        MiuixDialog(
            title = stringResource(state.dialogTitle),
            dismiss = actions.dismissDialog,
            summary = stringResource(R.string.proxy_disable_hint),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TextField(
                    state = field,
                    modifier = Modifier.fillMaxWidth(),
                    label = dialog.placeholder,
                    useLabelAsPlaceholder = true,
                    lineLimits = TextFieldLineLimits.SingleLine,
                )
                if (error != null) {
                    Text(stringResource(error), color = MiuixTheme.colorScheme.error, style = MiuixTheme.textStyles.footnote1)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MiuixDialogAction(stringResource(R.string.cancel), actions.dismissDialog, Modifier.weight(1f))
                    TextButton(
                        stringResource(R.string.save),
                        { actions.stageListen(field.text.toString()) },
                        Modifier.weight(1f),
                        enabled = error == null && state.canEditListen(dialog),
                    )
                }
            }
        }
    } else if (state.dirty) {
        val leaving = dialog == CoreSettingsDialog.Leave
        MiuixDialog(stringResource(state.dialogTitle), dismiss = actions.dismissDialog, summary = state.pendingSummary()) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(
                    stringResource(state.saveLabel),
                    actions.confirmSave,
                    Modifier.fillMaxWidth(),
                    enabled = state.canSave,
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                )
                if (leaving) {
                    MiuixDialogAction(stringResource(R.string.core_discard), actions.discardAndBack, Modifier.fillMaxWidth())
                }
                MiuixDialogAction(
                    stringResource(if (leaving) R.string.core_keep_editing else R.string.cancel),
                    actions.dismissDialog,
                    Modifier.fillMaxWidth(),
                )
            }
        }
    }
}
