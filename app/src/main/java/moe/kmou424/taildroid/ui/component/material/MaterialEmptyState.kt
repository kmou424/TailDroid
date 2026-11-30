package moe.kmou424.taildroid.ui.component.material

import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import moe.kmou424.taildroid.ui.component.EmptyState
import moe.kmou424.taildroid.ui.theme.LocalTaildroidDarkTheme
import moe.kmou424.taildroid.ui.theme.StatusTone
import moe.kmou424.taildroid.ui.theme.TaildroidDesignTokens

@Composable
internal fun MaterialEmptyState(
    icon: ImageVector,
    title: Int,
    helper: Int,
    tone: StatusTone? = null,
    helperMaxLines: Int = 1,
) {
    val colors = MaterialTheme.colorScheme
    val dark = LocalTaildroidDarkTheme.current
    val badge = tone?.let { TaildroidDesignTokens.colors(it, dark) }
    EmptyState(
        colors.surfaceContainer,
        badge?.let { Color(it.background) } ?: colors.primaryContainer,
        20.dp,
        icon = { Icon(icon, null, tint = badge?.let { Color(it.foreground) } ?: colors.onPrimaryContainer) },
        title = { Text(stringResource(title), style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center) },
        helper = {
            Text(
                stringResource(helper),
                color = colors.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
                maxLines = helperMaxLines,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
        },
    )
}
