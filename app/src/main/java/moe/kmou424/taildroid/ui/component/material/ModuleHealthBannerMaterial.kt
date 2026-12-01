package moe.kmou424.taildroid.ui.component.material

import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import moe.kmou424.taildroid.ui.ModuleHealthNotice
import moe.kmou424.taildroid.ui.component.SemanticBanner
import moe.kmou424.taildroid.ui.component.resolvedColorMode
import moe.kmou424.taildroid.ui.theme.TaildroidDesignTokens

@Composable
internal fun ModuleHealthBannerMaterial(
    notice: ModuleHealthNotice,
    onClick: (() -> Unit)?,
) {
    val palette = TaildroidDesignTokens.banner(notice.tone, resolvedColorMode())
    SemanticBanner(
        palette,
        RoundedCornerShape(20.dp),
        RoundedCornerShape(14.dp),
        onClick,
        icon = { Icon(Icons.Rounded.Shield, null, tint = palette.foreground) },
        title = {
            Text(
                stringResource(notice.title),
                color = palette.foreground,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
        },
        summary = { Text(stringResource(notice.summary), color = palette.summary, style = MaterialTheme.typography.bodySmall) },
        chevron = {
            if (onClick != null) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(18.dp), tint = palette.summary)
            }
        },
    )
}
