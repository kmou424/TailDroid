package moe.kmou424.taildroid.ui.screen.peers

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.ui.component.miuix.MiuixPageScaffold
import moe.kmou424.taildroid.ui.component.statustag.StatusTag
import moe.kmou424.taildroid.ui.pathStatus
import moe.kmou424.taildroid.ui.resolve
import moe.kmou424.taildroid.ui.theme.TaildroidDesignTokens
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.InputField
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.basic.SearchBar as SuperSearchBar

@Composable
fun PeersMiuix(
    state: PeersUiState,
    actions: PeersActions,
) {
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
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                PeerFilter.entries.forEach { filter ->
                    TextButton(
                        stringResource(filter.label),
                        { actions.filter(filter) },
                        minHeight = TaildroidDesignTokens.TouchTarget,
                        colors =
                            if (filter ==
                                state.filter
                            ) {
                                ButtonDefaults.textButtonColorsPrimary()
                            } else {
                                ButtonDefaults.textButtonColors()
                            },
                    )
                }
            }
        }
        if (state.shown.isEmpty()) item { Text(stringResource(R.string.empty)) }
        items(state.shown) { peer ->
            val path = peer.pathStatus()
            Card(Modifier.fillMaxWidth(), onClick = { actions.open(peer) }, showIndication = true) {
                Text(peer.name, style = MiuixTheme.textStyles.headline2)
                Text(peer.os, style = MiuixTheme.textStyles.body2)
                peer.target?.let { Text(it, style = MiuixTheme.textStyles.body2.merge(TaildroidDesignTokens.Numerals)) }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    StatusTag(path.label.resolve(), path.tone)
                    if (peer.exitNodeOption) Text(stringResource(R.string.exit_node))
                    if (!peer.primaryRoutes.isNullOrEmpty()) Text(stringResource(R.string.subnets))
                }
            }
        }
    }
}
