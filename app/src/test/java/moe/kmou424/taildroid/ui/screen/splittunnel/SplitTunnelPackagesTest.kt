package moe.kmou424.taildroid.ui.screen.splittunnel

import org.junit.Assert.assertEquals
import org.junit.Test

class SplitTunnelPackagesTest {
    private val alpha = InstalledApp("com.example.alpha", "alpha", 10001, false)
    private val beta = InstalledApp("org.example.Beta", "Beta", 10002, false)
    private val system = InstalledApp("org.example.system", "Android", 10003, true)
    private val apps = listOf(beta, system, alpha)

    @Test
    fun packageListsUseExactCaseAndDeterministicCommaSeparatedOrder() {
        val parsed =
            parseSplitPackages(" com.example.alpha, org.example.Beta, com.example.alpha, A_b.0, invalid, 0bad.name, x..y, com.例,")
        assertEquals(setOf("com.example.alpha", "org.example.Beta", "A_b.0"), parsed)
        assertEquals("A_b.0,com.example.alpha,org.example.Beta", formatSplitPackages(parsed + listOf("bad;name", "", "A_b.0")))
        assertEquals("", formatSplitPackages(emptySet()))
        assertEquals(emptySet<String>(), parseSplitPackages(""))
    }

    @Test
    fun selectedAppsComeFirstAndEachGroupSortsByCaseInsensitiveLabel() {
        assertEquals(listOf(alpha, beta, system), sortInstalledApps(apps, setOf(beta.packageName, alpha.packageName)))
        val selected = setOf(beta.packageName, alpha.packageName.uppercase(), alpha.label)
        assertEquals(listOf(beta, alpha, system), sortInstalledApps(apps, selected))
        assertEquals(listOf(alpha, system, beta), sortInstalledApps(apps, emptySet()))
    }

    @Test
    fun searchMatchesNamesOrPackagesAndRespectsSystemFilter() {
        assertEquals(listOf(alpha), filterInstalledApps(apps, " ALPHA ", showSystem = false))
        assertEquals(listOf(beta), filterInstalledApps(apps, "org.example", showSystem = false))
        assertEquals(listOf(beta, system), filterInstalledApps(apps, "org.example", showSystem = true))
    }
}
