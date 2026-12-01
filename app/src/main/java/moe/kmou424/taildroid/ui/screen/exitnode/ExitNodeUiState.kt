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
        val configuredId = active?.id?.takeIf(String::isNotBlank) ?: preferences?.exitNodeId?.takeIf(String::isNotBlank)
        val configuredIp = active?.ips?.firstOrNull()?.takeIf(String::isNotBlank) ?: preferences?.exitNodeIp?.takeIf(String::isNotBlank)
        val matchedCandidate =
            when {
                automatic || configuredId == "auto:any" -> -1
                configuredId != null -> candidates.indexOfFirst { it.id == configuredId }
                configuredIp != null -> candidates.indexOfFirst { configuredIp in it.ips.orEmpty() }
                else -> -1
            }
        val missingName =
            if (!automatic && configuredId != "auto:any" && matchedCandidate < 0 && (configuredId != null || configuredIp != null)) {
                configuredId?.let { id -> peers.firstOrNull { it.id == id }?.name }
                    ?: configuredIp?.let { ip -> peers.firstOrNull { ip in it.ips.orEmpty() }?.name }
                    ?: configuredIp
                    ?: configuredId
            } else {
                null
            }
        val labels =
            listOf(text(R.string.none), text(R.string.suggested)) +
                candidates.map { exitNodeLabel(it.name, it.online) } +
                listOfNotNull(missingName?.let { exitNodeLabel(it, online = false) })
        val index =
            when {
                automatic || configuredId == "auto:any" -> 1
                missingName != null -> labels.lastIndex
                matchedCandidate >= 0 -> matchedCandidate + 2
                else -> 0
            }
        val hasActiveSelection = index != 0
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
                        hasActiveSelection && preferences != null && !busy,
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
