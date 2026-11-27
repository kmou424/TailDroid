package moe.kmou424.taildroid.ui.component.bottombar

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import moe.kmou424.taildroid.ui.component.miuix.supportsMiuixGlass
import moe.kmou424.taildroid.ui.theme.LocalTaildroidGlass
import top.yukonga.miuix.kmp.basic.FloatingNavigationBar
import top.yukonga.miuix.kmp.basic.FloatingNavigationBarDefaults
import top.yukonga.miuix.kmp.basic.FloatingNavigationBarItem
import top.yukonga.miuix.kmp.basic.NavigationBar
import top.yukonga.miuix.kmp.basic.NavigationBarItem
import top.yukonga.miuix.kmp.basic.NavigationRail
import top.yukonga.miuix.kmp.basic.NavigationRailItem
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassNavigationBar
import top.yukonga.miuix.kmp.glass.GlassNavigationItem
import top.yukonga.miuix.kmp.glass.GlassNavigationRail
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Home
import top.yukonga.miuix.kmp.icon.extended.MindMap
import top.yukonga.miuix.kmp.icon.extended.Send
import top.yukonga.miuix.kmp.icon.extended.Settings
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
private fun Tab.miuixIcon() =
    when (this) {
        Tab.Overview -> MiuixIcons.Home
        Tab.Peers -> MiuixIcons.MindMap
        Tab.Taildrop -> MiuixIcons.Send
        Tab.Settings -> MiuixIcons.Settings
    }

@Composable
private fun glassItems() = Tab.entries.map { GlassNavigationItem(it.miuixIcon(), stringResource(it.title)) }

@Composable
fun BottomBarMiuix(
    selected: Int,
    select: (Int) -> Unit,
    floating: Boolean,
    backdrop: Backdrop? = null,
    modifier: Modifier = Modifier,
) {
    if (floating && supportsMiuixGlass()) {
        GlassNavigationBar(
            items = glassItems(),
            selectedIndex = selected,
            onSelect = select,
            backdrop = backdrop,
            modifier = modifier,
            style = LocalTaildroidGlass.current,
            defaultWindowInsetsPadding = false,
            indicatorColor = MiuixTheme.colorScheme.primary.copy(alpha = 0.16f),
            indicatorPressedColor = MiuixTheme.colorScheme.primary.copy(alpha = 0.24f),
            selectedColor = MiuixTheme.colorScheme.primary,
        )
    } else if (floating) {
        FloatingNavigationBar(
            modifier = modifier,
            horizontalOutSidePadding = 0.dp,
            shadowElevation = FloatingNavigationBarDefaults.ShadowElevation,
            defaultWindowInsetsPadding = false,
        ) {
            Tab.entries.forEach { tab ->
                FloatingNavigationBarItem(selected == tab.ordinal, { select(tab.ordinal) }, tab.miuixIcon(), stringResource(tab.title))
            }
        }
    } else {
        NavigationBar(modifier = modifier, color = MiuixTheme.colorScheme.surface, showDivider = true) {
            Tab.entries.forEach { tab ->
                NavigationBarItem(selected == tab.ordinal, { select(tab.ordinal) }, tab.miuixIcon(), stringResource(tab.title))
            }
        }
    }
}

@Composable
fun NavigationRailMiuix(
    selected: Int,
    select: (Int) -> Unit,
) {
    Box(Modifier.fillMaxHeight().background(MiuixTheme.colorScheme.surface)) {
        if (supportsMiuixGlass()) {
            GlassNavigationRail(
                items = glassItems(),
                selectedIndex = selected,
                onSelect = select,
                backdrop = null,
                showToggle = false,
                style = LocalTaildroidGlass.current,
            )
        } else {
            NavigationRail {
                Tab.entries.forEach { tab ->
                    NavigationRailItem(selected == tab.ordinal, { select(tab.ordinal) }, tab.miuixIcon(), stringResource(tab.title))
                }
            }
        }
    }
}
