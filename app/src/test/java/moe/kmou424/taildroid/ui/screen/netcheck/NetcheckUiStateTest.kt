package moe.kmou424.taildroid.ui.screen.netcheck

import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.core.Netcheck
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NetcheckUiStateTest {
    @Test
    fun reportsRunningUnavailableEmptyAndLoadedStates() {
        assertEquals(
            R.string.netcheck_running to R.string.netcheck_running_hint,
            NetcheckUiState(report = null, busy = true, available = true).emptyState,
        )
        assertEquals(
            R.string.netcheck_unavailable to R.string.netcheck_unavailable_hint,
            NetcheckUiState(report = null, busy = false, available = false).emptyState,
        )
        assertEquals(
            R.string.netcheck_empty to R.string.netcheck_empty_hint,
            NetcheckUiState(report = null, busy = false, available = true).emptyState,
        )
        assertNull(
            NetcheckUiState(
                report = Netcheck(udp = true, ipv4 = true, ipv6 = false, preferredDerp = 12),
                busy = false,
                available = true,
            ).emptyState,
        )
    }
}
