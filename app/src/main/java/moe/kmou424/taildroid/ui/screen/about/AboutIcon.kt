package moe.kmou424.taildroid.ui.screen.about

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import moe.kmou424.taildroid.R

@Composable
internal fun AboutIcon() {
    val resources = LocalResources.current
    val configuration = LocalConfiguration.current
    val theme = LocalContext.current.theme
    val iconSize = 76.dp
    val pixels = with(LocalDensity.current) { iconSize.roundToPx() }
    val icon =
        remember(resources, configuration, theme, pixels) {
            resources.getDrawable(R.mipmap.ic_launcher, theme).toBitmap(pixels, pixels).asImageBitmap()
        }
    val shape = RoundedCornerShape(20.dp)
    Image(icon, null, Modifier.size(iconSize).shadow(10.dp, shape).clip(shape))
}

@Composable
internal fun AboutHero(
    listState: LazyListState,
    gradient: List<Color>,
    radius: Int,
    pillColor: Color,
    name: @Composable () -> Unit,
    version: @Composable () -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(radius.dp))
            .background(Brush.verticalGradient(gradient))
            .padding(start = 20.dp, top = 30.dp, end = 20.dp, bottom = 26.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            Modifier.graphicsLayer {
                val distance = 160.dp.toPx()
                val offset = if (listState.firstVisibleItemIndex == 0) listState.firstVisibleItemScrollOffset.toFloat() else distance
                val progress = (offset / distance).coerceIn(0f, 1f)
                scaleX = 1f - 0.18f * progress
                scaleY = scaleX
                alpha = 1f - 0.55f * progress
                translationY = offset * 0.22f
            },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            AboutIcon()
            Box(Modifier.padding(top = 14.dp)) { name() }
            Box(
                Modifier.padding(top = 6.dp).background(pillColor, CircleShape).padding(horizontal = 12.dp, vertical = 4.dp),
            ) { version() }
        }
    }
}

@Composable
internal fun AboutAuthor(
    background: Color,
    radius: Int,
    monogram: @Composable () -> Unit,
    name: @Composable () -> Unit,
    role: @Composable () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().background(background, RoundedCornerShape(radius.dp)).padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(44.dp).background(
                Brush.linearGradient(listOf(Color(0xFF2743A6), Color(0xFF4C6EF5))),
                CircleShape,
            ),
            contentAlignment = Alignment.Center,
        ) { monogram() }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            name()
            role()
        }
    }
}
