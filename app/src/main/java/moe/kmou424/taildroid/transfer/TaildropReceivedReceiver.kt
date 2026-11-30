package moe.kmou424.taildroid.transfer

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaScannerConnection
import android.os.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import moe.kmou424.taildroid.MainActivity
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.ui.theme.AppLanguage
import java.io.File
import java.io.IOException

class TaildropReceivedReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        if (intent.action != ACTION_TAILDROP_RECEIVED) return
        val path = runCatching { intent.getStringExtra("path") }.getOrNull() ?: return
        val result = goAsync()
        val app = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val file = validateTaildropPath(path) ?: return@launch
                MediaScannerConnection.scanFile(app, arrayOf(file.path), null, null)
                if (Build.VERSION.SDK_INT < 33 ||
                    app.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
                ) {
                    notifyArrival(AppLanguage.wrap(app), file)
                }
            } catch (_: SecurityException) {
                // Notification permission or storage access can be revoked during delivery.
            } finally {
                result.finish()
            }
        }
    }

    private fun notifyArrival(
        context: Context,
        file: File,
    ) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, context.getString(R.string.taildrop_received_channel), NotificationManager.IMPORTANCE_DEFAULT),
        )
        val open =
            PendingIntent.getActivity(
                context,
                0,
                Intent(context, MainActivity::class.java).addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP,
                ),
                PendingIntent.FLAG_IMMUTABLE,
            )
        val directory = context.getString(R.string.taildrop_saved_to, file.parent)
        val notification =
            Notification
                .Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_qs_taildroid)
                .setContentTitle(context.getString(R.string.taildrop_received_title, file.name))
                .setContentText(directory)
                .setStyle(Notification.BigTextStyle().bigText(directory))
                .setContentIntent(open)
                .setAutoCancel(true)
                .build()
        manager.notify(file.path, 0, notification)
    }

    private companion object {
        const val ACTION_TAILDROP_RECEIVED = "moe.kmou424.taildroid.ACTION_TAILDROP_RECEIVED"
        const val CHANNEL = "taildrop_received"
    }
}

internal fun validateTaildropPath(
    path: String,
    storageRoot: String = "/storage/emulated/0",
): File? {
    val normalized = if (path.startsWith("/sdcard/")) "$storageRoot/${path.removePrefix("/sdcard/")}" else path
    if (!normalized.startsWith("$storageRoot/")) return null
    val name = normalized.substringAfterLast('/')
    if (name.isEmpty() || name == "." || name == ".." || name.endsWith(".partial") || name.endsWith(".deleted")) return null

    val file = File(normalized)
    return try {
        val canonical = file.canonicalFile
        canonical.takeIf { it.path.startsWith("$storageRoot/") && it.path == file.absolutePath && it.isFile }
    } catch (_: IOException) {
        null
    } catch (_: SecurityException) {
        null
    }
}
