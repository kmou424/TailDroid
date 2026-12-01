package moe.kmou424.taildroid.ui.component.miuix

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.ui.component.LocalBottomOverlay
import moe.kmou424.taildroid.ui.component.LocalExternalBottomBar
import moe.kmou424.taildroid.ui.theme.LocalTaildroidGlass
import moe.kmou424.taildroid.ui.theme.TaildroidDesignTokens
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.PullToRefresh
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.basic.rememberPullToRefreshState
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Back
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.MiuixPopupUtils
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

val LocalPageBackdrop = staticCompositionLocalOf<Backdrop?> { null }
internal val LocalExternalPopupHost = staticCompositionLocalOf { false }

@Composable
fun MiuixPageScaffold(
    title: String,
    back: (() -> Unit)? = null,
    refreshing: Boolean = false,
    refresh: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    overlay: @Composable () -> Unit = {},
    itemSpacing: Dp = TaildroidDesignTokens.MiuixGutter,
    listState: LazyListState = rememberLazyListState(),
    content: LazyListScope.() -> Unit,
) {
    val scroll = MiuixScrollBehavior()
    val backdrop = if (supportsMiuixGlass()) rememberLayerBackdrop() else null
    val extraBottom = LocalBottomOverlay.current
    val navBottom = if (LocalExternalBottomBar.current) 0.dp else WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val direction = androidx.compose.ui.platform.LocalLayoutDirection.current
    val externalPopupHost = LocalExternalPopupHost.current
    CompositionLocalProvider(LocalPageBackdrop provides backdrop) {
        Scaffold(
            contentWindowInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Horizontal),
            popupHost = {
                if (!externalPopupHost) MiuixPopupUtils.MiuixPopupHost()
            },
            topBar = {
                if (supportsMiuixGlass()) {
                    GlassTopAppBar(
                        title = title,
                        expandable = back == null,
                        progressiveBlur = true,
                        isContentScrolled = listState.canScrollBackward,
                        scrollBehavior = scroll,
                        backdrop = backdrop,
                        style = LocalTaildroidGlass.current,
                        navigationIcon = {
                            if (back != null) {
                                GlassIconButton(onClick = back) {
                                    Icon(MiuixIcons.Back, stringResource(R.string.back))
                                }
                            }
                        },
                        actions = actions,
                    )
                } else {
                    TopAppBar(
                        title = title,
                        expandable = back == null,
                        scrollBehavior = scroll,
                        navigationIconPadding = 12.dp,
                        actionIconPadding = 12.dp,
                        navigationIcon = {
                            if (back != null) {
                                IconButton(onClick = back) {
                                    Icon(MiuixIcons.Back, stringResource(R.string.back))
                                }
                            }
                        },
                        actions = actions,
                    )
                }
            },
        ) { inner ->
            val gutter = TaildroidDesignTokens.MiuixGutter
            val padding =
                PaddingValues(
                    start =
                        gutter +
                            if (direction ==
                                LayoutDirection.Ltr
                            ) {
                                inner.calculateLeftPadding(direction)
                            } else {
                                inner.calculateRightPadding(direction)
                            },
                    end =
                        gutter +
                            if (direction ==
                                LayoutDirection.Ltr
                            ) {
                                inner.calculateRightPadding(direction)
                            } else {
                                inner.calculateLeftPadding(direction)
                            },
                    top = inner.calculateTopPadding() + gutter,
                    bottom = inner.calculateBottomPadding() + extraBottom + navBottom + gutter,
                )
            val body: @Composable () -> Unit = {
                val modifier = Modifier.fillMaxSize().scrollEndHaptic().overScrollVertical()
                LazyColumn(
                    state = listState,
                    modifier = if (refresh == null) modifier.nestedScroll(scroll.nestedScrollConnection) else modifier,
                    contentPadding = padding,
                    verticalArrangement = Arrangement.spacedBy(itemSpacing),
                    overscrollEffect = null,
                    content = content,
                )
            }
            val fullScreen = Modifier.fillMaxSize()
            val layer = if (supportsMiuixGlass() && backdrop != null) fullScreen.layerBackdrop(backdrop) else fullScreen
            Box(layer.background(MiuixTheme.colorScheme.surface)) {
                if (refresh == null) {
                    body()
                } else {
                    PullToRefresh(
                        isRefreshing = refreshing,
                        onRefresh = refresh,
                        pullToRefreshState = rememberPullToRefreshState(),
                        contentPadding = padding,
                        refreshTexts = stringArrayResource(R.array.refresh_texts).toList(),
                        topAppBarScrollBehavior = scroll,
                    ) { body() }
                }
            }
            overlay()
        }
    }
}
