package moe.kmou424.taildroid.ui.component.statustag

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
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
    Text(
        text = label,
        modifier = Modifier.background(Color(pair.background), CircleShape).padding(horizontal = 10.dp, vertical = 4.dp),
        color = Color(pair.foreground),
        style = MiuixTheme.textStyles.footnote1,
    )
}
