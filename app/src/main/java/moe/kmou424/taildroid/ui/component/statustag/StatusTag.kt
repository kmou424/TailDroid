package moe.kmou424.taildroid.ui.component.statustag

import androidx.compose.runtime.Composable
import moe.kmou424.taildroid.ui.theme.LocalUiMode
import moe.kmou424.taildroid.ui.theme.StatusTone
import moe.kmou424.taildroid.ui.theme.UiMode

@Composable
fun StatusTag(
    label: String,
    tone: StatusTone,
) {
    when (LocalUiMode.current) {
        UiMode.Miuix -> StatusTagMiuix(label, tone)
        UiMode.Material -> StatusTagMaterial(label, tone)
    }
}
