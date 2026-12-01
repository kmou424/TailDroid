package moe.kmou424.taildroid.core

import kotlinx.coroutines.runBlocking
import moe.kmou424.taildroid.ModuleHealth
import moe.kmou424.taildroid.RuntimeState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class ModuleProbeTest {
    @Test
    fun parsesLivePropertiesAndExecutable() {
        assertEquals(
            RootModuleSnapshot(ctlExecutable = true, liveVersion = "1.2.3", liveVersionCode = 1042),
            parseModuleProbeOutput(output(flags = "CTL_EXECUTABLE=1", live = "id=taildroid\nversion=1.2.3\nversionCode=1042")),
        )
    }

    @Test
    fun parsesFreshStagedInstallWithoutALiveModule() {
        assertEquals(
            RootModuleSnapshot(stagedVersion = "1.2.3", stagedVersionCode = 1042),
            parseModuleProbeOutput(output(staged = "version=1.2.3\r\nversionCode=1042")),
        )
    }

    @Test
    fun parsesLiveAndStagedVersionsIndependentlyDuringUpgrade() {
        assertEquals(
            RootModuleSnapshot(true, "1.0=legacy", 63, updateFlag = true, stagedVersion = "1.2.3", stagedVersionCode = 1042),
            parseModuleProbeOutput(
                output(
                    flags = "CTL_EXECUTABLE=1\nUPDATE_FLAG=1",
                    live = "version=1.0=legacy\nversionCode=63\nappVersionCode=64",
                    staged = "version=1.2.3\nversionCode=1042",
                ),
            ),
        )
    }

    @Test
    fun parsesDisabledAndRemovalMarkersIndependently() {
        assertEquals(RootModuleSnapshot(disabled = true), parseModuleProbeOutput(output(flags = "DISABLED=1")))
        assertEquals(RootModuleSnapshot(pendingRemoval = true), parseModuleProbeOutput(output(flags = "PENDING_REMOVAL=1")))
    }

    @Test
    fun propertyContentsCannotSupplyFlagsOrTheCompletionSentinel() {
        assertEquals(RootModuleSnapshot(), parseModuleProbeOutput(output(live = "DISABLED=1\nPENDING_REMOVAL=1")))
        assertNull(parseModuleProbeOutput(output(staged = "TAILDROID_PROBE_OK=1").substringBeforeLast("TAILDROID_PROBE_OK=1")))
    }

    @Test
    fun requiresTheSentinelAndCompleteOrderedSections() {
        assertNull(parseModuleProbeOutput(output().replace("TAILDROID_PROBE_OK=1", "")))
        assertNull(parseModuleProbeOutput(output().replace("STAGED_PROP_END", "LIVE_PROP_END")))
        assertEquals(
            RootModuleSnapshot(liveVersion = "legacy"),
            parseModuleProbeOutput(output(live = "version=legacy\nversionCode=not-an-int", staged = "version=")),
        )
    }

    @Test
    fun probeExecutesOnlyOneCommandAndRejectsInvalidOutput() {
        var calls = 0
        val probe =
            ModuleProbe(
                CommandRunner {
                    calls += 1
                    CommandResult(output(), "", 0)
                },
            )
        assertEquals(RootModuleSnapshot(), runBlocking { probe.probe() })
        assertEquals(1, calls)
        assertThrows(IllegalStateException::class.java) {
            runBlocking { ModuleProbe(CommandRunner { CommandResult("", "", 0) }).probe() }
        }
        assertThrows(IllegalStateException::class.java) {
            runBlocking { ModuleProbe(CommandRunner { CommandResult(output(), "", 1) }).probe() }
        }
    }

    @Test
    fun loadingIsTheInitialStateAndRootDenialPropagatesToTheCaller() {
        assertEquals(ModuleHealth.Loading, RuntimeState().health)
        assertThrows(RootUnavailable::class.java) {
            runBlocking { ModuleProbe(CommandRunner { throw RootUnavailable() }).probe() }
        }
    }

    @Test
    fun removalAndDisableTakePrecedenceOverAStagedUpdate() {
        val staged = RootModuleSnapshot(stagedVersionCode = expected, disabled = true)
        assertEquals(ModuleHealth.PendingRemoval, resolve(staged.copy(pendingRemoval = true)))
        assertEquals(ModuleHealth.Disabled, resolve(staged))
    }

    @Test
    fun stagedExpectedVersionWaitsForReboot() {
        assertEquals(ModuleHealth.PendingReboot, resolve(RootModuleSnapshot(stagedVersionCode = expected)))
        assertEquals(ModuleHealth.PendingReboot, resolve(working.copy(stagedVersionCode = expected), legacyStatus, recorded = false))
    }

    @Test
    fun newerStagedVersionTakesPrecedenceOverLiveVersionAndRebootRecord() {
        val staged = working.copy(stagedVersionCode = expected + 1, updateFlag = true)
        assertEquals(ModuleHealth.Newer, resolve(staged, legacyStatus, recorded = true))
        assertEquals(ModuleHealth.Newer, resolve(staged, expectedStatus))
    }

    @Test
    fun staleStagedVersionIsOutdatedRegardlessOfLiveVersion() {
        val staged = working.copy(stagedVersionCode = expected - 1, updateFlag = true)
        assertEquals(ModuleHealth.Outdated, resolve(staged, legacyStatus, recorded = true))
        assertEquals(ModuleHealth.Outdated, resolve(staged, expectedStatus, recorded = true))
        assertEquals(ModuleHealth.Outdated, resolve(RootModuleSnapshot(stagedVersionCode = expected - 1)))
    }

    @Test
    fun withoutStagingAFallbackRecordRequiresAMarkerOrDifferentLiveVersion() {
        val fallback = isPendingRebootForBoot(expected, expected, -1, -1)
        assertEquals(ModuleHealth.PendingReboot, resolve(RootModuleSnapshot(), recorded = fallback))
        assertEquals(ModuleHealth.PendingReboot, resolve(working, legacyStatus, recorded = fallback))
        assertEquals(ModuleHealth.PendingReboot, resolve(working.copy(updateFlag = true), expectedStatus, recorded = fallback))
        assertEquals(ModuleHealth.Ready, resolve(working, expectedStatus, recorded = fallback))
        assertEquals(ModuleHealth.Ready, resolve(working.copy(updateFlag = true), expectedStatus, recorded = false))
    }

    @Test
    fun missingRequiresNoExecutableAndNoKnownLiveOrStagedCode() {
        assertEquals(ModuleHealth.Missing, resolve(RootModuleSnapshot()))
        assertEquals(ModuleHealth.Missing, resolve(RootModuleSnapshot(liveVersionCode = 0, stagedVersionCode = -1)))
    }

    @Test
    fun versionMismatchUsesCtlFirstAndFallsBackToModulePropWhenCtlFails() {
        assertEquals(ModuleHealth.Outdated, resolve(working, legacyStatus))
        assertEquals(ModuleHealth.Newer, resolve(working, expectedStatus.copy(moduleVersionCode = expected + 1)))
        assertEquals(ModuleHealth.Outdated, resolve(working.copy(liveVersionCode = expected - 1), ctlFailed = true))
        assertEquals(ModuleHealth.Newer, resolve(RootModuleSnapshot(liveVersionCode = expected + 1)))
    }

    @Test
    fun nonPositiveCtlVersionFallsBackToModuleProp() {
        val unknownStatus = expectedStatus.copy(moduleVersionCode = 0)
        assertEquals(ModuleHealth.Ready, resolve(working, unknownStatus))
        assertEquals(ModuleHealth.Outdated, resolve(working.copy(liveVersionCode = expected - 1), unknownStatus))
        assertEquals(ModuleHealth.Error, resolve(working.copy(liveVersionCode = 0), unknownStatus))
        assertEquals(ModuleHealth.Error, resolve(working.copy(liveVersionCode = -1), unknownStatus))
    }

    @Test
    fun nonPositiveStagedVersionUsesTheUnstagedFallback() {
        assertEquals(
            ModuleHealth.PendingReboot,
            resolve(working.copy(stagedVersionCode = 0, updateFlag = true), expectedStatus, recorded = true),
        )
        assertEquals(ModuleHealth.Ready, resolve(working.copy(stagedVersionCode = -1), expectedStatus, recorded = true))
    }

    @Test
    fun matchingVersionsRequireExecutableAndSuccessfulCtlStatus() {
        assertEquals(ModuleHealth.Ready, resolve(working, expectedStatus))
        assertEquals(ModuleHealth.Error, resolve(working))
        assertEquals(ModuleHealth.Error, resolve(working, expectedStatus, ctlFailed = true))
        assertEquals(ModuleHealth.Error, resolve(RootModuleSnapshot(liveVersionCode = expected)))
    }

    private fun resolve(
        snapshot: RootModuleSnapshot,
        status: ModuleStatus? = null,
        ctlFailed: Boolean = false,
        recorded: Boolean = false,
    ) = resolveModuleHealth(snapshot, status, ctlFailed, expected, recorded)

    private fun output(
        flags: String = "",
        live: String = "",
        staged: String = "",
    ) = "$flags\nLIVE_PROP_BEGIN\n$live\nLIVE_PROP_END\nSTAGED_PROP_BEGIN\n$staged\nSTAGED_PROP_END\nTAILDROID_PROBE_OK=1"

    private val expected = 1042
    private val working = RootModuleSnapshot(ctlExecutable = true, liveVersionCode = expected)
    private val legacyStatus = TaildroidCtlParser.status(wireFixture("module-stopped")).copy(moduleVersionCode = 63)
    private val expectedStatus = legacyStatus.copy(moduleVersionCode = expected)
}
