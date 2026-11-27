package moe.kmou424.taildroid.ui.screen.peers

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.core.Peer
import moe.kmou424.taildroid.ui.component.miuix.MiuixPageScaffold
import moe.kmou424.taildroid.ui.component.miuix.MiuixSegments
import moe.kmou424.taildroid.ui.component.miuix.MiuixSettingGroup
import moe.kmou424.taildroid.ui.component.statustag.StatusTagMiuix
import moe.kmou424.taildroid.ui.pathStatus
import moe.kmou424.taildroid.ui.resolve
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.InputField
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.CloudFill
import top.yukonga.miuix.kmp.icon.extended.Phone
import top.yukonga.miuix.kmp.icon.extended.ScreenMirroring
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.basic.SearchBar as SuperSearchBar

@Composable
fun PeersMiuix(
    state: PeersUiState,
    actions: PeersActions,
) {
    val peers = state.shown
    MiuixPageScaffold(stringResource(R.string.peers), refreshing = state.refreshing, refresh = actions.refresh) {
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
            ) {}
        }
        item {
            MiuixSegments(PeerFilter.entries.map { stringResource(it.label) }, state.filter.ordinal) {
                actions.filter(PeerFilter.entries[it])
            }
        }
        if (peers.isEmpty()) {
            item { Text(stringResource(R.string.empty)) }
        }
        items(peers, key = { it.id }) { peer ->
            MiuixSettingGroup {
                val path = peer.pathStatus()
                ArrowPreference(
                    peer.name,
                    summary =
                        listOfNotNull(
                            peer.target,
                            stringResource(R.string.exit_node).takeIf { peer.exitNodeOption },
                            stringResource(R.string.subnets).takeIf { !peer.primaryRoutes.isNullOrEmpty() },
                        ).joinToString(" · "),
                    startAction = { PeerIconMiuix(peer) },
                    endActions = {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) { StatusTagMiuix(path.label.resolve(), path.tone) }
                    },
                    onClick = { actions.open(peer) },
                )
            }
        }
    }
}

@Composable
private fun PeerIconMiuix(peer: Peer) {
    val colors = MiuixTheme.colorScheme
    Box(Modifier.size(40.dp).background(colors.surfaceContainer, CircleShape), contentAlignment = Alignment.Center) {
        val icon =
            when (peer.device) {
                PeerDevice.Mobile -> MiuixIcons.Phone
                PeerDevice.Desktop -> MiuixIcons.ScreenMirroring
                PeerDevice.Server -> MiuixIcons.CloudFill
            }
        Icon(icon, peer.os.takeIf(String::isNotBlank), Modifier.size(22.dp))
        Box(
            Modifier
                .align(Alignment.BottomEnd)
                .size(10.dp)
                .background(if (peer.online) Color(0xFF22A45D) else colors.onSurfaceVariantSummary, CircleShape)
                .border(2.dp, colors.surface, CircleShape),
        )
    }
}
