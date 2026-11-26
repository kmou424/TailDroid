package moe.kmou424.taildroid.ui.component.bottombar

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.People
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.ShortNavigationBar
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource

private fun Tab.icon(selected: Boolean) =
    when (this) {
        Tab.Overview -> if (selected) Icons.Filled.Dashboard else Icons.Outlined.Dashboard
        Tab.Peers -> if (selected) Icons.Filled.People else Icons.Outlined.People
        Tab.Taildrop -> if (selected) Icons.Filled.Folder else Icons.Outlined.Folder
        Tab.Settings -> if (selected) Icons.Filled.Settings else Icons.Outlined.Settings
    }

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun BottomBarMaterial(
    selected: Int,
    select: (Int) -> Unit,
    modifier: Modifier,
) {
    ShortNavigationBar(modifier = modifier, containerColor = MaterialTheme.colorScheme.surfaceContainer) {
        for (tab in Tab.entries) {
            val active = selected == tab.ordinal
            ShortNavigationBarItem(
                selected = active,
                onClick = { select(tab.ordinal) },
                icon = { Icon(tab.icon(active), null) },
                label = { Text(stringResource(tab.title)) },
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
