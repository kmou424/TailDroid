package moe.kmou424.taildroid.ui.component.material

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import moe.kmou424.taildroid.ui.theme.TaildroidDesignTokens

@Composable
fun TonalCard(
    modifier: Modifier = Modifier,
    hero: Boolean = false,
    container: Color? = null,
    foreground: Color? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(if (hero) TaildroidDesignTokens.HeroRadius else TaildroidDesignTokens.OuterRadius),
        colors =
            CardDefaults.cardColors(
                containerColor =
                    container ?: if (hero) scheme.primaryContainer else scheme.surfaceContainer,
                contentColor = foreground ?: if (hero) scheme.onPrimaryContainer else scheme.onSurface,
            ),
        elevation = CardDefaults.cardElevation(defaultElevation = if (hero) 2.dp else 0.dp),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(if (hero) 20.dp else TaildroidDesignTokens.MaterialGutter),
            verticalArrangement = Arrangement.spacedBy(TaildroidDesignTokens.Gap),
            content = content,
        )
    }
}

@Composable
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
fun SegmentedList(
    count: Int,
    content: @Composable (Int) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
        repeat(count) { content(it) }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
internal fun LazyListScope.segmentedList(
    count: Int,
    key: (Int) -> String,
    content: @Composable (Int) -> Unit,
) {
    items(count, key = key) { index ->
        val gap = if (index < count - 1) ListItemDefaults.SegmentedGap else 0.dp
        Box(Modifier.padding(bottom = gap)) { content(index) }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ExpressiveRow(
    index: Int,
    count: Int,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    leading: @Composable (() -> Unit)? = null,
    supporting: @Composable (() -> Unit)? = null,
    trailing: @Composable (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val shapes = ListItemDefaults.segmentedShapes(index, count)
    val colors = ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    if (onClick == null) {
        ListItem(
            modifier = modifier.fillMaxWidth(),
            leadingContent = leading,
            supportingContent = supporting,
            trailingContent = trailing,
            shapes = shapes,
            colors = colors,
            content = content,
        )
    } else {
        ListItem(
            onClick = onClick,
            modifier = modifier.fillMaxWidth(),
            leadingContent = leading,
            supportingContent = supporting,
            trailingContent = trailing,
            shapes = shapes,
            colors = colors,
            content = content,
        )
    }
}

@Composable
fun ExpressiveSwitch(
    checked: Boolean,
    change: ((Boolean) -> Unit)?,
    enabled: Boolean = true,
) {
    Switch(
        checked = checked,
        onCheckedChange = change,
        enabled = enabled,
        thumbContent =
            if (checked) {
                { Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(SwitchDefaults.IconSize)) }
            } else {
                null
            },
    )
}

@Composable
fun ExpressiveMenu(
    items: List<String>,
    selected: Int,
    change: (Int) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    androidx.compose.foundation.layout.Box {
        TextButton(onClick = { expanded = true }) { Text(items[selected]) }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            items.forEachIndexed { index, label ->
                DropdownMenuItem(text = { Text(label) }, onClick = {
                    expanded = false
                    change(index)
                })
            }
        }
    }
}

@Composable
fun ExpressiveMenuRow(
    title: String,
    icon: ImageVector,
    items: List<String>,
    selected: Int,
    change: (Int) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        ExpressiveRow(
            0,
            1,
            onClick = { expanded = true },
            leading = { Icon(icon, null) },
            trailing = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(items[selected])
                    Icon(Icons.Rounded.UnfoldMore, null, Modifier.size(18.dp))
                }
            },
        ) { Text(title) }
        Box(Modifier.align(Alignment.BottomEnd)) {
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                items.forEachIndexed { index, label ->
                    DropdownMenuItem(
                        text = { Text(label) },
                        trailingIcon = if (index == selected) ({ Icon(Icons.Filled.Check, null) }) else null,
                        onClick = {
                            expanded = false
                            change(index)
                        },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ExpressiveSegments(
    options: List<String>,
    selected: Int,
    enabled: Boolean = true,
    select: (Int) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
    ) {
        options.forEachIndexed { index, label ->
            ToggleButton(
                checked = index == selected,
                onCheckedChange = { select(index) },
                enabled = enabled,
                modifier = Modifier.weight(1f),
                contentPadding =
                    androidx.compose.foundation.layout
                        .PaddingValues(horizontal = 4.dp),
                shapes =
                    when (index) {
                        0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                        options.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                        else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                    },
            ) {
                Text(label, textAlign = TextAlign.Center, maxLines = 2)
            }
        }
    }
}
