package moe.kmou424.taildroid.ui.screen.about

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.ui.component.miuix.MiuixPageScaffold
import moe.kmou424.taildroid.ui.component.miuix.MiuixSettingsGroup
import moe.kmou424.taildroid.ui.theme.ColorMode
import moe.kmou424.taildroid.ui.theme.LocalTaildroidColorMode
import moe.kmou424.taildroid.ui.theme.LocalTaildroidDarkTheme
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun AboutMiuix(
    state: AboutUiState,
    actions: AboutActions,
) {
    val listState = rememberLazyListState()
    val colors = MiuixTheme.colorScheme
    val gradient =
        when {
            LocalTaildroidColorMode.current == ColorMode.Amoled -> listOf(Color(0xFF15203C), Color(0xFF141722), colors.surfaceContainer)
            LocalTaildroidDarkTheme.current -> listOf(Color(0xFF1A2748), Color(0xFF1B2030), colors.surfaceContainer)
            else -> listOf(Color(0xFFE4EEFF), Color(0xFFF3F6FD), colors.surfaceContainer)
        }
    MiuixPageScaffold(stringResource(state.notice?.resource ?: R.string.about), back = actions.back, listState = listState) {
        if (state.notice == null) {
            item {
                AboutHero(
                    listState,
                    gradient,
                    radius = 24,
                    pillColor = colors.onSurface.copy(alpha = 0.07f),
                    name = {
                        Text(
                            stringResource(R.string.app_name),
                            color = colors.onSurfaceContainer,
                            fontSize = 24.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    },
                    version = {
                        Text(state.heroVersion, color = colors.onSurfaceVariantSummary, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                    },
                )
            }
            item {
                SmallTitle(stringResource(R.string.author_section))
                AboutAuthor(
                    colors.surfaceContainer,
                    radius = 18,
                    monogram = { Text("K", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold) },
                    name = { Text("kmou424", color = colors.onSurfaceContainer, fontWeight = FontWeight.SemiBold) },
                    role = { Text(stringResource(R.string.author_role), color = colors.onSurfaceVariantSummary, fontSize = 13.sp) },
                )
            }
            state.sections(actions).forEach { section -> item { MiuixSettingsGroup(section) } }
            item { Spacer(Modifier.height(40.dp)) }
        } else {
            item {
                Card(Modifier.fillMaxWidth(), insideMargin = PaddingValues(16.dp)) {
                    SelectionContainer { Text(state.content ?: stringResource(R.string.loading)) }
                }
            }
        }
    }
}
