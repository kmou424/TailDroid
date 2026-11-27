package moe.kmou424.taildroid.ui.component.material

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.ui.component.LocalBottomOverlay
import moe.kmou424.taildroid.ui.component.LocalExternalBottomBar
import moe.kmou424.taildroid.ui.theme.TaildroidDesignTokens

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExpressiveScaffold(
    title: String,
    back: (() -> Unit)? = null,
    refreshing: Boolean = false,
    refresh: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    overlay: @Composable () -> Unit = {},
    itemSpacing: Dp = TaildroidDesignTokens.MaterialSectionGap,
    listState: LazyListState = rememberLazyListState(),
    content: LazyListScope.() -> Unit,
) {
    val behavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val externalBar = LocalExternalBottomBar.current
    val bottomOverlay = LocalBottomOverlay.current
    val horizontal = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)
    Scaffold(
        modifier = Modifier.nestedScroll(behavior.nestedScrollConnection),
        contentWindowInsets =
            if (externalBar) {
                horizontal
            } else {
                WindowInsets.safeDrawing.only(
                    WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom,
                )
            },
        topBar = {
            if (back == null) {
                LargeFlexibleTopAppBar(title = { Text(title) }, actions = actions, scrollBehavior = behavior)
            } else {
                TopAppBar(
                    title = { Text(title) },
                    navigationIcon = {
                        IconButton(onClick = back) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back))
                        }
                    },
                    actions = actions,
                    scrollBehavior = behavior,
                )
            }
        },
    ) { inner ->
        val gutter = TaildroidDesignTokens.MaterialGutter
        val direction = LocalLayoutDirection.current
        val padding =
            PaddingValues(
                start = gutter + inner.calculateLeftPadding(direction),
                end = gutter + inner.calculateRightPadding(direction),
                top = inner.calculateTopPadding() + TaildroidDesignTokens.Gap,
                bottom = inner.calculateBottomPadding() + gutter + bottomOverlay,
            )
        val list: @Composable () -> Unit = {
            LazyColumn(
                Modifier.fillMaxSize(),
                state = listState,
                contentPadding = padding,
                verticalArrangement = Arrangement.spacedBy(itemSpacing),
                content = content,
            )
        }
        if (refresh == null) {
            list()
        } else {
            val state = rememberPullToRefreshState()
            PullToRefreshBox(
                isRefreshing = refreshing,
                onRefresh = refresh,
                modifier = Modifier.fillMaxSize(),
                state = state,
                indicator = {
                    PullToRefreshDefaults.Indicator(
                        state = state,
                        isRefreshing = refreshing,
                        modifier = Modifier.align(Alignment.TopCenter).padding(top = inner.calculateTopPadding()),
                    )
                },
            ) {
                list()
            }
        }
        overlay()
    }
}
