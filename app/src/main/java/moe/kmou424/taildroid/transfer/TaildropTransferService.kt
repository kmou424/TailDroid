package moe.kmou424.taildroid.transfer

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.os.Parcelable
import android.provider.OpenableColumns
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.kmou424.taildroid.MainActivity
import moe.kmou424.taildroid.R
import moe.kmou424.taildroid.core.CancellableRootRunner
import moe.kmou424.taildroid.core.TailscaleClient
import moe.kmou424.taildroid.ui.theme.AppLanguage
import java.io.File
import java.util.UUID

class TaildropTransferService : Service() {
    private data class Batch(
        val files: List<Uri>,
        val target: String,
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val pending = ArrayDeque<Batch>()
    private var transfer: Job? = null
    private var latestStartId = 0
    private lateinit var notifications: NotificationManager

    private fun localizedString(
        id: Int,
        vararg args: Any,
    ) = AppLanguage.wrap(applicationContext).getString(id, *args)

    override fun onCreate() {
        super.onCreate()
        notifications = getSystemService(NotificationManager::class.java)
        notifications.createNotificationChannel(
            NotificationChannel(CHANNEL, localizedString(R.string.taildrop), NotificationManager.IMPORTANCE_LOW),
        )
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int,
    ): Int {
        latestStartId = startId
        if (intent?.action == CANCEL) {
            pending.clear()
            transfer?.cancel()
            if (transfer == null) stopSelfResult(startId)
            return START_NOT_STICKY
        }
        val files = intent?.sharedUris().orEmpty()
        val target = intent?.getStringExtra(TARGET)
        if (files.isEmpty() || target.isNullOrBlank()) {
            if (transfer == null) stopSelfResult(startId)
            return START_NOT_STICKY
        }
        pending.addLast(Batch(files, target))
        if (transfer == null) startTransfers()
        return START_NOT_STICKY
    }

    private fun startTransfers() {
        startForeground(ID, notification(localizedString(R.string.transfer_sending), 0, pending.first().files.size))
        transfer =
            scope.launch(start = CoroutineStart.LAZY) {
                try {
                    val client = TailscaleClient(CancellableRootRunner())
                    var sent = 0
                    var failed = false
                    while (pending.isNotEmpty()) {
                        ensureActive()
                        val batch = pending.removeFirst()
                        try {
                            sendBatch(client, batch)
                            sent += batch.files.size
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            failed = true
                        }
                    }
                    finish(if (failed) localizedString(R.string.transfer_failed) else localizedString(R.string.transfer_sent, sent))
                } catch (cancelled: CancellationException) {
                    finish(localizedString(R.string.transfer_cancelled))
                    throw cancelled
                } finally {
                    transfer = null
                    if (pending.isEmpty()) stopSelfResult(latestStartId) else startTransfers()
                }
            }
        transfer?.start()
    }

    private suspend fun sendBatch(
        client: TailscaleClient,
        batch: Batch,
    ) {
        val directory = File(cacheDir, "outgoing/${UUID.randomUUID()}")
        try {
            val total = batch.files.size
            for ((index, uri) in batch.files.withIndex()) {
                notifications.notify(
                    ID,
                    notification(localizedString(R.string.transfer_progress, index + 1, total), index, total),
                )
                val file = stage(uri, File(directory, index.toString()))
                client.sendFile(file.path, batch.target)
                withContext(Dispatchers.IO) { file.delete() }
            }
        } finally {
            withContext(NonCancellable + Dispatchers.IO) { directory.deleteRecursively() }
        }
    }

    private suspend fun stage(
        uri: Uri,
        directory: File,
    ): File =
        withContext(Dispatchers.IO) {
            require(uri.scheme == "content")
            val name =
                contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                    if (it.moveToFirst()) it.getString(0) else null
                }
            val safeName =
                name
                    ?.takeIf { it.isNotBlank() && it != "." && it != ".." && '/' !in it && '\\' !in it }
                    ?.replace(Regex("[\\p{Cntrl}]"), "_") ?: "taildrop"
            check(directory.mkdirs())
            val file = File(directory, safeName)
            requireNotNull(contentResolver.openInputStream(uri)).use { input ->
                file.outputStream().use { output ->
                    val bytes = ByteArray(DEFAULT_BUFFER_SIZE)
                    while (true) {
                        ensureActive()
                        val count = input.read(bytes)
                        if (count < 0) break
                        output.write(bytes, 0, count)
                    }
                }
            }
            file
        }

    private fun finish(text: String) {
        stopForeground(STOP_FOREGROUND_REMOVE)
        notifications.notify(ID, notification(text))
    }

    private fun notification(
        text: String,
        progress: Int = 0,
        total: Int = 0,
    ): Notification {
        val builder =
            Notification
                .Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_qs_taildroid)
                .setContentTitle(localizedString(R.string.taildrop))
                .setContentText(text)
                .setContentIntent(PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
                .setOnlyAlertOnce(true)
                .setOngoing(total > 0)
        if (total > 0) {
            builder
                .setProgress(total, progress, false)
                .addAction(
                    Notification.Action
                        .Builder(
                            null,
                            localizedString(R.string.cancel),
                            PendingIntent.getService(
                                this,
                                0,
                                Intent(this, TaildropTransferService::class.java).setAction(CANCEL),
                                PendingIntent.FLAG_IMMUTABLE,
                            ),
                        ).build(),
                )
        }
        return builder.build()
    }

    override fun onDestroy() {
        pending.clear()
        scope.cancel()
        super.onDestroy()
    }

    override fun onTimeout(
        startId: Int,
        fgsType: Int,
    ) {
        pending.clear()
        transfer?.cancel()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    companion object {
        private const val CHANNEL = "taildrop_transfers"
        private const val ID = 40
        private const val CANCEL = "moe.kmou424.taildroid.CANCEL_TRANSFER"
        private const val TARGET = "target"

        fun enqueue(
            context: Context,
            files: List<Uri>,
            target: String,
        ) {
            require(files.isNotEmpty() && files.all { it.scheme == "content" })
            val clip = ClipData.newUri(context.contentResolver, "Taildrop", files.first())
            files.drop(1).forEach { clip.addItem(ClipData.Item(it)) }
            context.startForegroundService(
                Intent(context, TaildropTransferService::class.java)
                    .setClip(clip)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    .putExtra(TARGET, target),
            )
        }
    }
}

private fun Intent.setClip(clip: ClipData) = apply { clipData = clip }

@Suppress("DEPRECATION")
fun Intent.sharedUris(): List<Uri> {
    val clip = clipData
    val result =
        buildList {
            if (clip != null) for (index in 0 until clip.itemCount) clip.getItemAt(index).uri?.let(::add)
            addAll(
                safeStreams<Uri> {
                    when (action) {
                        Intent.ACTION_SEND ->
                            listOfNotNull(
                                if (Build.VERSION.SDK_INT >= 33) {
                                    getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                                } else {
                                    getParcelableExtra<Parcelable>(Intent.EXTRA_STREAM)
                                },
                            )
                        Intent.ACTION_SEND_MULTIPLE ->
                            if (Build.VERSION.SDK_INT >= 33) {
                                getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
                            } else {
                                getParcelableArrayListExtra<Parcelable>(Intent.EXTRA_STREAM)
                            }
                        else -> null
                    }
                },
            )
        }
    return result.filter { it.scheme == "content" }.distinct()
}

internal inline fun <reified T> safeStreams(read: () -> List<*>?): List<T> = runCatching(read).getOrNull().orEmpty().filterIsInstance<T>()
