package moe.kmou424.taildroid.ui.screen.about

import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.ui.component.material.ExpressiveScaffold
import moe.kmou424.taildroid.ui.component.material.ExpressiveSettingsGroup
import moe.kmou424.taildroid.ui.component.material.TonalCard

@Composable
fun AboutMaterial(
    state: AboutUiState,
    actions: AboutActions,
) {
    ExpressiveScaffold(stringResource(state.notice?.resource ?: R.string.about), back = actions.back) {
        if (state.notice == null) {
            state.sections(actions).forEach { section -> item { ExpressiveSettingsGroup(section) } }
        } else {
            item { TonalCard { SelectionContainer { Text(state.content ?: stringResource(R.string.loading)) } } }
        }
    }
}
