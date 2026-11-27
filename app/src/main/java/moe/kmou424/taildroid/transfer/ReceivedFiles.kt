package moe.kmou424.taildroid.transfer

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.media.MediaScannerConnection
import android.provider.MediaStore
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import moe.kmou424.taildroid.core.CommandRunner
import moe.kmou424.taildroid.core.ShellEscaper
import java.io.File
import java.util.Base64
import java.util.UUID

data class ReceivedFile(
    val path: String,
    val modified: Long,
    val sizeBytes: Long,
) {
    val name: String get() = path.substringAfterLast('/')
}

class ReceivedFiles(
    private val context: Context,
    private val runner: CommandRunner,
) {
    private var seen = emptySet<ReceivedFile>()

    suspend fun list(folder: String): List<ReceivedFile> {
        val shared = sharedDirectory(folder) ?: return emptyList()
        val find =
            ShellEscaper.command(
                "/system/bin/find",
                shared,
                "-maxdepth",
                "1",
                "-type",
                "f",
                "-exec",
                "/system/bin/sh",
                "-c",
                FILE_TIMES,
                "taildrop",
                "{}",
                "+",
            )
        val output = runner.execute("$find | /system/bin/base64 -w 0")
        if (output.code != 0) return emptyList()
        val files =
            Base64
                .getMimeDecoder()
                .decode(output.output)
                .decodeToString()
                .split('\u0000')
                .dropLast(1)
                .chunked(2)
                .mapNotNull { fields ->
                    val stats = fields[0].split(' ', limit = 2)
                    val timestamp = stats[0].toLongOrNull() ?: return@mapNotNull null
                    val size = stats.getOrNull(1)?.toLongOrNull() ?: return@mapNotNull null
                    val path = fields.getOrNull(1)?.takeIf { it.startsWith("$shared/") } ?: return@mapNotNull null
                    val name = path.substringAfterLast('/')
                    if (name.endsWith(".partial") || name.endsWith(".deleted")) return@mapNotNull null
                    ReceivedFile(path, timestamp, size)
                }
        val added = files.filterNot(seen::contains)
        if (added.isNotEmpty()) MediaScannerConnection.scanFile(context, added.map { it.path }.toTypedArray(), null, null)
        seen = files.toSet()
        return files.sortedWith(compareByDescending<ReceivedFile> { it.modified }.thenBy { it.name }).take(50)
    }

    suspend fun intent(
        file: ReceivedFile,
        share: Boolean,
    ): Intent =
        withContext(Dispatchers.IO) {
            val relative = file.path.removePrefix("/sdcard/").removePrefix("/storage/emulated/0/")
            val downloads = MediaStore.Downloads.EXTERNAL_CONTENT_URI
            val mediaUri =
                runCatching {
                    context.contentResolver
                        .query(
                            downloads,
                            arrayOf(MediaStore.MediaColumns._ID),
                            "${MediaStore.MediaColumns.RELATIVE_PATH} = ? AND ${MediaStore.MediaColumns.DISPLAY_NAME} = ?",
                            arrayOf(relative.substringBeforeLast('/') + "/", file.name),
                            null,
                        )?.use { cursor ->
                            if (cursor.moveToFirst()) android.content.ContentUris.withAppendedId(downloads, cursor.getLong(0)) else null
                        }
                }.getOrNull()
            val readableMedia =
                mediaUri?.takeIf { uri ->
                    runCatching { context.contentResolver.openFileDescriptor(uri, "r")?.use { true } ?: false }.getOrDefault(false)
                }
            val uri =
                readableMedia ?: run {
                    val source = File(file.path)
                    val parent = requireNotNull(sharedDirectory(source.parent.orEmpty()))
                    require(source.path == File(parent, source.name).path && source.name !in setOf("", ".", ".."))
                    val directory = File(context.cacheDir, "exports")
                    directory
                        .listFiles()
                        ?.filter {
                            System.currentTimeMillis() - it.lastModified() > EXPORT_TTL
                        }?.forEach { it.deleteRecursively() }
                    val destination = File(directory, UUID.randomUUID().toString())
                    check(destination.mkdirs())
                    val copy = File(destination, source.name)
                    check(copy.createNewFile())
                    val export = ShellEscaper.command("/system/bin/sh", "-c", EXPORT_FILE, "taildrop", source.path, copy.path)
                    if (runner.execute(export).code != 0) {
                        copy.delete()
                        error("Taildrop export unavailable")
                    }
                    FileProvider.getUriForFile(context, "${context.packageName}.files", copy)
                }
            val mime = context.contentResolver.getType(uri) ?: "application/octet-stream"
            val action =
                if (share) {
                    Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, uri)
                } else {
                    Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime)
                }
            action.clipData = ClipData.newRawUri(file.name, uri)
            action.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (share) Intent.createChooser(action, null) else action
        }

    private fun sharedDirectory(path: String): String? =
        File(path.replace(Regex("^/sdcard(?=/|\$)"), "/storage/emulated/0")).canonicalPath.trimEnd('/').takeIf {
            it.startsWith("/storage/emulated/0/")
        }

    private companion object {
        const val EXPORT_TTL = 24 * 60 * 60 * 1000L
        const val FILE_TIMES = """for file do
            stats=${'$'}(/system/bin/stat -c '%Y %s' "${'$'}file") || continue
            printf '%s\0%s\0' "${'$'}stats" "${'$'}file"
        done"""

        // Shared storage may outlive the index; recheck the canonical file before exporting it.
        const val EXPORT_FILE = """
            [ -f "${'$'}1" ] && [ ! -L "${'$'}1" ] || exit 1
            resolved=${'$'}(/system/bin/readlink -f "${'$'}1" && printf .) || exit 1
            [ "${'$'}resolved" = "${'$'}1
." ] || exit 1
            /system/bin/cat "${'$'}1" > "${'$'}2"
        """
    }
}
