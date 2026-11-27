package moe.kmou424.taildroid.ui.screen.about

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.ui.component.miuix.MiuixPageScaffold
import moe.kmou424.taildroid.ui.component.miuix.MiuixSettingsGroup
import moe.kmou424.taildroid.ui.component.miuix.supportsMiuixGlass
import moe.kmou424.taildroid.ui.theme.LocalTaildroidDarkTheme
import moe.kmou424.taildroid.ui.theme.LocalTaildroidGlass
import moe.kmou424.taildroid.ui.theme.TaildroidDesignTokens
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Back
import top.yukonga.miuix.kmp.icon.extended.ChevronForward
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

private val AboutTopBarMinHeight = 56.dp

@Composable
fun AboutMiuix(
    state: AboutUiState,
    actions: AboutActions,
) {
    if (state.notice != null) {
        MiuixPageScaffold(stringResource(state.notice.resource), back = actions.back) {
            item {
                Card(Modifier.fillMaxWidth(), insideMargin = PaddingValues(16.dp)) {
                    SelectionContainer { Text(state.content ?: stringResource(R.string.loading)) }
                }
            }
        }
    } else {
        HyperOsAboutPage(state, actions)
    }
}

@Composable
private fun HyperOsAboutPage(
    state: AboutUiState,
    actions: AboutActions,
) {
    val colors = MiuixTheme.colorScheme
    val listState = rememberLazyListState()
    val density = LocalDensity.current
    var spacerHeightPx by remember(density) { mutableIntStateOf(with(density) { 218.dp.roundToPx() }) }
    var topBarHeightPx by remember(density) { mutableIntStateOf(with(density) { AboutTopBarMinHeight.roundToPx() }) }
    val motion =
        remember(listState, density) {
            derivedStateOf {
                computeHyperOsAboutMotion(
                    aboutScrollProgress(listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset, spacerHeightPx),
                )
            }
        }
    val barHeight = with(density) { topBarHeightPx.toDp() }
    val spacerHeight = with(density) { spacerHeightPx.toDp() }
    val gutter = TaildroidDesignTokens.MiuixGutter
    val horizontalInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)
    val backdrop = if (supportsMiuixGlass()) rememberLayerBackdrop() else null
    val backdropModifier = if (backdrop != null) Modifier.layerBackdrop(backdrop) else Modifier

    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().then(backdropModifier).background(colors.surface)) {
            AboutAmbientMiuix(motion)
            HyperOsAboutHero(
                version = state.heroVersion,
                motion = motion,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .windowInsetsPadding(horizontalInsets)
                        .statusBarsPadding()
                        .padding(top = barHeight)
                        .wrapContentHeight(align = Alignment.Top, unbounded = true)
                        .onSizeChanged { spacerHeightPx = it.height },
            )
            LazyColumn(
                state = listState,
                modifier =
                    Modifier
                        .fillMaxSize()
                        .windowInsetsPadding(horizontalInsets)
                        .scrollEndHaptic()
                        .overScrollVertical(),
                contentPadding =
                    PaddingValues(
                        start = gutter,
                        end = gutter,
                        top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + barHeight,
                        bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + gutter,
                    ),
                overscrollEffect = null,
            ) {
                item(key = "logoSpacer") { Spacer(Modifier.height(spacerHeight)) }
                item(key = "aboutDetails") {
                    Box(Modifier.fillMaxWidth()) {
                        // One viewport of content after the spacer makes full collapse possible on short lists.
                        Spacer(Modifier.fillParentMaxHeight())
                        Column(verticalArrangement = Arrangement.spacedBy(gutter)) {
                            Column {
                                SmallTitle(stringResource(R.string.author_section))
                                AboutAuthor(
                                    colors.surfaceContainer,
                                    radius = 18,
                                    monogram = { Text("椛", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold) },
                                    name = { Text("椛", color = colors.onSurfaceContainer, fontWeight = FontWeight.SemiBold) },
                                    role = {
                                        Text(
                                            "Github@kmou424",
                                            color = colors.onSurfaceVariantSummary,
                                            fontSize = 13.sp,
                                        )
                                    },
                                    chevron = {
                                        Icon(
                                            MiuixIcons.ChevronForward,
                                            null,
                                            Modifier.size(16.dp),
                                            tint = colors.onSurfaceVariantSummary,
                                        )
                                    },
                                )
                            }
                            state.sections(actions).forEach { section -> MiuixSettingsGroup(section) }
                        }
                    }
                }
            }
        }
        HyperOsAboutTopBar(motion, backdrop, actions.back) { topBarHeightPx = it.height }
    }
}

@Composable
private fun HyperOsAboutHero(
    version: String,
    motion: State<AboutScrollMetrics>,
    modifier: Modifier,
) {
    val colors = MiuixTheme.colorScheme
    val pillAlpha = if (LocalTaildroidDarkTheme.current) 0.10f else 0.06f
    Column(
        modifier
            .graphicsLayer {
                translationY =
                    motion.value.heroTranslationDp.dp
                        .toPx()
            }.padding(start = 24.dp, top = 24.dp, end = 24.dp, bottom = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        AboutIcon(Modifier.aboutPart { motion.value.icon }, iconSize = 88.dp, radius = 24.dp, elevation = 14.dp)
        Text(
            stringResource(R.string.app_name),
            Modifier.padding(top = 16.dp).aboutPart { motion.value.name },
            color = colors.onSurface,
            fontSize = 28.sp,
            fontWeight = FontWeight.Bold,
        )
        Box(
            Modifier
                .padding(top = 8.dp)
                .aboutPart { motion.value.version }
                .background(colors.onSurface.copy(alpha = pillAlpha), CircleShape)
                .padding(horizontal = 14.dp, vertical = 5.dp),
        ) {
            Text(version, color = colors.onSurface, fontSize = 12.5.sp, fontFamily = FontFamily.Monospace)
        }
    }
}

private fun Modifier.aboutPart(part: () -> AboutHeroPart) =
    graphicsLayer {
        val transform = part()
        alpha = transform.alpha
        scaleX = transform.scale
        scaleY = transform.scale
    }

@Composable
private fun HyperOsAboutTopBar(
    motion: State<AboutScrollMetrics>,
    backdrop: Backdrop?,
    back: () -> Unit,
    onBarSizeChanged: (IntSize) -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    Box(Modifier.fillMaxWidth()) {
        Box(Modifier.matchParentSize().graphicsLayer { alpha = motion.value.titleAlpha }.background(colors.surface))
        Row(
            Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                .onSizeChanged(onBarSizeChanged)
                .heightIn(min = AboutTopBarMinHeight)
                .padding(horizontal = TaildroidDesignTokens.MiuixGutter),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val icon: @Composable () -> Unit = { Icon(MiuixIcons.Back, stringResource(R.string.back), tint = colors.onSurface) }
            if (backdrop != null) {
                GlassIconButton(onClick = back, backdrop = backdrop, style = LocalTaildroidGlass.current, size = 48.dp, content = icon)
            } else {
                IconButton(
                    onClick = back,
                    backgroundColor = colors.onSurface.copy(alpha = 0.08f),
                    cornerRadius = 24.dp,
                    minHeight = 48.dp,
                    minWidth = 48.dp,
                    content = icon,
                )
            }
            Text(
                stringResource(R.string.about),
                Modifier.graphicsLayer { alpha = motion.value.titleAlpha },
                color = colors.onSurface,
                fontSize = 20.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
