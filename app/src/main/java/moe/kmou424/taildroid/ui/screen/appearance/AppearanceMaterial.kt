package moe.kmou424.taildroid.ui.screen.appearance

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.ui.component.material.ExpressiveMenu
import moe.kmou424.taildroid.ui.component.material.ExpressiveRow
import moe.kmou424.taildroid.ui.component.material.ExpressiveScaffold
import moe.kmou424.taildroid.ui.component.material.ExpressiveSegments
import moe.kmou424.taildroid.ui.component.material.ExpressiveSwitch
import moe.kmou424.taildroid.ui.component.material.SegmentedList
import moe.kmou424.taildroid.ui.component.material.TonalCard
import moe.kmou424.taildroid.ui.theme.AppLanguage
import moe.kmou424.taildroid.ui.theme.ColorMode
import moe.kmou424.taildroid.ui.theme.UiMode

@Composable
fun AppearanceMaterial(
    state: AppearanceUiState,
    actions: AppearanceActions,
) {
    val colors = MaterialTheme.colorScheme
    ExpressiveScaffold(stringResource(R.string.appearance), back = actions.back) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.ui_style), color = colors.primary, style = MaterialTheme.typography.labelLarge)
                Row(
                    Modifier.fillMaxWidth().height(IntrinsicSize.Max).selectableGroup(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    for (mode in UiMode.entries) {
                        val selected = state.settings.uiMode == mode
                        TonalCard(
                            Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .then(if (selected) Modifier.border(2.dp, colors.primary, RoundedCornerShape(20.dp)) else Modifier)
                                .selectable(selected, role = Role.RadioButton) { actions.ui(mode) },
                        ) {
                            StyleWireframe(
                                mode,
                                state.settings.floatingBottomBar,
                                state.settings.colorMode,
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    stringResource(if (mode == UiMode.Miuix) R.string.miuix else R.string.material),
                                    Modifier.weight(1f),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Box(Modifier.size(18.dp)) {
                                    if (selected) Icon(Icons.Filled.Check, null, Modifier.size(18.dp), tint = colors.primary)
                                }
                            }
                        }
                    }
                }
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.navigation_layout), color = colors.primary, style = MaterialTheme.typography.labelLarge)
                SegmentedList(2) { index ->
                    if (index == 0) {
                        ExpressiveRow(
                            0,
                            2,
                            supporting = { Text(stringResource(R.string.floating_bottom_bar_hint)) },
                            trailing = { ExpressiveSwitch(state.settings.floatingBottomBar, actions.floating) },
                        ) {
                            Text(stringResource(R.string.floating_bottom_bar))
                        }
                    } else {
                        ExpressiveRow(
                            1,
                            2,
                            leading = { Icon(Icons.Rounded.Translate, null) },
                            trailing = {
                                ExpressiveMenu(AppLanguage.entries.map { stringResource(it.label) }, state.settings.language.ordinal) {
                                    actions.language(AppLanguage.entries[it])
                                }
                            },
                        ) { Text(stringResource(R.string.app_language)) }
                    }
                }
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.color_mode), color = colors.primary, style = MaterialTheme.typography.labelLarge)
                ExpressiveSegments(state.colorModes.map { stringResource(it) }, state.settings.colorMode.ordinal) {
                    actions.color(ColorMode.entries[it])
                }
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.accent_color), color = colors.primary, style = MaterialTheme.typography.labelLarge)
                TonalCard {
                    AccentSwatches(
                        state,
                        actions,
                        colors.primary,
                    ) { Icon(Icons.Filled.Check, null, Modifier.size(16.dp), tint = Color.White) }
                }
            }
        }
    }
}
