package moe.kmou424.taildroid.ui.component.material

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import moe.kmou424.taildroid.ui.theme.TaildroidDesignTokens

@Composable
fun TonalCard(
    modifier: Modifier = Modifier,
    hero: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(if (hero) TaildroidDesignTokens.HeroRadius else TaildroidDesignTokens.OuterRadius),
        colors =
            CardDefaults.cardColors(
                containerColor = if (hero) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
                contentColor = if (hero) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
            ),
        elevation = CardDefaults.cardElevation(defaultElevation = if (hero) 2.dp else 0.dp),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(TaildroidDesignTokens.MaterialGutter),
            verticalArrangement = Arrangement.spacedBy(TaildroidDesignTokens.Gap),
            content = content,
        )
    }
}

@Composable
fun SegmentedList(
    count: Int,
    content: @Composable (Int) -> Unit,
) {
    val outer = TaildroidDesignTokens.OuterRadius
    val inner = TaildroidDesignTokens.Small
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        repeat(count) { index ->
            val top = if (index == 0) outer else inner
            val bottom = if (index == count - 1) outer else inner
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(top, top, bottom, bottom),
                color = MaterialTheme.colorScheme.surfaceContainer,
            ) { content(index) }
        }
    }
}

@Composable
fun ExpressiveLink(
    title: String,
    detail: String? = null,
    action: () -> Unit,
) {
    Surface(onClick = action, color = Color.Transparent) {
        ListItem(
            headlineContent = { Text(title) },
            supportingContent = detail?.let { { Text(it) } },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        )
    }
}

@Composable
fun ExpressiveSwitch(
    title: String,
    checked: Boolean,
    change: (Boolean) -> Unit,
    enabled: Boolean = true,
) {
    ListItem(
        headlineContent = { Text(title) },
        trailingContent = { Switch(checked = checked, onCheckedChange = change, enabled = enabled) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
    )
}

@Composable
fun ExpressiveMenu(
    title: String,
    items: List<String>,
    selected: Int,
    change: (Int) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    ListItem(
        headlineContent = { Text(title) },
        trailingContent = {
            TextButton(onClick = { expanded = true }) { Text(items[selected]) }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                items.forEachIndexed { index, label ->
                    DropdownMenuItem(text = { Text(label) }, onClick = {
                        expanded = false
                        change(index)
                    })
                }
            }
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
    )
}
