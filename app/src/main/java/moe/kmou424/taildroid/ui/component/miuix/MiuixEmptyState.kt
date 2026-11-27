package moe.kmou424.taildroid.ui.component.miuix

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.kmou424.taildroid.ui.component.EmptyState
import moe.kmou424.taildroid.ui.theme.LocalTaildroidDarkTheme
import moe.kmou424.taildroid.ui.theme.StatusTone
import moe.kmou424.taildroid.ui.theme.TaildroidDesignTokens
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun MiuixEmptyState(
    icon: ImageVector,
    title: Int,
    helper: Int,
) {
    val colors = MiuixTheme.colorScheme
    val badge = TaildroidDesignTokens.colors(StatusTone.INFO, LocalTaildroidDarkTheme.current)
    EmptyState(
        colors.surfaceContainer,
        Color(badge.background),
        18.dp,
        icon = { Icon(icon, null, tint = Color(badge.foreground)) },
        title = {
            Text(
                stringResource(title),
                color = colors.onSurfaceContainer,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
            )
        },
        helper = {
            Text(
                stringResource(helper),
                color = colors.onSurfaceVariantSummary,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
        },
    )
}
