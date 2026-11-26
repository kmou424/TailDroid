package moe.kmou424.taildroid.ui.screen.appearance

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.ui.component.material.ExpressiveScaffold
import moe.kmou424.taildroid.ui.component.material.ExpressiveSettingsGroup
import moe.kmou424.taildroid.ui.component.material.SegmentedList

@Composable
fun AppearanceMaterial(
    state: AppearanceUiState,
    actions: AppearanceActions,
) {
    ExpressiveScaffold(stringResource(R.string.appearance), back = actions.back) {
        item { ExpressiveSettingsGroup(state.styles(actions)) }
        item { Text(stringResource(R.string.accent_color), style = MaterialTheme.typography.titleMedium) }
        item {
            val choices = listOf(0 to R.string.dynamic_wallpaper) + state.swatches
            Box(Modifier.selectableGroup()) {
                SegmentedList(choices.size) { index ->
                    val (seed, label) = choices[index]
                    val selected = state.settings.keyColor == seed
                    ListItem(
                        headlineContent = { Text(stringResource(label)) },
                        modifier = Modifier.selectable(selected, role = Role.RadioButton) { actions.seed(seed) },
                        leadingContent = {
                            Box(
                                Modifier.size(24.dp).background(
                                    if (seed ==
                                        0
                                    ) {
                                        MaterialTheme.colorScheme.tertiary
                                    } else {
                                        Color(seed)
                                    },
                                    CircleShape,
                                ),
                            )
                        },
                        trailingContent = { RadioButton(selected = selected, onClick = null) },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    )
                }
            }
        }
    }
}
