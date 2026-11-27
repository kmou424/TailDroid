package moe.kmou424.taildroid.ui.screen.exitnode

import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.core.ExitNode
import moe.kmou424.taildroid.core.Peer
import moe.kmou424.taildroid.core.TailscaleOptions
import moe.kmou424.taildroid.core.TailscalePreferences
import moe.kmou424.taildroid.ui.component.SettingEntry
import moe.kmou424.taildroid.ui.component.SettingSection
import moe.kmou424.taildroid.ui.text

data class ExitNodeUiState(
    val peers: List<Peer>,
    val active: ExitNode?,
    val preferences: TailscalePreferences?,
    val busy: Boolean,
) {
    private val candidates = peers.filter { it.exitNodeOption && it.target != null }
    internal val hasCandidates get() = candidates.isNotEmpty()

    fun sections(actions: ExitNodeActions): List<SettingSection> {
        val labels = listOf(text(R.string.none), text(R.string.suggested)) + candidates.map { text(it.name) }
        val index =
            when {
                preferences?.autoExitNode?.isNotBlank() == true -> 1
                active != null -> candidates.indexOfFirst { it.id == active.id }.takeIf { it >= 0 }?.plus(2) ?: 0
                else -> 0
            }
        val rows =
            buildList {
                add(
                    SettingEntry.Choice(text(R.string.exit_node), labels, index) { selected ->
                        if (preferences != null && !busy) {
                            val node =
                                when (selected) {
                                    0 -> ""
                                    1 -> "auto:any"
                                    else -> candidates[selected - 2].target.orEmpty()
                                }
                            actions.set(TailscaleOptions(exitNode = node))
                        }
                    },
                )
                add(
                    SettingEntry.Toggle(
                        text(R.string.allow_lan),
                        preferences?.allowLanAccess == true,
                        active != null && preferences != null && !busy,
                    ) {
                        actions.set(TailscaleOptions(allowLanAccess = it))
                    },
                )
            }
        return listOf(SettingSection(null, rows))
    }
}

data class ExitNodeActions(
    val back: () -> Unit,
    val set: (TailscaleOptions) -> Unit,
)
