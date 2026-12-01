package moe.kmou424.taildroid.ui.screen.about

import moe.kmou424.taildroid.BuildConfig
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.RuntimeState
import moe.kmou424.taildroid.core.ModuleConfig
import moe.kmou424.taildroid.core.ModuleStatus
import moe.kmou424.taildroid.core.RootModuleSnapshot
import moe.kmou424.taildroid.ui.component.SettingEntry
import moe.kmou424.taildroid.ui.text
import org.junit.Assert.assertEquals
import org.junit.Test

class AboutUiStateTest {
    @Test
    fun displaysIndependentAppInstalledBundledAndDaemonVersions() {
        val app = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"
        val bundled = "${BuildConfig.MODULE_VERSION_NAME} (${BuildConfig.MODULE_VERSION_CODE})"
        val status = ModuleStatus("loaded", 1001, true, 42, "running", true, "1.104.7", "off", ModuleConfig())
        val about = AboutUiState(RuntimeState(module = status, moduleProbe = probe))
        assertEquals("v$app", about.heroVersion)
        assertEquals(
            listOf(
                SettingEntry.Value(text(R.string.app_version), text(app)),
                SettingEntry.Value(text(R.string.module_version), text("loaded (1001)")),
                SettingEntry.Value(text(R.string.bundled_module_version), text(bundled)),
                SettingEntry.Value(text(R.string.tailscale_version), text("1.104.7")),
            ),
            about.versions(),
        )
    }

    @Test
    fun fallsBackToProbedLiveThenStagedThenUnavailable() {
        val live = AboutUiState(RuntimeState(moduleProbe = probe))
        val staged = AboutUiState(RuntimeState(moduleProbe = probe.copy(liveVersion = null, liveVersionCode = null)))
        val absent = AboutUiState(RuntimeState())
        assertEquals(text("live (1000)"), live.versions().first { it.title == text(R.string.module_version) }.detail)
        assertEquals(text("staged (1002)"), staged.versions().first { it.title == text(R.string.module_version) }.detail)
        assertEquals(text(R.string.unavailable), absent.versions().first { it.title == text(R.string.module_version) }.detail)
        assertEquals(text(R.string.unavailable), staged.versions().first { it.title == text(R.string.tailscale_version) }.detail)
    }

    private fun AboutUiState.versions() = sections(AboutActions({}) {}).first().entries.filterIsInstance<SettingEntry.Value>()

    private val probe =
        RootModuleSnapshot(liveVersion = "live", liveVersionCode = 1000, stagedVersion = "staged", stagedVersionCode = 1002)
}
