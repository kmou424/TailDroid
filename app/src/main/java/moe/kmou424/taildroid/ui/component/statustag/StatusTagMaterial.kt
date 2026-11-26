package moe.kmou424.taildroid.ui.component.statustag

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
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
    Surface(shape = CircleShape, color = Color(pair.background), contentColor = Color(pair.foreground)) {
        Text(label, Modifier.padding(horizontal = 12.dp, vertical = 5.dp), style = MaterialTheme.typography.labelMedium)
    }
}
