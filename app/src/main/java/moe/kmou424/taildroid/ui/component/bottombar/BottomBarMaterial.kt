package moe.kmou424.taildroid.ui.component.bottombar

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationItemIconPosition
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.ShortNavigationBar
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.ShortNavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

private fun Tab.icon(selected: Boolean) =
    when (this) {
        Tab.Overview -> if (selected) Icons.Filled.Home else Icons.Outlined.Home
        Tab.Peers -> if (selected) Icons.Filled.Hub else Icons.Outlined.Hub
        Tab.Taildrop -> if (selected) Icons.Filled.SwapVert else Icons.Outlined.SwapVert
        Tab.Settings -> if (selected) Icons.Filled.Settings else Icons.Outlined.Settings
    }

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun BottomBarMaterial(
    selected: Int,
    select: (Int) -> Unit,
    floating: Boolean,
    modifier: Modifier = Modifier,
    horizontal: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    if (floating) {
        HorizontalFloatingToolbar(
            expanded = true,
            modifier =
                modifier
                    .shadow(6.dp, CircleShape)
                    .border(1.dp, colors.outlineVariant.copy(alpha = 0.5f), CircleShape)
                    .selectableGroup(),
            shape = CircleShape,
            colors =
                FloatingToolbarDefaults.standardFloatingToolbarColors(
                    toolbarContainerColor = colors.surfaceContainerHigh,
                ),
        ) {
            for (tab in Tab.entries) {
                val active = selected == tab.ordinal
                val label = stringResource(tab.title)
                val foreground = if (active) colors.onSecondaryContainer else colors.onSurfaceVariant
                Column(
                    Modifier
                        .weight(1f)
                        .height(52.dp)
                        .clip(CircleShape)
                        .background(if (active) colors.secondaryContainer else Color.Transparent)
                        .selectable(active, role = Role.Tab, onClick = { select(tab.ordinal) })
                        .padding(horizontal = 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
                ) {
                    Icon(tab.icon(active), null, Modifier.size(22.dp), tint = foreground)
                    Text(
                        label,
                        color = foreground,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        return
    }
    ShortNavigationBar(modifier = modifier, containerColor = colors.surfaceContainer) {
        for (tab in Tab.entries) {
            val active = selected == tab.ordinal
            ShortNavigationBarItem(
                selected = active,
                onClick = { select(tab.ordinal) },
                icon = { Icon(tab.icon(active), null) },
                label = { Text(stringResource(tab.title)) },
                iconPosition = if (horizontal) NavigationItemIconPosition.Start else NavigationItemIconPosition.Top,
                colors = ShortNavigationBarItemDefaults.colors(selectedIndicatorColor = colors.secondaryContainer),
            )
        }
    }
}

@Composable
fun NavigationRailMaterial(
    selected: Int,
    select: (Int) -> Unit,
) {
    NavigationRail(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
        for (tab in Tab.entries) {
            val active = selected == tab.ordinal
            NavigationRailItem(
                selected = active,
                onClick = { select(tab.ordinal) },
                icon = { Icon(tab.icon(active), null) },
                label = { Text(stringResource(tab.title)) },
            )
        }
    }
}
