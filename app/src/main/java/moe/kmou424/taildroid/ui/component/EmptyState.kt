package moe.kmou424.taildroid.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@Composable
internal fun EmptyState(
    container: Color,
    badge: Color,
    radius: Dp,
    icon: @Composable () -> Unit,
    title: @Composable () -> Unit,
    helper: @Composable () -> Unit,
) {
    Column(
        Modifier.fillMaxWidth().background(container, RoundedCornerShape(radius)).padding(horizontal = 20.dp, vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(Modifier.padding(bottom = 4.dp).size(48.dp).background(badge, CircleShape), contentAlignment = Alignment.Center) { icon() }
        title()
        helper()
    }
}
