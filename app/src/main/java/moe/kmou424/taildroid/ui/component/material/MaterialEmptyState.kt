package moe.kmou424.taildroid.ui.component.material

import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import moe.kmou424.taildroid.ui.component.EmptyState

@Composable
internal fun MaterialEmptyState(
    icon: ImageVector,
    title: Int,
    helper: Int,
) {
    val colors = MaterialTheme.colorScheme
    EmptyState(
        colors.surfaceContainer,
        colors.primaryContainer,
        20.dp,
        icon = { Icon(icon, null, tint = colors.onPrimaryContainer) },
        title = { Text(stringResource(title), style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center) },
        helper = {
            Text(
                stringResource(helper),
                color = colors.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
        },
    )
}
