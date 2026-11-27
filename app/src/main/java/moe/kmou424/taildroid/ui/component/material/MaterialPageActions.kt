package moe.kmou424.taildroid.ui.component.material

import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.ui.component.PageAction

@Composable
internal fun MaterialPageIconButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
) {
    IconButton(onClick = onClick, enabled = enabled) { Icon(icon, label) }
}

@Composable
internal fun MaterialOverflowMenu(items: List<PageAction>) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        MaterialPageIconButton(Icons.Rounded.MoreVert, stringResource(R.string.more_actions), { expanded = true })
        MaterialActionMenu(expanded, { expanded = false }, items)
    }
}

@Composable
internal fun MaterialActionMenu(
    expanded: Boolean,
    dismiss: () -> Unit,
    items: List<PageAction>,
) {
    DropdownMenu(expanded = expanded, onDismissRequest = dismiss) {
        items.forEach { action ->
            val error = MaterialTheme.colorScheme.error
            DropdownMenuItem(
                text = { Text(action.label) },
                leadingIcon = { Icon(action.icon, null) },
                enabled = action.enabled,
                colors =
                    if (action.destructive) {
                        MenuDefaults.itemColors(
                            textColor = error,
                            leadingIconColor = error,
                        )
                    } else {
                        MenuDefaults.itemColors()
                    },
                onClick = {
                    dismiss()
                    action.run()
                },
            )
        }
    }
}
