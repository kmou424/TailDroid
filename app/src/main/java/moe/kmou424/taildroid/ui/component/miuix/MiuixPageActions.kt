package moe.kmou424.taildroid.ui.component.miuix

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.ui.component.PageAction
import top.yukonga.miuix.kmp.basic.DropdownDefaults
import top.yukonga.miuix.kmp.basic.DropdownImpl
import top.yukonga.miuix.kmp.basic.DropdownItem
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.ListPopupColumn
import top.yukonga.miuix.kmp.basic.PopupPositionProvider
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.theme.LocalContentColor
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.window.WindowListPopup

@Composable
internal fun MiuixPageIconButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    busy: Boolean = false,
) {
    val content: @Composable () -> Unit = {
        if (busy) {
            InfiniteProgressIndicator(
                Modifier.semantics { contentDescription = label },
                color = LocalContentColor.current,
                size = 18.dp,
            )
        } else {
            Icon(icon, label, Modifier.size(24.dp))
        }
    }
    if (enabled && !busy && supportsMiuixGlass()) {
        GlassIconButton(onClick = onClick, content = content)
    } else {
        IconButton(
            onClick = onClick,
            enabled = enabled && !busy,
            backgroundColor = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.07f),
            cornerRadius = 24.dp,
            minHeight = 48.dp,
            minWidth = 48.dp,
            content = content,
        )
    }
}

@Composable
internal fun MiuixOverflowMenu(items: List<PageAction>) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        MiuixPageIconButton(MiuixTaildroidIcons.More, stringResource(R.string.more_actions), { expanded = true })
        MiuixActionMenu(expanded, { expanded = false }, items)
    }
}

@Composable
internal fun MiuixActionMenu(
    expanded: Boolean,
    dismiss: () -> Unit,
    items: List<PageAction>,
) {
    WindowListPopup(
        show = expanded,
        alignment = PopupPositionProvider.Align.End,
        enableWindowDim = false,
        onDismissRequest = dismiss,
    ) {
        ListPopupColumn {
            items.forEachIndexed { index, action ->
                val colors = MiuixTheme.colorScheme
                val dropdownColors =
                    if (action.destructive) {
                        DropdownDefaults.dropdownColors(
                            contentColor = colors.error,
                        )
                    } else {
                        DropdownDefaults.dropdownColors()
                    }
                DropdownImpl(
                    item = DropdownItem(action.label, enabled = action.enabled, icon = { Icon(action.icon, null, it) }),
                    optionSize = items.size,
                    isSelected = false,
                    index = index,
                    dropdownColors = dropdownColors,
                    enabled = action.enabled,
                    dialogMode = false,
                    hasSubmenu = false,
                    isFirst = index == 0,
                    isLast = index == items.lastIndex,
                    onSelectedIndexChange = {
                        dismiss()
                        action.run()
                    },
                )
            }
        }
    }
}
