package moe.kmou424.taildroid.ui.component.miuix

import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.kmou424.taildroid.ui.ModuleHealthNotice
import moe.kmou424.taildroid.ui.component.SemanticBanner
import moe.kmou424.taildroid.ui.component.resolvedColorMode
import moe.kmou424.taildroid.ui.theme.TaildroidDesignTokens
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.ChevronForward

@Composable
internal fun ModuleHealthBannerMiuix(
    notice: ModuleHealthNotice,
    onClick: (() -> Unit)?,
) {
    val palette = TaildroidDesignTokens.banner(notice.tone, resolvedColorMode())
    SemanticBanner(
        palette,
        RoundedCornerShape(18.dp),
        CircleShape,
        onClick,
        icon = { Icon(MiuixTaildroidIcons.Shield, null, tint = palette.foreground) },
        title = { Text(stringResource(notice.title), color = palette.foreground, fontSize = 15.sp, fontWeight = FontWeight.SemiBold) },
        summary = { Text(stringResource(notice.summary), color = palette.summary, fontSize = 13.sp) },
        chevron = {
            if (onClick != null) Icon(MiuixIcons.ChevronForward, null, Modifier.size(18.dp), tint = palette.summary)
        },
    )
}
