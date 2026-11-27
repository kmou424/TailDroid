package moe.kmou424.taildroid.ui.screen.about

import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.Properties
import javax.imageio.ImageIO

class AuthorAvatarCacheTest {
    @get:Rule
    val cacheDir = TemporaryFolder()

    private val imageFile: File get() = cacheDir.root.resolve("avatars/kmou424.img")
    private val metadataFile: File get() = cacheDir.root.resolve("avatars/kmou424.meta")
    private val picture = png(0x3355AA)
    private val corrupt = "not an image".encodeToByteArray()
    private val now = 200_000_000L

    @Test
    fun freshDiskHitAvoidsNetworkAndWarmsMemory() =
        runBlocking {
            seed(picture, now - AUTHOR_AVATAR_TTL_MS + 1)
            val cache = cache { throw AssertionError("Fresh disk hit must skip HTTP") }
            assertNull(cache.peek())

            val result = cache.load(cacheDir.root).toList().single()
            assertArrayEquals(picture, result)
            assertSame(result, cache.peek())
        }

    @Test
    fun staleDiskHitSendsEtagAnd304RefreshesOnlyMetadata() =
        runBlocking {
            seed(picture, now - AUTHOR_AVATAR_TTL_MS, "\"old\"")
            assertTrue(imageFile.setLastModified(1_000_000L))
            val imageModifiedAt = imageFile.lastModified()
            val response = Response(HttpURLConnection.HTTP_NOT_MODIFIED)
            val cache = cache { response }

            assertArrayEquals(picture, cache.load(cacheDir.root).toList().single())
            assertEquals("\"old\"", response.getRequestProperty("If-None-Match"))
            assertEquals(now.toString(), metadata().getProperty("fetchedAtMs"))
            assertEquals("\"old\"", metadata().getProperty("etag"))
            assertEquals(imageModifiedAt, imageFile.lastModified())
            assertArrayEquals(picture, imageFile.readBytes())
            assertTrue(response.disconnected)
            val revisited = cache { throw AssertionError("304 must make disk cache fresh") }
            assertArrayEquals(picture, revisited.load(cacheDir.root).toList().single())
        }

    @Test
    fun http200EmitsAndPersistsValidatedBytes() =
        runBlocking {
            val response = Response(HttpURLConnection.HTTP_OK, picture, "W/\"new\"")
            val cache = cache { response }

            val fetched = cache.load(cacheDir.root).toList().single()
            assertArrayEquals(picture, fetched)
            assertSame(fetched, cache.peek())
            assertArrayEquals(picture, imageFile.readBytes())
            assertEquals("W/\"new\"", metadata().getProperty("etag"))
            assertEquals(now.toString(), metadata().getProperty("fetchedAtMs"))
            assertNull(response.getRequestProperty("If-None-Match"))
            assertEquals(5000, response.connectTimeout)
            assertEquals(5000, response.readTimeout)
            assertTrue(response.instanceFollowRedirects)
            assertTrue(response.disconnected)
            assertEquals(setOf("kmou424.img", "kmou424.meta"), imageFile.parentFile!!.list()!!.toSet())
        }

    @Test
    fun staleImageIsEmittedBeforeValidReplacement() =
        runBlocking {
            seed(picture, now - AUTHOR_AVATAR_TTL_MS)
            val replacement = png(0xABCDEF)
            val cache = cache { Response(HttpURLConnection.HTTP_OK, replacement) }

            val (old, new) = cache.load(cacheDir.root).toList()
            assertArrayEquals(picture, old)
            assertArrayEquals(replacement, new)
            assertArrayEquals(replacement, imageFile.readBytes())
            assertNull(metadata().getProperty("etag"))
            assertSame(new, cache.peek())
        }

    @Test
    fun networkFailureKeepsStaleAvatarAndLeavesColdCacheEmpty() =
        runBlocking {
            val cache = cache { throw IOException("offline") }
            assertTrue(cache.load(cacheDir.root).toList().isEmpty())
            assertNull(cache.peek())

            val fetchedAt = now - AUTHOR_AVATAR_TTL_MS
            seed(picture, fetchedAt)
            assertArrayEquals(picture, cache.load(cacheDir.root).toList().single())
            assertArrayEquals(picture, imageFile.readBytes())
            assertEquals(fetchedAt.toString(), metadata().getProperty("fetchedAtMs"))
        }

    @Test
    fun corruptDiskAndHttpBytesLeaveMonogramFallback() =
        runBlocking {
            seed(corrupt, now, "\"invalid\"")
            val response = Response(HttpURLConnection.HTTP_OK, corrupt)
            val cache = cache { response }

            assertTrue(cache.load(cacheDir.root).toList().isEmpty())
            assertNull(cache.peek())
            assertNull(response.getRequestProperty("If-None-Match"))
            assertTrue(response.disconnected)
        }

    @Test
    fun oversizedResponseWithUnknownLengthLeavesCacheEmpty() =
        runBlocking {
            val response = Response(HttpURLConnection.HTTP_OK, ByteArray(512 * 1024 + 1))
            val cache = cache { response }

            assertTrue(cache.load(cacheDir.root).toList().isEmpty())
            assertFalse(imageFile.exists())
            assertFalse(metadataFile.exists())
            assertTrue(response.disconnected)
        }

    private fun cache(fetch: () -> HttpURLConnection) =
        AuthorAvatarCache(
            decode = { bytes -> bytes.takeIf { ImageIO.read(it.inputStream()) != null } },
            now = { now },
            openConnection = { url ->
                assertEquals(AUTHOR_AVATAR_URL, url)
                fetch()
            },
        )

    private fun seed(
        bytes: ByteArray,
        fetchedAt: Long,
        etag: String? = null,
    ) {
        imageFile.parentFile!!.mkdirs()
        imageFile.writeBytes(bytes)
        val properties = Properties()
        properties.setProperty("fetchedAtMs", fetchedAt.toString())
        etag?.let { properties.setProperty("etag", it) }
        metadataFile.outputStream().use { properties.store(it, null) }
    }

    private fun metadata() = Properties().apply { metadataFile.inputStream().use(::load) }

    private class Response(
        private val status: Int,
        private val bytes: ByteArray? = null,
        private val etag: String? = null,
    ) : HttpURLConnection(URL(AUTHOR_AVATAR_URL)) {
        var disconnected = false
            private set

        override fun getResponseCode() = status

        override fun getContentLengthLong() = -1L

        override fun getHeaderField(name: String?) = etag.takeIf { name.equals("etag", ignoreCase = true) }

        override fun getInputStream() = checkNotNull(bytes).inputStream()

        override fun connect() = Unit

        override fun usingProxy() = false

        override fun disconnect() {
            disconnected = true
        }
    }
}

private fun png(rgb: Int): ByteArray {
    val image = BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB).apply { setRGB(0, 0, rgb) }
    return ByteArrayOutputStream().apply { ImageIO.write(image, "png", this) }.toByteArray()
}
