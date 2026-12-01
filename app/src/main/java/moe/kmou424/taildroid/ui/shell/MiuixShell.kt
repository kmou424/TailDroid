package moe.kmou424.taildroid.ui.shell

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import moe.kmou424.taildroid.ui.HomeRequest
import moe.kmou424.taildroid.ui.component.LocalBottomOverlay
import moe.kmou424.taildroid.ui.component.LocalExternalBottomBar
import moe.kmou424.taildroid.ui.component.bottombar.BottomBarMiuix
import moe.kmou424.taildroid.ui.component.bottombar.NavigationRailMiuix
import moe.kmou424.taildroid.ui.component.bottombar.Tab
import moe.kmou424.taildroid.ui.component.miuix.supportsMiuixGlass
import moe.kmou424.taildroid.ui.theme.AppThemeSettings
import moe.kmou424.taildroid.ui.theme.MiuixTaildroidTheme
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.nav.core.NavDisplay
import top.yukonga.miuix.kmp.nav.core.NavDisplayEffects
import top.yukonga.miuix.kmp.nav.core.NavKey
import top.yukonga.miuix.kmp.nav.core.rememberNavController
import top.yukonga.miuix.kmp.nav.transition.NavTransitions
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Serializable
private data class MiuixRoute(
    val kind: String,
    val value: String,
) : NavKey {
    constructor(route: Route) : this(route.kind.name, route.value)

    fun route() = Route(Route.Kind.valueOf(kind), value)
}

@Composable
internal fun MiuixShell(
    appearance: AppThemeSettings,
    navigation: ShellState,
    resetRequest: HomeRequest?,
    onHomeReset: (HomeRequest) -> Unit,
    tabs: @Composable (Tab, Boolean, (Int) -> Unit, (Route) -> Unit) -> Unit,
    destination: @Composable (Route, Boolean, () -> Unit, (Route) -> Unit) -> Unit,
) {
    MiuixTaildroidTheme(appearance) {
        val initialStack = remember { navigation.stack.map(::MiuixRoute).toTypedArray() }
        val controller = rememberNavController(*initialStack)
        LaunchedEffect(controller, navigation) {
            snapshotFlow { controller.backStack.map { (it as MiuixRoute).route() } }.collect(navigation::restore)
        }
        val pager = rememberPagerState(initialPage = navigation.tab) { Tab.entries.size }
        LaunchedEffect(pager, navigation) { snapshotFlow { pager.currentPage }.collect { navigation.tab = it } }
        val scope = rememberCoroutineScope()
        val select: (Int) -> Unit = { scope.launch { pager.animateScrollToPage(it) } }
        LaunchedEffect(resetRequest) {
            if (resetRequest != null) {
                controller.popUntil { (it as MiuixRoute).route() == Route.Home }
                navigation.restore(listOf(Route.Home))
                navigation.tab = resetRequest.tab.ordinal
                pager.requestScrollToPage(resetRequest.tab.ordinal)
                onHomeReset(resetRequest)
            }
        }
        BackHandler(enabled = controller.backStack.size == 1 && pager.currentPage != Tab.Overview.ordinal) {
            select(Tab.Overview.ordinal)
        }
        val push: (Route) -> Unit = {
            val key = MiuixRoute(it)
            if (controller.backStack.lastOrNull() != key) controller.push(key)
        }
        val surface = MiuixTheme.colorScheme.surface
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = surface,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
        ) {
            Box(Modifier.fillMaxSize().background(surface)) {
                NavDisplay(
                    navController = controller,
                    transition = NavTransitions.MiuixDefault,
                    effects = NavDisplayEffects(enableCornerClip = true, dimAmount = 0.3f, backdropColor = surface),
                ) {
                    entry<MiuixRoute> { key ->
                        if (key.route() == Route.Home) {
                            BoxWithConstraints(Modifier.fillMaxSize()) {
                                val content: @Composable (Modifier) -> Unit = { modifier ->
                                    HorizontalPager(pager, modifier) { index ->
                                        tabs(
                                            Tab.entries[index],
                                            pager.settledPage == index &&
                                                pager.targetPage == index &&
                                                controller.backStack.lastOrNull() == key,
                                            select,
                                            push,
                                        )
                                    }
                                }
                                when {
                                    maxWidth >= 600.dp ->
                                        Row(Modifier.fillMaxSize()) {
                                            NavigationRailMiuix(pager.currentPage, select)
                                            content(Modifier.weight(1f))
                                        }
                                    appearance.floatingBottomBar -> {
                                        val glass = supportsMiuixGlass()
                                        val backdrop = if (glass) rememberLayerBackdrop() else null
                                        val layer =
                                            Modifier.fillMaxSize().let {
                                                if (backdrop == null) it else it.layerBackdrop(backdrop)
                                            }
                                        CompositionLocalProvider(LocalBottomOverlay provides 85.dp) {
                                            content(layer.background(surface))
                                        }
                                        BottomBarMiuix(
                                            pager.currentPage,
                                            select,
                                            floating = true,
                                            backdrop = backdrop,
                                            modifier =
                                                Modifier
                                                    .align(Alignment.BottomCenter)
                                                    .navigationBarsPadding()
                                                    .padding(start = 24.dp, end = 24.dp, bottom = 10.dp)
                                                    .widthIn(max = 320.dp)
                                                    .fillMaxWidth(),
                                        )
                                    }
                                    else ->
                                        Column(Modifier.fillMaxSize()) {
                                            CompositionLocalProvider(LocalExternalBottomBar provides true) {
                                                content(Modifier.weight(1f))
                                            }
                                            BottomBarMiuix(pager.currentPage, select, floating = false)
                                        }
                                }
                            }
                        } else {
                            destination(
                                key.route(),
                                controller.backStack.lastOrNull() == key,
                                { if (controller.backStack.lastOrNull() == key) controller.pop() },
                                push,
                            )
                        }
                    }
                }
            }
        }
    }
}
