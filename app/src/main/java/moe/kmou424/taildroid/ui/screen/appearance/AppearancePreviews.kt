package moe.kmou424.taildroid.ui.screen.appearance

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import moe.kmou424.taildroid.ui.theme.UiMode

@Composable
internal fun StyleWireframe(
    mode: UiMode,
    floating: Boolean,
    background: Color,
    primary: Color,
    row: Color,
) {
    val material = mode == UiMode.Material
    Column(
        Modifier
            .fillMaxWidth()
            .height(82.dp)
            .background(background, RoundedCornerShape(12.dp))
            .padding(8.dp),
        verticalArrangement = Arrangement.SpaceBetween,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.fillMaxWidth().height(22.dp).background(primary, RoundedCornerShape(if (material) 12.dp else 7.dp)))
        Column(verticalArrangement = Arrangement.spacedBy(if (material) 2.dp else 4.dp)) {
            val top = if (material) RoundedCornerShape(7.dp, 7.dp, 2.dp, 2.dp) else RoundedCornerShape(4.dp)
            val bottom = if (material) RoundedCornerShape(2.dp, 2.dp, 7.dp, 7.dp) else RoundedCornerShape(4.dp)
            Box(Modifier.fillMaxWidth().height(9.dp).background(row, top))
            Box(Modifier.fillMaxWidth().height(9.dp).background(row, bottom))
        }
        Box(
            Modifier
                .fillMaxWidth(if (floating) 0.72f else 1f)
                .height(12.dp)
                .background(row, if (floating) CircleShape else RoundedCornerShape(4.dp)),
        )
    }
}

@Composable
internal fun AccentSwatches(
    state: AppearanceUiState,
    actions: AppearanceActions,
    accent: Color,
    check: @Composable () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
    ) {
        for ((seed, label) in state.swatches) {
            val selected = seed == state.settings.keyColor
            val name = stringResource(label)
            Box(
                Modifier
                    .size(48.dp)
                    .selectable(selected, role = Role.RadioButton, onClick = { actions.seed(seed) })
                    .semantics { contentDescription = name },
                contentAlignment = Alignment.Center,
            ) {
                val color =
                    if (seed == 0) {
                        Brush.sweepGradient(
                            listOf(Color(0xFF3B5BDB), Color(0xFF10B981), Color(0xFFF59E0B), Color(0xFFEC4899), Color(0xFF3B5BDB)),
                        )
                    } else {
                        Brush.linearGradient(listOf(Color(seed), Color(seed)))
                    }
                Box(
                    Modifier
                        .size(44.dp)
                        .then(if (selected) Modifier.border(2.dp, accent, CircleShape).padding(4.dp) else Modifier)
                        .background(color, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    if (selected) {
                        Box(
                            Modifier.size(24.dp).background(Color.Black.copy(alpha = 0.68f), CircleShape),
                            Alignment.Center,
                        ) { check() }
                    }
                }
            }
        }
    }
}
