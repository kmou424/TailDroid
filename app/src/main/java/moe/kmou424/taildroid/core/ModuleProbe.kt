package moe.kmou424.taildroid.core

import moe.kmou424.taildroid.ModuleHealth

data class RootModuleSnapshot(
    val ctlExecutable: Boolean = false,
    val liveVersion: String? = null,
    val liveVersionCode: Int? = null,
    val disabled: Boolean = false,
    val pendingRemoval: Boolean = false,
    val updateFlag: Boolean = false,
    val stagedVersion: String? = null,
    val stagedVersionCode: Int? = null,
)

class ModuleProbe(
    private val runner: CommandRunner,
) {
    suspend fun probe(): RootModuleSnapshot {
        val result = runner.execute(ShellEscaper.command("/system/bin/timeout", "5", "/system/bin/sh", "-c", PROBE_SCRIPT))
        check(result.code == 0) { "Root module probe failed (${result.code})" }
        return checkNotNull(parseModuleProbeOutput(result.output)) { "Invalid Root module probe output" }
    }
}

private const val PROBE_SCRIPT = """
    live=/data/adb/modules/taildroid
    staged=/data/adb/modules_update/taildroid
    print_prop() {
        printf '%s_PROP_BEGIN\n' "${'$'}1"
        if [ -f "${'$'}2" ]; then
            [ "${'$'}(/system/bin/wc -c < "${'$'}2")" -le 8192 ] || exit 1
            /system/bin/cat "${'$'}2" || exit 1
        fi
        printf '\n%s_PROP_END\n' "${'$'}1"
    }
    [ ! -x '$CTL_BIN' ] || printf 'CTL_EXECUTABLE=1\n'
    [ ! -e "${'$'}live/disable" ] || printf 'DISABLED=1\n'
    [ ! -e "${'$'}live/remove" ] || printf 'PENDING_REMOVAL=1\n'
    [ ! -e "${'$'}live/update" ] || printf 'UPDATE_FLAG=1\n'
    print_prop LIVE "${'$'}live/module.prop"
    print_prop STAGED "${'$'}staged/module.prop"
    printf 'TAILDROID_PROBE_OK=1\n'
"""

internal fun parseModuleProbeOutput(stdout: String): RootModuleSnapshot? {
    val lines = stdout.lines().map(String::trim)
    val liveBegin = lines.indexOf("LIVE_PROP_BEGIN")
    val liveEnd = lines.indexOf("LIVE_PROP_END")
    val stagedBegin = lines.indexOf("STAGED_PROP_BEGIN")
    val stagedEnd = lines.indexOf("STAGED_PROP_END")
    if (liveBegin < 0 || liveEnd <= liveBegin || stagedBegin <= liveEnd || stagedEnd <= stagedBegin) return null
    val flags = lines.take(liveBegin) + lines.subList(liveEnd + 1, stagedBegin) + lines.drop(stagedEnd + 1)
    if ("TAILDROID_PROBE_OK=1" !in flags) return null

    fun property(
        section: List<String>,
        name: String,
    ): String? =
        section
            .firstOrNull { it.startsWith("$name=") }
            ?.substringAfter('=')
            ?.trim()
            ?.takeIf(String::isNotEmpty)

    val live = lines.subList(liveBegin + 1, liveEnd)
    val staged = lines.subList(stagedBegin + 1, stagedEnd)
    return RootModuleSnapshot(
        ctlExecutable = "CTL_EXECUTABLE=1" in flags,
        liveVersion = property(live, "version"),
        liveVersionCode = property(live, "versionCode")?.toIntOrNull(),
        disabled = "DISABLED=1" in flags,
        pendingRemoval = "PENDING_REMOVAL=1" in flags,
        updateFlag = "UPDATE_FLAG=1" in flags,
        stagedVersion = property(staged, "version"),
        stagedVersionCode = property(staged, "versionCode")?.toIntOrNull(),
    )
}

internal fun resolveModuleHealth(
    snapshot: RootModuleSnapshot,
    ctlStatus: ModuleStatus?,
    ctlFailed: Boolean,
    expectedModuleVersionCode: Int,
    pendingRebootRecorded: Boolean,
): ModuleHealth {
    val liveCode = ctlStatus?.moduleVersionCode?.takeIf { it > 0 } ?: snapshot.liveVersionCode?.takeIf { it > 0 }
    val stagedCode = snapshot.stagedVersionCode?.takeIf { it > 0 }
    return when {
        snapshot.pendingRemoval -> ModuleHealth.PendingRemoval
        snapshot.disabled -> ModuleHealth.Disabled
        stagedCode == expectedModuleVersionCode -> ModuleHealth.PendingReboot
        stagedCode != null && stagedCode > expectedModuleVersionCode -> ModuleHealth.Newer
        stagedCode != null && stagedCode < expectedModuleVersionCode -> ModuleHealth.Outdated
        stagedCode == null && pendingRebootRecorded && (snapshot.updateFlag || liveCode != expectedModuleVersionCode) ->
            ModuleHealth.PendingReboot
        !snapshot.ctlExecutable && liveCode == null && stagedCode == null -> ModuleHealth.Missing
        liveCode != null && liveCode < expectedModuleVersionCode -> ModuleHealth.Outdated
        liveCode != null && liveCode > expectedModuleVersionCode -> ModuleHealth.Newer
        !snapshot.ctlExecutable || ctlFailed || ctlStatus == null || liveCode == null -> ModuleHealth.Error
        else -> ModuleHealth.Ready
    }
}
