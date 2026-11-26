package moe.kmou424.taildroid.ui.component.bottombar

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.ui.theme.LocalUiMode
import moe.kmou424.taildroid.ui.theme.UiMode
import top.yukonga.miuix.kmp.blur.Backdrop

enum class Tab(
    val title: Int,
) {
    Overview(R.string.overview),
    Peers(R.string.peers),
    Taildrop(R.string.taildrop),
    Settings(R.string.settings),
}

@Composable
fun BottomBar(
    selected: Int,
    select: (Int) -> Unit,
    modifier: Modifier = Modifier,
    backdrop: Backdrop? = null,
) {
    when (LocalUiMode.current) {
        UiMode.Miuix -> BottomBarMiuix(selected, select, backdrop, modifier)
        UiMode.Material -> BottomBarMaterial(selected, select, modifier)
    }
}

@Composable
fun TaildroidNavigationRail(
    selected: Int,
    select: (Int) -> Unit,
) {
    when (LocalUiMode.current) {
        UiMode.Miuix -> NavigationRailMiuix(selected, select)
        UiMode.Material -> NavigationRailMaterial(selected, select)
    }
}
