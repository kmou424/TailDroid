package moe.kmou424.taildroid.transfer

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.MediaScannerConnection
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import moe.kmou424.taildroid.MainActivity
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.core.hasNotificationPermission
import moe.kmou424.taildroid.ui.theme.AppLanguage
import java.io.File
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume

internal object TaildropArrivalEvents {
    private val _arrivals = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val arrivals = _arrivals.asSharedFlow()

    fun notify(path: String) {
        _arrivals.tryEmit(path)
    }
}

class TaildropReceivedReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        if (intent.action != ACTION_TAILDROP_RECEIVED) return
        val path = runCatching { intent.getStringExtra(EXTRA_TAILDROP_PATH) }.getOrNull() ?: return
        val result = goAsync()
        val app = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val file = validateTaildropPath(path) ?: return@launch
                withTimeoutOrNull(3_000L) {
                    suspendCancellableCoroutine<Unit> { cont ->
                        val resumed = AtomicBoolean(false)
                        MediaScannerConnection.scanFile(app, arrayOf(file.path), null) { _, _ ->
                            if (resumed.compareAndSet(false, true) && cont.isActive) cont.resume(Unit)
                        }
                    }
                }
                TaildropArrivalEvents.notify(file.path)
                if (app.hasNotificationPermission()) notifyArrival(AppLanguage.wrap(app), file)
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
        val intent =
            Intent(context, MainActivity::class.java)
                .setAction(ACTION_OPEN_TAILDROP)
                .putExtra(EXTRA_TAILDROP_PATH, file.path)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val open =
            PendingIntent.getActivity(
                context,
                file.path.hashCode(),
                intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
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

    companion object {
        internal const val ACTION_OPEN_TAILDROP = "moe.kmou424.taildroid.ACTION_OPEN_TAILDROP"
        internal const val EXTRA_TAILDROP_PATH = "path"

        private const val ACTION_TAILDROP_RECEIVED = "moe.kmou424.taildroid.ACTION_TAILDROP_RECEIVED"
        private const val CHANNEL = "taildrop_received"
    }
}

internal fun validateTaildropPath(
    path: String,
    storageRoot: String = "/storage/emulated/0",
    requireFileExists: Boolean = false,
): File? {
    val normalized = if (path.startsWith("/sdcard/")) "$storageRoot/${path.removePrefix("/sdcard/")}" else path
    if (!normalized.startsWith("$storageRoot/")) return null
    val segments = normalized.removePrefix("$storageRoot/").split('/')
    if (segments.any { it.isEmpty() || it == "." || it == ".." }) return null
    val name = segments.last()
    if (name.endsWith(".partial") || name.endsWith(".deleted")) return null

    val file = File(normalized)
    return try {
        val canonical = file.canonicalFile
        // Android FUSE can hide root-written files until MediaScanner indexes them.
        canonical.takeIf { it.path.startsWith("$storageRoot/") && it.path == file.absolutePath && (!requireFileExists || it.isFile) }
    } catch (_: IOException) {
        null
    } catch (_: SecurityException) {
        null
    }
}
