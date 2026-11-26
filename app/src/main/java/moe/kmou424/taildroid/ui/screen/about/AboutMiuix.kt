package moe.kmou424.taildroid.ui.screen.about

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.ui.component.miuix.MiuixPageScaffold
import moe.kmou424.taildroid.ui.component.miuix.MiuixSettingsGroup
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Text

@Composable
fun AboutMiuix(
    state: AboutUiState,
    actions: AboutActions,
) {
    MiuixPageScaffold(stringResource(state.notice?.resource ?: R.string.about), back = actions.back) {
        if (state.notice == null) {
            state.sections(actions).forEach { section -> item { MiuixSettingsGroup(section) } }
        } else {
            item { Card(Modifier.fillMaxWidth()) { SelectionContainer { Text(state.content ?: stringResource(R.string.loading)) } } }
        }
    }
}
