package moe.kmou424.taildroid.ui.screen.coresettings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.ui.component.SemanticBanner
import moe.kmou424.taildroid.ui.component.material.ExpressiveScaffold
import moe.kmou424.taildroid.ui.component.material.ExpressiveSettingsGroup
import moe.kmou424.taildroid.ui.component.resolvedColorMode
import moe.kmou424.taildroid.ui.theme.StatusTone
import moe.kmou424.taildroid.ui.theme.TaildroidDesignTokens

@Composable
internal fun CoreSettingsMaterial(
    state: CoreSettingsUiState,
    actions: CoreSettingsActions,
) {
    ExpressiveScaffold(
        stringResource(R.string.core_settings),
        back = actions.back,
        actions = {
            if (state.dirty) {
                FilledTonalIconButton(onClick = actions.askSave, enabled = state.canSave) {
                    Icon(Icons.Rounded.Check, stringResource(R.string.save))
                }
            }
        },
        overlay = { CoreSettingsDialogsMaterial(state, actions) },
    ) {
        state.warnings(actions).forEach { warning ->
            item {
                val palette = TaildroidDesignTokens.banner(StatusTone.WARNING, resolvedColorMode())
                SemanticBanner(
                    palette,
                    RoundedCornerShape(20.dp),
                    RoundedCornerShape(14.dp),
                    warning.onClick,
                    icon = { Icon(Icons.Rounded.Warning, null, tint = palette.foreground) },
                    title = {
                        Text(
                            stringResource(warning.title),
                            color = palette.foreground,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                    },
                    summary = {
                        Text(
                            stringResource(warning.summary),
                            color = palette.summary,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    },
                    chevron = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = palette.summary) },
                )
            }
        }
        state.sections(actions).forEach { section -> item { ExpressiveSettingsGroup(section) } }
    }
}

@Composable
private fun CoreSettingsDialogsMaterial(
    state: CoreSettingsUiState,
    actions: CoreSettingsActions,
) {
    val dialog = state.dialog ?: return
    if (dialog.listener != null) {
        val field = rememberTextFieldState(state.listenAddress)
        val error = state.listenError(field.text.toString())
        AlertDialog(
            onDismissRequest = actions.dismissDialog,
            title = { Text(stringResource(state.dialogTitle)) },
            text = {
                OutlinedTextField(
                    state = field,
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text(dialog.placeholder) },
                    supportingText = { Text(stringResource(error ?: R.string.proxy_disable_hint)) },
                    isError = error != null,
                    lineLimits = TextFieldLineLimits.SingleLine,
                )
            },
            dismissButton = { TextButton(onClick = actions.dismissDialog) { Text(stringResource(R.string.cancel)) } },
            confirmButton = {
                TextButton(
                    onClick = { actions.stageListen(field.text.toString()) },
                    enabled = error == null && state.canEditListen(dialog),
                ) {
                    Text(stringResource(R.string.save))
                }
            },
        )
    } else if (state.dirty) {
        val leaving = dialog == CoreSettingsDialog.Leave
        AlertDialog(
            onDismissRequest = actions.dismissDialog,
            title = { Text(stringResource(state.dialogTitle)) },
            text = { Text(state.pendingSummary()) },
            confirmButton = {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                    TextButton(onClick = actions.dismissDialog) {
                        Text(stringResource(if (leaving) R.string.core_keep_editing else R.string.cancel))
                    }
                    if (leaving) {
                        TextButton(onClick = actions.discardAndBack) { Text(stringResource(R.string.core_discard)) }
                    }
                    Button(onClick = actions.confirmSave, enabled = state.canSave) { Text(stringResource(state.saveLabel)) }
                }
            },
        )
    }
}
