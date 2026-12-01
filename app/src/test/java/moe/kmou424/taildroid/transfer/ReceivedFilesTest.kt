package moe.kmou424.taildroid.transfer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReceivedFilesTest {
    @Test
    fun locatesTheParentDocumentOnPrimaryStorage() {
        for (root in listOf("/sdcard", "/storage/emulated/0")) {
            val file = ReceivedFile("$root/Download/Taildrop Inbox/archive.zip", 0, 0)
            assertEquals("primary:Download/Taildrop Inbox", file.parentDocumentId())
            assertEquals("primary:", ReceivedFile("$root/archive.zip", 0, 0).parentDocumentId())
        }
        assertNull(ReceivedFile("/storage/emulated/01/files/archive.zip", 0, 0).parentDocumentId())
        assertNull(ReceivedFile("/data/local/archive.zip", 0, 0).parentDocumentId())
    }
}
