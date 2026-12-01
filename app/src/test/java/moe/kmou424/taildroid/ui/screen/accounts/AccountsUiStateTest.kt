package moe.kmou424.taildroid.ui.screen.accounts

import moe.kmou424.taildroid.BusyAction
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.ui.component.SettingEntry
import moe.kmou424.taildroid.ui.text
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AccountsUiStateTest {
    @Test
    fun showsTheCurrentControlUrlAndPassesTheEditedValueToLogin() {
        val current = "https://headscale.example.com"
        val next = "https://next.example.com"
        val state = AccountsUiState(emptyList(), available = true, busy = false, controlUrl = current)
        var editing = false
        val logins = mutableListOf<String>()
        val actions = AccountsActions({}, {}, {}, { logins += it }, {}, editControlServer = { editing = true })
        val section = state.controlServer(actions)
        val link = section.entries.single() as SettingEntry.Link
        assertEquals(text(R.string.control_server_section), section.title)
        assertEquals(text(R.string.control_server), link.title)
        assertEquals(text(current), link.detail)
        assertTrue(link.enabled)
        link.click()
        assertTrue(editing)
        val request = state.controlServerRequest(actions)
        assertEquals(current, request.value)
        request.save(next)
        request.save("")
        assertEquals(listOf(next, ""), logins)
    }

    @Test
    fun unloadedPreferencesStayBlankAndKnownTailscaleControlUrlsShowTheDefault() {
        val actions = AccountsActions({}, {}, {}, {}, {})
        val state = AccountsUiState(null, available = true, busy = false)
        val unloaded = state.controlServer(actions).entries.single() as SettingEntry.Link
        assertNull(unloaded.detail)
        for (unavailable in listOf(state.copy(available = false), state.copy(busy = true))) {
            assertFalse((unavailable.controlServer(actions).entries.single() as SettingEntry.Link).enabled)
        }
        for (url in listOf("", "https://controlplane.tailscale.com", "https://login.tailscale.com", "HTTPS://Login.Tailscale.Com/")) {
            val loaded = state.copy(controlUrl = url)
            val default = loaded.controlServer(actions).entries.single() as SettingEntry.Link
            assertEquals(text(R.string.control_server_default), default.detail)
            assertEquals(url, loaded.controlServerRequest(actions).value)
        }
    }

    @Test
    fun addAccountSpinnerIsScopedToAddingAnAccount() {
        val state = AccountsUiState(emptyList(), available = true, busy = true)
        for (action in BusyAction.entries) {
            val busy = state.copy(busyAction = action)
            assertEquals(action == BusyAction.AddAccount, busy.addingAccount)
            assertFalse(busy.canManage)
            assertFalse(busy.loading)
        }
        assertFalse(state.copy(busy = false).addingAccount)
        assertTrue(state.copy(accounts = null).loading)
    }
}
