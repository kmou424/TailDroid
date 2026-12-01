package moe.kmou424.taildroid.ui.component.miuix

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import moe.kmou424.taildroid.ui.theme.TaildroidDesignTokens
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.TabRowWithContour
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassDropdownPreference
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.preference.WindowDropdownPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun MiuixCircleIcon(
    image: ImageVector,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier.size(48.dp).background(MiuixTheme.colorScheme.primaryContainer, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(image, null, tint = MiuixTheme.colorScheme.onPrimaryContainer)
    }
}

@Composable
fun MiuixSettingGroup(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = CardDefaults.CornerRadius,
    content: @Composable () -> Unit,
) {
    Card(modifier.fillMaxWidth(), cornerRadius = cornerRadius, insideMargin = PaddingValues(0.dp)) { content() }
}

@Composable
fun MiuixLink(
    title: String,
    detail: String? = null,
    enabled: Boolean = true,
    value: String? = null,
    monospace: Boolean = false,
    action: () -> Unit,
) {
    ArrowPreference(
        title = title,
        summary = detail,
        enabled = enabled,
        onClick = action.takeIf { enabled },
        endActions = {
            if (value != null) {
                val style = MiuixTheme.textStyles.body2
                Text(
                    value,
                    style = if (monospace) style.merge(TaildroidDesignTokens.Numerals) else style,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary.let { if (enabled) it else it.copy(alpha = 0.45f) },
                )
            }
        },
    )
}

@Composable
fun MiuixToggle(
    title: String,
    checked: Boolean,
    change: (Boolean) -> Unit,
    enabled: Boolean = true,
    summary: String? = null,
) {
    SwitchPreference(checked = checked, onCheckedChange = change, title = title, enabled = enabled, summary = summary)
}

@Composable
fun MiuixChoice(
    title: String,
    items: List<String>,
    selected: Int,
    leading: @Composable (() -> Unit)? = null,
    summary: String? = null,
    enabled: Boolean = true,
    change: (Int) -> Unit,
) {
    if (supportsMiuixGlass()) {
        GlassDropdownPreference(
            onSelectedIndexChange = change,
            items = items,
            selectedIndex = selected,
            title = title,
            summary = summary,
            enabled = enabled,
            startAction = leading,
            backdrop = LocalPageBackdrop.current,
        )
    } else {
        WindowDropdownPreference(
            items = items,
            selectedIndex = selected,
            title = title,
            summary = summary,
            enabled = enabled,
            startAction = leading,
            onSelectedIndexChange = change,
        )
    }
}

@Composable
fun MiuixSegments(
    options: List<String>,
    selected: Int,
    select: (Int) -> Unit,
) {
    // These selectors are drawn inside the page backdrop source.
    TabRowWithContour(options, selected, select)
}
