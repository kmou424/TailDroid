package moe.kmou424.taildroid.core

import android.content.Context
import android.provider.Settings

class PendingRebootStore(
    private val context: Context,
) {
    private val prefs = context.getSharedPreferences("taildroid_module_state", Context.MODE_PRIVATE)

    fun isPendingReboot(expectedModuleVersionCode: Int): Boolean {
        if (!prefs.contains(VERSION_KEY)) return false
        val pending =
            isPendingRebootForBoot(
                prefs.getInt(VERSION_KEY, -1),
                expectedModuleVersionCode,
                prefs.getInt(BOOT_COUNT_KEY, -1),
                bootCount(),
            )
        if (!pending) clear()
        return pending
    }

    fun markPendingReboot(moduleVersionCode: Int) {
        prefs
            .edit()
            .putInt(VERSION_KEY, moduleVersionCode)
            .putInt(BOOT_COUNT_KEY, bootCount())
            .apply()
    }

    fun clear() {
        if (!prefs.contains(VERSION_KEY) && !prefs.contains(BOOT_COUNT_KEY)) return
        prefs
            .edit()
            .remove(VERSION_KEY)
            .remove(BOOT_COUNT_KEY)
            .apply()
    }

    private fun bootCount(): Int =
        try {
            Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1)
        } catch (_: SecurityException) {
            -1
        }

    private companion object {
        const val VERSION_KEY = "pending_reboot_module_version"
        const val BOOT_COUNT_KEY = "pending_reboot_boot_count"
    }
}

internal fun isPendingRebootForBoot(
    storedVersion: Int,
    expectedVersion: Int,
    storedBootCount: Int,
    currentBootCount: Int,
): Boolean =
    storedVersion == expectedVersion &&
        (storedBootCount < 0 || currentBootCount < 0 || storedBootCount == currentBootCount)
