package moe.kmou424.taildroid.transfer

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.database.ContentObserver
import android.database.Cursor
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import moe.kmou424.taildroid.MainActivity
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.core.hasNotificationPermission
import moe.kmou424.taildroid.ui.theme.AppLanguage
import java.io.File
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class TaildropArrivalProvider : ContentProvider() {
    override fun onCreate() = true

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor? = null

    override fun getType(uri: Uri): String? = null

    override fun insert(
        uri: Uri,
        values: ContentValues?,
    ): Uri? = null

    override fun delete(
        uri: Uri,
        selection: String?,
        selectionArgs: Array<out String>?,
    ) = 0

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?,
    ) = 0

    override fun call(
        method: String,
        arg: String?,
        extras: Bundle?,
    ): Bundle? {
        if (method != METHOD_NOTIFY_RECEIVED) return null
        // ContentProvider.call does not enforce the manifest's provider permission.
        val providerContext = context ?: return null
        providerContext.enforceCallingPermission(Manifest.permission.DUMP, METHOD_NOTIFY_RECEIVED)
        val path = arg ?: return null
        val file = validateTaildropPath(path) ?: return null
        val sender = extras?.getString(EXTRA_TAILDROP_SENDER)
        val app = providerContext.applicationContext ?: return null
        try {
            if (app.hasNotificationPermission()) notifyArrival(AppLanguage.wrap(app), file, sender)
        } catch (_: SecurityException) {
            // Notification permission can be revoked during delivery.
        }
        app.contentResolver.notifyChange(ARRIVAL_URI, null)
        try {
            val scanned = CountDownLatch(1)
            MediaScannerConnection.scanFile(app, arrayOf(file.path), null) { _, _ -> scanned.countDown() }
            scanned.await(2_500L, TimeUnit.MILLISECONDS)
        } catch (_: SecurityException) {
            // Storage access can be revoked during delivery.
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        }
        return Bundle(1).apply { putBoolean(EXTRA_RESULT_OK, true) }
    }

    private fun notifyArrival(
        context: Context,
        file: File,
        sender: String?,
    ) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, context.getString(R.string.taildrop_received_channel), NotificationManager.IMPORTANCE_HIGH),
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
        val directory = context.getString(R.string.taildrop_saved_to, taildropArrivalFolder(file.path))
        val notification =
            Notification
                .Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_qs_taildroid)
                .setContentTitle(taildropArrivalTitle(file.name, sender) { id, args -> context.getString(id, *args) })
                .setContentText(directory)
                .setStyle(Notification.BigTextStyle().bigText(directory))
                .setContentIntent(open)
                .setCategory(Notification.CATEGORY_MESSAGE)
                .setVisibility(Notification.VISIBILITY_PRIVATE)
                .setAutoCancel(true)
                .build()
        manager.notify(file.path, 0, notification)
    }

    companion object {
        internal const val AUTHORITY = "moe.kmou424.taildroid.push"
        internal val ARRIVAL_URI: Uri = Uri.parse("content://$AUTHORITY/arrivals")
        internal const val METHOD_NOTIFY_RECEIVED = "notify_received"
        internal const val ACTION_OPEN_TAILDROP = "moe.kmou424.taildroid.ACTION_OPEN_TAILDROP"
        internal const val EXTRA_TAILDROP_PATH = "path"
        internal const val EXTRA_TAILDROP_SENDER = "sender"
        internal const val EXTRA_RESULT_OK = "ok"

        private const val CHANNEL = "taildrop_received"
    }
}

internal fun Context.taildropArrivalFlow(): Flow<Unit> =
    callbackFlow {
        val observer =
            object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) {
                    trySend(Unit)
                }
            }
        contentResolver.registerContentObserver(TaildropArrivalProvider.ARRIVAL_URI, false, observer)
        trySend(Unit)
        awaitClose { contentResolver.unregisterContentObserver(observer) }
    }

internal fun taildropArrivalTitle(
    name: String,
    sender: String?,
    format: (Int, Array<out String>) -> String,
): String {
    val host = sender?.trim()?.takeIf(String::isNotEmpty)
    return if (host == null) {
        format(R.string.taildrop_received_title, arrayOf(name))
    } else {
        format(R.string.taildrop_received_from_title, arrayOf(host, name))
    }
}

internal fun taildropArrivalFolder(path: String): String {
    val relative = path.relativeSharedPath()?.substringBeforeLast('/', "")
    return relative?.takeIf(String::isNotEmpty) ?: File(path).parent.orEmpty()
}

internal fun validateTaildropPath(
    path: String,
    storageRoot: String = SHARED_STORAGE_ROOT,
    requireFileExists: Boolean = false,
): File? {
    val normalized = if (path.startsWith("$SDCARD_ROOT/")) "$storageRoot/${path.removePrefix("$SDCARD_ROOT/")}" else path
    if (!normalized.startsWith("$storageRoot/")) return null
    val segments = normalized.removePrefix("$storageRoot/").split('/')
    if (segments.any { it.isEmpty() || it == "." || it == ".." }) return null
    val name = segments.last()
    if (name.endsWith(".partial") || name.endsWith(".deleted")) return null

    val file = File(normalized)
    return try {
        val canonical = file.canonicalFile
        // Android FUSE can hide root-written files until MediaScanner indexes them.
        canonical.takeIf {
            it.path.startsWith("$storageRoot/") &&
                !it.name.endsWith(".partial") &&
                !it.name.endsWith(".deleted") &&
                (!requireFileExists || it.isFile)
        }
    } catch (_: IOException) {
        null
    } catch (_: SecurityException) {
        null
    }
}
