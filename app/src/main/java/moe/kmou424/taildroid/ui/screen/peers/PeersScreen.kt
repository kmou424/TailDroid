package moe.kmou424.taildroid.ui.screen.peers

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.flow.distinctUntilChanged
import moe.kmou424.taildroid.ui.theme.LocalUiMode
import moe.kmou424.taildroid.ui.theme.UiMode

@Composable
fun PeersScreen(
    state: PeersUiState,
    actions: PeersActions,
    active: Boolean,
) {
    var query by rememberSaveable { mutableStateOf(state.query) }
    var filter by rememberSaveable { mutableStateOf(state.filter) }
    val display = state.copy(query = query, filter = filter)
    val bound = actions.copy(search = { query = it }, filter = { filter = it })
    when (LocalUiMode.current) {
        UiMode.Miuix -> PeersMiuix(display, bound, active)
        UiMode.Material -> PeersMaterial(display, bound, active)
    }
}

@Composable
internal fun ProbeVisiblePeers(
    listState: LazyListState,
    active: Boolean,
    actions: PeersActions,
) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val onVisiblePeersChanged by rememberUpdatedState(actions.onVisiblePeersChanged)
    val onStopProbing by rememberUpdatedState(actions.onStopProbing)
    LaunchedEffect(listState, lifecycle, active) {
        if (!active) {
            onStopProbing()
            return@LaunchedEffect
        }
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            try {
                snapshotFlow { listState.layoutInfo.visibleItemsInfo.mapNotNull { it.key as? String } }
                    .distinctUntilChanged()
                    .collect { onVisiblePeersChanged(it) }
            } finally {
                onStopProbing()
            }
        }
    }
}
