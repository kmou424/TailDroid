package moe.kmou424.taildroid.ui.screen.networkaccess

import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.RuntimeState
import moe.kmou424.taildroid.core.TailscaleOptions
import moe.kmou424.taildroid.core.TailscalePreferences
import moe.kmou424.taildroid.ui.component.SettingEntry
import moe.kmou424.taildroid.ui.text
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NetworkAccessUiStateTest {
    @Test
    fun inboundAccessContainsOnlyLiveSshAndShieldsToggles() {
        val calls = mutableListOf<TailscaleOptions>()
        val actions = NetworkAccessActions({}, options = { calls += it })
        val state = NetworkAccessUiState(RuntimeState(preferences = TailscalePreferences(ssh = true)))
        val section = state.inboundAccess(actions)
        assertEquals(text(R.string.inbound_access), section.title)
        val toggles = section.entries.map { it as SettingEntry.Toggle }
        assertEquals(listOf(text(R.string.ssh), text(R.string.shields_up)), toggles.map { it.title })
        assertTrue(toggles.all { it.enabled && it.summary == null })
        assertTrue(toggles[0].checked)
        assertFalse(toggles[1].checked)
        toggles[0].change(false)
        toggles[1].change(true)
        assertEquals(listOf(TailscaleOptions(ssh = false), TailscaleOptions(shieldsUp = true)), calls)
    }

    @Test
    fun togglesAreDisabledWhilePreferencesAreUnavailableOrAnActionRuns() {
        val actions = NetworkAccessActions({}, {})
        for (runtime in listOf(RuntimeState(), RuntimeState(preferences = TailscalePreferences(), busy = true))) {
            val toggles = NetworkAccessUiState(runtime).inboundAccess(actions).entries.map { it as SettingEntry.Toggle }
            assertTrue(toggles.none { it.enabled })
        }
    }
}
