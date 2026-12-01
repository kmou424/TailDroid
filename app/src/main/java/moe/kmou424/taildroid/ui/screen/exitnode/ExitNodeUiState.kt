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
    private val candidates = peers.filter { !it.isSelf && it.exitNodeOption && it.target != null }
    internal val hasCandidates get() = candidates.isNotEmpty()

    fun sections(actions: ExitNodeActions): List<SettingSection> {
        val automatic = preferences?.autoExitNode?.isNotBlank() == true
        val missing = active?.takeUnless { automatic || it.id == "auto:any" || candidates.any { peer -> peer.id == it.id } }
        val missingName = missing?.let { node -> peers.firstOrNull { it.id == node.id }?.name ?: node.ips?.firstOrNull() ?: node.id }
        val labels =
            listOf(text(R.string.none), text(R.string.suggested)) +
                candidates.map { exitNodeLabel(it.name, it.online) } +
                listOfNotNull(missingName?.let { exitNodeLabel(it, online = false) })
        val index =
            when {
                automatic || active?.id == "auto:any" -> 1
                missing != null -> labels.lastIndex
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
                                    else -> candidates.getOrNull(selected - 2)?.target
                                }
                            if (node != null) actions.set(TailscaleOptions(exitNode = node))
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

private fun exitNodeLabel(
    name: String,
    online: Boolean,
) = if (online) text(name) else text(R.string.exit_node_offline, name)

data class ExitNodeActions(
    val back: () -> Unit,
    val set: (TailscaleOptions) -> Unit,
)
