package moe.kmou424.taildroid.core

import android.Manifest
import android.app.Activity
import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings

internal fun Context.hasNotificationPermission(): Boolean =
    (Build.VERSION.SDK_INT < 33 || checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) &&
        getSystemService(NotificationManager::class.java)?.areNotificationsEnabled() != false

internal fun Context.openNotificationSettings() {
    fun launch(intent: Intent) {
        if (this !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        startActivity(intent)
    }

    try {
        launch(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
    } catch (_: ActivityNotFoundException) {
        launch(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
    }
}

internal fun Context.markInitialNotificationPrompt(): Boolean {
    val prefs = getSharedPreferences("taildroid_module_state", Context.MODE_PRIVATE)
    if (prefs.getBoolean(NOTIFICATION_PROMPT_REQUESTED, false)) return false
    prefs.edit().putBoolean(NOTIFICATION_PROMPT_REQUESTED, true).apply()
    return true
}

private const val NOTIFICATION_PROMPT_REQUESTED = "notification_prompt_requested"
