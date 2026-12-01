package moe.kmou424.taildroid.ui.component.statustag

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.kmou424.taildroid.ui.theme.LocalTaildroidDarkTheme
import moe.kmou424.taildroid.ui.theme.StatusTone
import moe.kmou424.taildroid.ui.theme.TaildroidDesignTokens
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun StatusTagMiuix(
    label: String,
    tone: StatusTone,
) {
    val pair = TaildroidDesignTokens.colors(tone, LocalTaildroidDarkTheme.current)
    val foreground = Color(pair.foreground)
    Row(
        modifier = Modifier.background(Color(pair.background), CircleShape).padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Box(Modifier.size(6.5.dp).background(foreground, CircleShape))
        Text(label, color = foreground, style = MiuixTheme.textStyles.footnote1)
    }
}

@Composable
internal fun CompactPillMiuix(
    label: String,
    tone: StatusTone,
    monospace: Boolean = false,
) {
    val pair = TaildroidDesignTokens.colors(tone, LocalTaildroidDarkTheme.current)
    Text(
        label,
        modifier = Modifier.background(Color(pair.background), CircleShape).padding(horizontal = 6.dp, vertical = 2.dp),
        color = Color(pair.foreground),
        style = MiuixTheme.textStyles.footnote1.let { if (monospace) it.merge(TaildroidDesignTokens.Numerals) else it },
        fontSize = 11.sp,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis,
    )
}
