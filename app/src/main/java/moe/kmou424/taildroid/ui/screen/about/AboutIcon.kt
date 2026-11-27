package moe.kmou424.taildroid.ui.screen.about

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import moe.kmou424.taildroid.R

@Composable
internal fun AboutIcon() {
    val resources = LocalResources.current
    val configuration = LocalConfiguration.current
    val theme = LocalContext.current.theme
    val iconSize = 64.dp
    val pixels = with(LocalDensity.current) { iconSize.roundToPx() }
    val icon =
        remember(resources, configuration, theme, pixels) {
            resources.getDrawable(R.mipmap.ic_launcher, theme).toBitmap(pixels, pixels).asImageBitmap()
        }
    Image(icon, stringResource(R.string.app_name), Modifier.size(iconSize).clip(RoundedCornerShape(16.dp)))
}
