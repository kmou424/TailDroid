package moe.kmou424.taildroid.ui.component.statustag

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import moe.kmou424.taildroid.ui.theme.LocalTaildroidDarkTheme
import moe.kmou424.taildroid.ui.theme.StatusTone
import moe.kmou424.taildroid.ui.theme.TaildroidDesignTokens

@Composable
fun StatusTagMaterial(
    label: String,
    tone: StatusTone,
) {
    val pair = TaildroidDesignTokens.colors(tone, LocalTaildroidDarkTheme.current)
    val foreground = Color(pair.foreground)
    Surface(shape = CircleShape, color = Color(pair.background), contentColor = foreground) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Box(Modifier.size(6.5.dp).background(foreground, CircleShape))
            Text(label, style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
internal fun CompactPillMaterial(
    label: String,
    tone: StatusTone,
    monospace: Boolean = false,
) {
    val pair = TaildroidDesignTokens.colors(tone, LocalTaildroidDarkTheme.current)
    Text(
        label,
        modifier = Modifier.background(Color(pair.background), CircleShape).padding(horizontal = 6.dp, vertical = 2.dp),
        color = Color(pair.foreground),
        style = MaterialTheme.typography.labelSmall.let { if (monospace) it.merge(TaildroidDesignTokens.Numerals) else it },
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis,
    )
}
