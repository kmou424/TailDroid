package moe.kmou424.taildroid.ui.screen.about

import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.util.Properties
import java.util.concurrent.ConcurrentHashMap

internal const val AUTHOR_PROFILE_URL = "https://github.com/kmou424"
internal const val AUTHOR_AVATAR_URL = "https://avatars.githubusercontent.com/kmou424?size=160"
internal const val AUTHOR_AVATAR_TTL_MS = 86_400_000L
private const val MAX_AVATAR_BYTES = 512 * 1024
private const val MAX_AVATAR_DIMENSION = 1024
private const val MAX_METADATA_BYTES = 4 * 1024

internal val GitHubAuthorAvatar = AuthorAvatarCache<ImageBitmap>(decode = ::decodeAvatar)

internal class AuthorAvatarCache<T : Any>(
    private val decode: (ByteArray) -> T?,
    private val now: () -> Long = System::currentTimeMillis,
    private val openConnection: (String) -> HttpURLConnection = { URL(it).openConnection() as HttpURLConnection },
) {
    private data class Metadata(
        val fetchedAtMs: Long,
        val etag: String?,
    ) {
        fun isFresh(now: Long) = now - fetchedAtMs in 0 until AUTHOR_AVATAR_TTL_MS
    }

    private data class Entry<T>(
        val avatar: T,
        val metadata: Metadata?,
        val onDisk: Boolean,
    )

    private val memory = ConcurrentHashMap<String, Entry<T>>()
    private val loadMutex = Mutex()

    fun peek(): T? = memory[AUTHOR_AVATAR_URL]?.avatar

    fun load(cacheDir: File): Flow<T> =
        flow {
            loadMutex.withLock {
                val dir = File(cacheDir, "avatars")
                val image = File(dir, "kmou424.img")
                val meta = File(dir, "kmou424.meta")
                val cached =
                    memory[AUTHOR_AVATAR_URL] ?: cacheAttempt {
                        val avatar = image.inputStream().use { decode(it.readBounded(MAX_AVATAR_BYTES)) }
                        avatar?.let { Entry(it, readMetadata(meta), onDisk = true) }
                    }
                if (cached != null) {
                    memory[AUTHOR_AVATAR_URL] = cached
                    emit(cached.avatar)
                    if (cached.metadata?.isFresh(now()) == true) return@withLock
                }

                val hasDiskImage = image.isFile
                val etag = if (hasDiskImage) cached?.metadata?.etag else null
                val context = currentCoroutineContext()
                val updated =
                    cacheAttempt {
                        context.ensureActive()
                        val connection = openConnection(AUTHOR_AVATAR_URL)
                        val cancelHook =
                            context[Job]?.invokeOnCompletion { cause ->
                                if (cause != null) runCatching { connection.disconnect() }
                            }
                        try {
                            connection.connectTimeout = 5000
                            connection.readTimeout = 5000
                            connection.instanceFollowRedirects = true
                            if (etag != null) connection.setRequestProperty("If-None-Match", etag)
                            when (connection.responseCode) {
                                HttpURLConnection.HTTP_NOT_MODIFIED -> {
                                    if (cached != null && etag != null && image.isFile) {
                                        val metadata = Metadata(now(), etag)
                                        cacheAttempt { writeMetadata(meta, metadata) }
                                        memory[AUTHOR_AVATAR_URL] = cached.copy(metadata = metadata, onDisk = true)
                                    }
                                    null
                                }
                                HttpURLConnection.HTTP_OK -> {
                                    if (connection.contentLengthLong > MAX_AVATAR_BYTES) return@cacheAttempt null
                                    val bytes = connection.inputStream.use { it.readBounded(MAX_AVATAR_BYTES) { context.ensureActive() } }
                                    val avatar = decode(bytes) ?: return@cacheAttempt null
                                    val metadata = Metadata(now(), connection.getHeaderField("ETag"))
                                    val onDisk =
                                        cacheAttempt {
                                            Files.createDirectories(dir.toPath())
                                            // Invalidate the old ETag before replacing the image it identifies.
                                            Files.deleteIfExists(meta.toPath())
                                            image.writeAtomically(bytes)
                                            writeMetadata(meta, metadata)
                                        } != null
                                    Entry(avatar, metadata, onDisk)
                                }
                                else -> null
                            }
                        } finally {
                            cancelHook?.dispose()
                            connection.disconnect()
                        }
                    }
                if (updated != null) {
                    memory[AUTHOR_AVATAR_URL] = updated
                    emit(updated.avatar)
                }
            }
        }.flowOn(Dispatchers.IO)

    private fun readMetadata(file: File): Metadata? =
        cacheAttempt {
            val properties = Properties()
            file.inputStream().use { input ->
                input.readBounded(MAX_METADATA_BYTES).inputStream().use(properties::load)
            }
            properties.getProperty("fetchedAtMs")?.toLongOrNull()?.takeIf { it >= 0 }?.let {
                Metadata(it, properties.getProperty("etag")?.takeIf(String::isNotBlank))
            }
        }

    private fun writeMetadata(
        file: File,
        metadata: Metadata,
    ) {
        val properties =
            Properties().apply {
                setProperty("fetchedAtMs", metadata.fetchedAtMs.toString())
                metadata.etag?.let { setProperty("etag", it) }
            }
        val bytes = ByteArrayOutputStream().apply { properties.store(this, null) }.toByteArray()
        file.writeAtomically(bytes)
    }
}

private fun decodeAvatar(bytes: ByteArray): ImageBitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth !in 1..MAX_AVATAR_DIMENSION || bounds.outHeight !in 1..MAX_AVATAR_DIMENSION) return null
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
}

private fun InputStream.readBounded(
    limit: Int,
    onChunk: () -> Unit = {},
): ByteArray {
    val result = ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    while (true) {
        onChunk()
        val read = read(buffer)
        if (read == -1) return result.toByteArray()
        if (result.size() + read > limit) throw IOException("Avatar cache size limit exceeded")
        result.write(buffer, 0, read)
    }
}

private fun File.writeAtomically(bytes: ByteArray) {
    val temp = Files.createTempFile(parentFile!!.toPath(), name, ".tmp")
    try {
        Files.write(temp, bytes)
        try {
            Files.move(temp, toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(temp, toPath(), REPLACE_EXISTING)
        }
    } finally {
        Files.deleteIfExists(temp)
    }
}

private inline fun <T> cacheAttempt(block: () -> T): T? =
    try {
        block()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }
