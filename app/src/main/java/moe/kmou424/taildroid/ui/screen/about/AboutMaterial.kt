package moe.kmou424.taildroid.ui.screen.about

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.ui.component.material.ExpressiveScaffold
import moe.kmou424.taildroid.ui.component.material.ExpressiveSettingsGroup
import moe.kmou424.taildroid.ui.component.material.TonalCard

@Composable
fun AboutMaterial(
    state: AboutUiState,
    actions: AboutActions,
) {
    val listState = rememberLazyListState()
    val colors = MaterialTheme.colorScheme
    ExpressiveScaffold(stringResource(state.notice?.resource ?: R.string.about), back = actions.back, listState = listState) {
        if (state.notice == null) {
            item {
                AboutHero(
                    listState,
                    listOf(lerp(colors.surfaceContainer, colors.primaryContainer, 0.75f), colors.surfaceContainer),
                    radius = 28,
                    pillColor = colors.onSurface.copy(alpha = 0.07f),
                    name = {
                        Text(
                            stringResource(R.string.app_name),
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                        )
                    },
                    version = {
                        Text(
                            state.heroVersion,
                            color = colors.onSurfaceVariant,
                            style = MaterialTheme.typography.labelMedium,
                            fontFamily = FontFamily.Monospace,
                        )
                    },
                )
            }
            item {
                Column {
                    Text(
                        stringResource(R.string.author_section),
                        Modifier.padding(start = 4.dp, bottom = 8.dp),
                        color = colors.primary,
                        style = MaterialTheme.typography.labelLarge,
                    )
                    AboutAuthor(
                        colors.surfaceContainer,
                        radius = 20,
                        monogram = {
                            Text(
                                "椛",
                                color = Color.White,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                        },
                        name = { Text("椛", style = MaterialTheme.typography.titleSmall) },
                        role = {
                            Text(
                                "Github@kmou424",
                                color = colors.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        },
                        chevron = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = colors.onSurfaceVariant) },
                    )
                }
            }
            state.sections(actions).forEach { section -> item { ExpressiveSettingsGroup(section) } }
            item { Spacer(Modifier.height(40.dp)) }
        } else {
            item { TonalCard { SelectionContainer { Text(state.content ?: stringResource(R.string.loading)) } } }
        }
    }
}
