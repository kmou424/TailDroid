package moe.kmou424.taildroid.ui.screen.exitnode

import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.core.ExitNode
import moe.kmou424.taildroid.core.Peer
import moe.kmou424.taildroid.core.TailscalePreferences
import moe.kmou424.taildroid.ui.UiText
import moe.kmou424.taildroid.ui.component.SettingEntry
import moe.kmou424.taildroid.ui.text
import org.junit.Assert.assertEquals
import org.junit.Test

class ExitNodeUiStateTest {
    private val peer = Peer(id = "peer-id", hostName = "gateway", ips = listOf("100.64.0.1"), exitNodeOption = true)
    private val active = ExitNode(peer.id)
    private val state = ExitNodeUiState(listOf(peer), active, TailscalePreferences(), busy = false)

    @Test
    fun suggestedTakesPrecedenceOverTheActivePeerAndWorksWithoutOne() {
        val suggested = state.copy(preferences = TailscalePreferences(autoExitNode = "any"))
        assertEquals(text(R.string.suggested), selected(suggested))
        assertEquals(text(R.string.suggested), selected(suggested.copy(active = null)))
    }

    @Test
    fun manualAndUnsetPreferencesNeverSelectSuggested() {
        assertEquals(text(peer.name), selected(state))
        assertEquals(text(R.string.none), selected(state.copy(active = null)))
        assertEquals(text(R.string.none), selected(state.copy(active = ExitNode("unlisted"))))
    }

    private fun selected(state: ExitNodeUiState): UiText {
        val section = state.sections(ExitNodeActions({}, {})).single()
        val choice = section.entries.first() as SettingEntry.Choice
        return choice.labels[choice.selected]
    }
}
