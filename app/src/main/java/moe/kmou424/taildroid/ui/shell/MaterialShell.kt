package moe.kmou424.taildroid.ui.shell

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import moe.kmou424.taildroid.ui.HomeRequest
import moe.kmou424.taildroid.ui.component.LocalBottomOverlay
import moe.kmou424.taildroid.ui.component.LocalExternalBottomBar
import moe.kmou424.taildroid.ui.component.bottombar.BottomBarMaterial
import moe.kmou424.taildroid.ui.component.bottombar.NavigationRailMaterial
import moe.kmou424.taildroid.ui.component.bottombar.Tab
import moe.kmou424.taildroid.ui.theme.AppThemeSettings
import moe.kmou424.taildroid.ui.theme.MaterialTaildroidTheme

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun MaterialShell(
    appearance: AppThemeSettings,
    navigation: ShellState,
    resetRequest: HomeRequest?,
    onHomeReset: (HomeRequest) -> Unit,
    tabs: @Composable (Tab, Boolean, (Int) -> Unit, (Route) -> Unit) -> Unit,
    destination: @Composable (Route, Boolean, () -> Unit, (Route) -> Unit) -> Unit,
) {
    MaterialTaildroidTheme(appearance) {
        val route = navigation.stack.last()
        val routeStates = rememberSaveableStateHolder()
        BackHandler(enabled = navigation.stack.size > 1, onBack = navigation::pop)
        val motion = MaterialTheme.motionScheme
        val pager = rememberPagerState(initialPage = navigation.tab) { Tab.entries.size }
        LaunchedEffect(pager, navigation) { snapshotFlow { pager.currentPage }.collect { navigation.tab = it } }
        val scope = rememberCoroutineScope()
        val select: (Int) -> Unit = { scope.launch { pager.animateScrollToPage(it) } }
        LaunchedEffect(resetRequest) {
            if (resetRequest != null) {
                navigation.stack.drop(1).forEach { routeStates.removeState(it.stateKey) }
                navigation.restore(listOf(Route.Home))
                navigation.tab = resetRequest.tab.ordinal
                pager.requestScrollToPage(resetRequest.tab.ordinal)
                onHomeReset(resetRequest)
            }
        }
        BackHandler(enabled = navigation.stack.size == 1 && pager.currentPage != Tab.Overview.ordinal) {
            select(Tab.Overview.ordinal)
        }
        AnimatedContent(
            targetState = route,
            modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface),
            transitionSpec = { fadeIn(motion.defaultEffectsSpec()) togetherWith fadeOut(motion.fastEffectsSpec()) },
            label = "Destination",
        ) { current ->
            val stateKey = current.stateKey
            DisposableEffect(stateKey) {
                onDispose { if (current !in navigation.stack) routeStates.removeState(stateKey) }
            }
            routeStates.SaveableStateProvider(stateKey) {
                if (current == Route.Home) {
                    BoxWithConstraints(Modifier.fillMaxSize()) {
                        val wide = maxWidth >= 600.dp
                        val medium = maxWidth >= 480.dp
                        val content: @Composable (Modifier) -> Unit = { modifier ->
                            HorizontalPager(pager, modifier) { index ->
                                tabs(
                                    Tab.entries[index],
                                    pager.settledPage == index && pager.targetPage == index && route == Route.Home,
                                    select,
                                    navigation::push,
                                )
                            }
                        }
                        when {
                            wide ->
                                Row(Modifier.fillMaxSize()) {
                                    NavigationRailMaterial(pager.currentPage, select)
                                    content(Modifier.weight(1f))
                                }
                            appearance.floatingBottomBar -> {
                                CompositionLocalProvider(LocalBottomOverlay provides 88.dp) { content(Modifier.fillMaxSize()) }
                                BottomBarMaterial(
                                    pager.currentPage,
                                    select,
                                    floating = true,
                                    modifier =
                                        Modifier
                                            .align(Alignment.BottomCenter)
                                            .navigationBarsPadding()
                                            .padding(bottom = 16.dp)
                                            .padding(horizontal = 20.dp)
                                            .widthIn(max = 332.dp)
                                            .fillMaxWidth(),
                                )
                            }
                            else ->
                                Column(Modifier.fillMaxSize()) {
                                    CompositionLocalProvider(LocalExternalBottomBar provides true) { content(Modifier.weight(1f)) }
                                    BottomBarMaterial(pager.currentPage, select, floating = false, horizontal = medium)
                                }
                        }
                    }
                } else {
                    destination(
                        current,
                        current == route,
                        { if (navigation.stack.lastOrNull() == current) navigation.pop() },
                        navigation::push,
                    )
                }
            }
        }
    }
}

private val Route.stateKey get() = "${kind.name}:$value"
