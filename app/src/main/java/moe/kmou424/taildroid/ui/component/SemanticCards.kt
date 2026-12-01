package moe.kmou424.taildroid.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import moe.kmou424.taildroid.ui.theme.BannerPalette
import moe.kmou424.taildroid.ui.theme.ColorMode
import moe.kmou424.taildroid.ui.theme.HeroPalette
import moe.kmou424.taildroid.ui.theme.LocalTaildroidColorMode
import moe.kmou424.taildroid.ui.theme.LocalTaildroidDarkTheme

@Composable
internal fun resolvedColorMode(): ColorMode =
    if (LocalTaildroidColorMode.current == ColorMode.Amoled) {
        ColorMode.Amoled
    } else if (LocalTaildroidDarkTheme.current) {
        ColorMode.Dark
    } else {
        ColorMode.Light
    }

@Composable
internal fun SemanticBanner(
    colors: BannerPalette,
    shape: Shape,
    badgeShape: Shape,
    onClick: (() -> Unit)?,
    icon: @Composable () -> Unit,
    title: @Composable () -> Unit,
    summary: @Composable () -> Unit,
    chevron: @Composable () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.background)
            .border(1.dp, colors.border, shape)
            .then(if (onClick == null) Modifier else Modifier.clickable(role = Role.Button, onClick = onClick))
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(42.dp).background(colors.badge, badgeShape), contentAlignment = Alignment.Center) { icon() }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            title()
            summary()
        }
        chevron()
    }
}

@Composable
internal fun SemanticHero(
    colors: HeroPalette,
    shape: Shape,
    badgeShape: Shape,
    badgeSize: Dp,
    padding: Dp,
    icon: @Composable () -> Unit,
    title: @Composable () -> Unit,
    tag: @Composable () -> Unit,
    subtitle: @Composable () -> Unit,
    content: @Composable ColumnScope.() -> Unit = {},
) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Brush.linearGradient(listOf(colors.start, colors.end)))
            .padding(padding),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Box(Modifier.size(badgeSize).background(colors.badge, badgeShape), contentAlignment = Alignment.Center) { icon() }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(
                    Modifier.heightIn(min = 24.dp),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(Modifier.weight(1f)) { title() }
                    tag()
                }
                subtitle()
            }
        }
        content()
    }
}
