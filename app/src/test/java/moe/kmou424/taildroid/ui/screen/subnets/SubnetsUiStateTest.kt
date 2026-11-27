package moe.kmou424.taildroid.ui.screen.subnets

import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.core.TailscalePreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SubnetsUiStateTest {
    @Test
    fun missingPreferencesHaveLoadingOrUnavailableGuidance() {
        assertEquals(
            R.string.loading to R.string.subnet_routes_loading_hint,
            SubnetsUiState(prefs = null, busy = true).emptyState,
        )
        assertEquals(
            R.string.unavailable to R.string.subnet_routes_unavailable_hint,
            SubnetsUiState(prefs = null, busy = false).emptyState,
        )
    }

    @Test
    fun onlyLoadedPreferencesWithoutSubnetRoutesShowTheAddRouteHint() {
        val prefs = TailscalePreferences(advertiseRoutes = listOf("0.0.0.0/0", "::/0"))
        assertEquals(R.string.empty_subnets to R.string.empty_subnets_hint, SubnetsUiState(prefs, busy = false).emptyState)
        assertNull(SubnetsUiState(prefs.copy(advertiseRoutes = listOf("192.0.2.0/24")), busy = false).emptyState)
    }
}
