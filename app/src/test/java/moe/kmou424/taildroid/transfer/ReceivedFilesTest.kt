package moe.kmou424.taildroid.transfer

import moe.kmou424.taildroid.core.ShellEscaper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.file.Files

class ReceivedFilesTest {
    @get:Rule val temporary = TemporaryFolder()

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

    @Test
    fun refusesToBuildDeleteCommandsForNonCanonicalPathShapes() {
        for (path in listOf(
            SHARED_STORAGE_ROOT,
            "$SHARED_STORAGE_ROOT/",
            "${SHARED_STORAGE_ROOT}1/file",
            "$SHARED_STORAGE_ROOT/../file",
            "$SHARED_STORAGE_ROOT/dir/./file",
            "$SHARED_STORAGE_ROOT//file",
            "$SHARED_STORAGE_ROOT/file/",
            "$SHARED_STORAGE_ROOT/file\u0000name",
            "/sdcard/file",
            "file",
        )) {
            assertNull(path, ReceivedFile(path, 0, 0).deleteCommand())
        }
    }

    @Test
    fun deletesOnlyTheExactCanonicalRegularFile() {
        val storage = temporary.newFolder("storage").canonicalFile
        val outside = temporary.newFolder("outside").canonicalFile
        val outsideFile = File(outside, "keep.txt").apply { writeText("outside") }
        val local = File(storage, "report '\$(exit 97)\n.txt").apply { writeText("received") }
        val directLink = Files.createSymbolicLink(File(storage, "link").toPath(), local.toPath())
        val parentLink = Files.createSymbolicLink(File(storage, "redirect").toPath(), outside.toPath())
        val directory = File(storage, "directory").apply { check(mkdir()) }

        fun runDelete(relative: String): Int {
            val path = "$SHARED_STORAGE_ROOT/$relative"
            val command = requireNotNull(ReceivedFile(path, 0, 0).deleteCommand())
            val sandboxCommand =
                command
                    .replace("/system/bin/", "")
                    .replace(ShellEscaper.quote(path), ShellEscaper.quote(File(storage, relative).path))
            return ProcessBuilder("sh", "-c", sandboxCommand).start().waitFor()
        }

        for (relative in listOf("link", "redirect/${outsideFile.name}", "directory", "missing")) {
            assertNotEquals(relative, 0, runDelete(relative))
        }
        assertTrue(Files.isSymbolicLink(directLink))
        assertTrue(directory.isDirectory)
        assertEquals("outside", outsideFile.readText())
        assertTrue(local.isFile)
        assertEquals(0, runDelete(local.name))
        assertFalse(local.exists())
    }
}
