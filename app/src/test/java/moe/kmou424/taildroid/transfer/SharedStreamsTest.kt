package moe.kmou424.taildroid.transfer

import org.junit.Assert.assertEquals
import org.junit.Test

class SharedStreamsTest {
    private data class Stream(
        val id: Int,
    )

    @Test
    fun keepsValidStreamsFromMixedLegacyExtras() {
        val first = Stream(1)
        val second = Stream(2)
        assertEquals(listOf(first, second), safeStreams<Stream> { listOf(first, "wrong parcelable", null, second) })
    }

    @Test
    fun ignoresAbsentOrMalformedExtras() {
        assertEquals(emptyList<Stream>(), safeStreams<Stream> { null })
        assertEquals(emptyList<Stream>(), safeStreams<Stream> { listOf("wrong parcelable") })
        assertEquals(emptyList<Stream>(), safeStreams<Stream> { throw ClassCastException() })
    }
}
