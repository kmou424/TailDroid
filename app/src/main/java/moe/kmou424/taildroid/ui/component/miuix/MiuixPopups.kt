package moe.kmou424.taildroid.ui.component.miuix

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.glass.GlassBottomSheet
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.overlay.OverlayBottomSheet
import top.yukonga.miuix.kmp.overlay.OverlayDialog

@Composable
fun MiuixDialog(
    title: String,
    dismiss: () -> Unit,
    summary: String? = null,
    content: @Composable () -> Unit,
) {
    if (supportsMiuixGlass()) {
        GlassDialog(
            onDismissRequest = dismiss,
            show = true,
            backdrop = LocalPageBackdrop.current,
            title = title,
            summary = summary,
            content = content,
        )
    } else {
        OverlayDialog(show = true, title = title, summary = summary, onDismissRequest = dismiss, content = content)
    }
}

@Composable
fun MiuixDialogAction(
    text: String,
    action: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (supportsMiuixGlass()) {
        GlassDialogButton(onClick = action, modifier = modifier) { Text(text) }
    } else {
        TextButton(text, action, modifier)
    }
}

@Composable
fun MiuixSheet(
    title: String?,
    dismiss: () -> Unit,
    content: @Composable (PaddingValues) -> Unit,
) {
    if (supportsMiuixGlass()) {
        GlassBottomSheet(
            onDismissRequest = dismiss,
            show = true,
            backdrop = LocalPageBackdrop.current,
            title = title,
            progressiveBlur = title != null,
            content = content,
        )
    } else {
        OverlayBottomSheet(show = true, title = title, onDismissRequest = dismiss) { content(PaddingValues()) }
    }
}
