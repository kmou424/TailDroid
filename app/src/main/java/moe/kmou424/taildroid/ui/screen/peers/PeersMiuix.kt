package moe.kmou424.taildroid.ui.screen.peers

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.core.Peer
import moe.kmou424.taildroid.ui.component.miuix.MiuixPageScaffold
import moe.kmou424.taildroid.ui.component.miuix.MiuixSegments
import moe.kmou424.taildroid.ui.component.miuix.MiuixTaildroidIcons
import moe.kmou424.taildroid.ui.component.statustag.StatusTagMiuix
import moe.kmou424.taildroid.ui.pathStatus
import moe.kmou424.taildroid.ui.resolve
import moe.kmou424.taildroid.ui.theme.TaildroidDesignTokens
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.InputField
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Phone
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.basic.SearchBar as SuperSearchBar

@Composable
fun PeersMiuix(
    state: PeersUiState,
    actions: PeersActions,
) {
    val peers = state.shown
    val sectionGap = TaildroidDesignTokens.MiuixGutter
    MiuixPageScaffold(stringResource(R.string.peers), refreshing = state.refreshing, refresh = actions.refresh, itemSpacing = 0.dp) {
        item {
            val focus = LocalFocusManager.current
            SuperSearchBar(
                inputField = {
                    InputField(
                        state.query,
                        actions.search,
                        { focus.clearFocus() },
                        false,
                        {},
                        label = stringResource(R.string.search_peers),
                    )
                },
                onExpandedChange = {},
                modifier = Modifier.padding(bottom = sectionGap),
            ) {}
        }
        item {
            Box(Modifier.padding(bottom = sectionGap)) {
                MiuixSegments(PeerFilter.entries.map { stringResource(it.label) }, state.filter.ordinal) {
                    actions.filter(PeerFilter.entries[it])
                }
            }
        }
        if (peers.isEmpty()) {
            item {
                Card(Modifier.fillMaxWidth(), insideMargin = PaddingValues(16.dp)) { Text(stringResource(R.string.empty)) }
            }
        } else {
            itemsIndexed(peers, key = { _, peer -> peer.id }) { index, peer ->
                val shape =
                    when {
                        peers.size == 1 -> RoundedCornerShape(18.dp)
                        index == 0 -> RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp)
                        index == peers.lastIndex -> RoundedCornerShape(bottomStart = 18.dp, bottomEnd = 18.dp)
                        else -> RoundedCornerShape(0.dp)
                    }
                val path = peer.pathStatus()
                Column(Modifier.fillMaxWidth().clip(shape).background(MiuixTheme.colorScheme.surfaceContainer)) {
                    if (index > 0) HorizontalDivider(Modifier.padding(start = 68.dp, end = 16.dp))
                    ArrowPreference(
                        peer.name,
                        summary =
                            listOfNotNull(
                                peer.target,
                                stringResource(R.string.exit_node).takeIf { peer.exitNodeOption },
                                stringResource(R.string.subnets).takeIf { !peer.primaryRoutes.isNullOrEmpty() },
                            ).joinToString(" · "),
                        startAction = { PeerIconMiuix(peer) },
                        endActions = { StatusTagMiuix(path.label.resolve(), path.tone) },
                        onClick = { actions.open(peer) },
                    )
                }
            }
        }
    }
}

@Composable
private fun PeerIconMiuix(peer: Peer) {
    val colors = MiuixTheme.colorScheme
    Box(Modifier.size(40.dp).background(colors.surfaceContainerHigh, CircleShape), contentAlignment = Alignment.Center) {
        val icon =
            when (peer.device) {
                PeerDevice.Mobile -> MiuixIcons.Phone
                PeerDevice.Desktop -> MiuixTaildroidIcons.Laptop
                PeerDevice.Server -> MiuixTaildroidIcons.ServerRack
            }
        Icon(icon, peer.os.takeIf(String::isNotBlank), Modifier.size(22.dp))
        Box(
            Modifier
                .align(Alignment.BottomEnd)
                .size(10.dp)
                .background(if (peer.online) Color(0xFF22A45D) else colors.onSurfaceVariantSummary, CircleShape)
                .border(2.dp, colors.surfaceContainer, CircleShape),
        )
    }
}
