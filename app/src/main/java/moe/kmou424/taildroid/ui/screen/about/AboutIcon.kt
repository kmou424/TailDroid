package moe.kmou424.taildroid.ui.screen.about

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import moe.kmou424.taildroid.R

@Composable
internal fun AboutIcon(
    modifier: Modifier = Modifier,
    iconSize: Dp = 76.dp,
    radius: Dp = 20.dp,
    elevation: Dp = 10.dp,
) {
    val resources = LocalResources.current
    val configuration = LocalConfiguration.current
    val theme = LocalContext.current.theme
    val pixels = with(LocalDensity.current) { iconSize.roundToPx() }
    val icon =
        remember(resources, configuration, theme, pixels) {
            resources.getDrawable(R.mipmap.ic_launcher, theme).toBitmap(pixels, pixels).asImageBitmap()
        }
    val shape = RoundedCornerShape(radius)
    Image(icon, null, modifier.size(iconSize).shadow(elevation, shape).clip(shape))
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
    chevron: @Composable () -> Unit,
) {
    val uriHandler = LocalUriHandler.current
    val shape = RoundedCornerShape(radius.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(background)
            .clickable(role = Role.Button) { runCatching { uriHandler.openUri(AUTHOR_PROFILE_URL) } }
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AuthorAvatar(monogram)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            name()
            role()
        }
        chevron()
    }
}

@Composable
private fun AuthorAvatar(monogram: @Composable () -> Unit) {
    val context = LocalContext.current.applicationContext
    var avatar by remember { mutableStateOf(GitHubAuthorAvatar.peek()) }
    LaunchedEffect(context) {
        val cacheDir = withContext(Dispatchers.IO) { context.cacheDir } ?: return@LaunchedEffect
        GitHubAuthorAvatar.load(cacheDir).collect { avatar = it }
    }
    val alpha by animateFloatAsState(if (avatar == null) 0f else 1f, label = "Author avatar")
    Box(
        Modifier.size(44.dp).clip(CircleShape).background(
            Brush.linearGradient(listOf(Color(0xFF2743A6), Color(0xFF4C6EF5))),
        ),
        contentAlignment = Alignment.Center,
    ) {
        monogram()
        avatar?.let {
            Image(
                bitmap = it,
                contentDescription = null,
                modifier = Modifier.matchParentSize().graphicsLayer { this.alpha = alpha },
                contentScale = ContentScale.Crop,
            )
        }
    }
}
