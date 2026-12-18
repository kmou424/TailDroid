package moe.kmou424.taildroid.transfer

import moe.kmou424.taildroid.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.w3c.dom.Element
import java.io.File
import java.nio.file.Files
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory

class TaildropArrivalProviderTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test
    fun exposesArrivalCallContract() {
        assertEquals("moe.kmou424.taildroid.push", TaildropArrivalProvider.AUTHORITY)
        assertEquals("notify_received", TaildropArrivalProvider.METHOD_NOTIFY_RECEIVED)
        assertEquals("ok", TaildropArrivalProvider.EXTRA_RESULT_OK)
    }

    @Test
    fun formatsSenderFallbackAndRelativeFolderInAllLanguages() {
        val path = "/sdcard/Download/Taildrop/report.pdf"
        val storagePath = "/storage/emulated/0/Download/Taildrop/report.pdf"
        val folder = taildropArrivalFolder(path)
        assertEquals("Download/Taildrop", folder)
        assertEquals(folder, taildropArrivalFolder(storagePath))

        val catalogs =
            listOf(
                Locale.ENGLISH to "values",
                Locale.SIMPLIFIED_CHINESE to "values-b+zh+Hans",
                Locale.TRADITIONAL_CHINESE to "values-b+zh+Hant",
            )
        for ((locale, directory) in catalogs) {
            val strings = strings(directory)

            fun title(sender: String?) =
                taildropArrivalTitle("report.pdf", sender) { id, args ->
                    val name =
                        when (id) {
                            R.string.taildrop_received_title -> "taildrop_received_title"
                            R.string.taildrop_received_from_title -> "taildrop_received_from_title"
                            else -> error("Unexpected notification title resource: $id")
                        }
                    String.format(locale, strings.getValue(name), *args)
                }

            val (senderTitle, fallbackTitle, savedTo) =
                when (locale) {
                    Locale.ENGLISH -> Triple("Received report.pdf from kotone", "Received report.pdf", "Saved to Download/Taildrop")
                    Locale.SIMPLIFIED_CHINESE -> Triple("收到来自 kotone 的文件 report.pdf", "收到文件 report.pdf", "已保存至 Download/Taildrop")
                    else -> Triple("收到來自 kotone 的檔案 report.pdf", "收到檔案 report.pdf", "已儲存至 Download/Taildrop")
                }
            assertEquals(senderTitle, title("  kotone "))
            for (sender in listOf(null, "", " \t ")) {
                assertEquals(fallbackTitle, title(sender))
            }
            assertEquals(savedTo, String.format(locale, strings.getValue("taildrop_saved_to"), folder))
        }
    }

    private fun strings(directory: String): Map<String, String> {
        val path = "src/main/res/$directory/strings.xml"
        val file = listOf(File(path), File("app/$path")).first(File::isFile)
        val elements =
            DocumentBuilderFactory
                .newInstance()
                .newDocumentBuilder()
                .parse(file)
                .getElementsByTagName("string")
        return (0 until elements.length).associate { index ->
            val element = elements.item(index) as Element
            element.getAttribute("name") to element.textContent
        }
    }

    @Test
    fun acceptsOrdinaryFileAndNormalizesSdcardAlias() {
        val storage = temporary.newFolder("storage").canonicalFile
        val file = File(storage, "Download/Taildrop/photo 01.jpg")
        check(requireNotNull(file.parentFile).mkdirs())
        file.writeText("photo")

        assertEquals(file, validateTaildropPath(file.path, storage.path))
        assertEquals(file, validateTaildropPath("/sdcard/Download/Taildrop/photo 01.jpg", storage.path))
        assertEquals(file, validateTaildropPath(file.path, storage.path, requireFileExists = true))
    }

    @Test
    fun acceptsUnindexedPathsUnlessARegularFileIsRequired() {
        val relativePath = "Download/Taildrop/not-yet-indexed.txt"
        val canonical = File("/storage/emulated/0/$relativePath")
        assertEquals(canonical, validateTaildropPath("/sdcard/$relativePath"))
        assertEquals(canonical, validateTaildropPath(canonical.path))

        val storage = temporary.newFolder("storage").canonicalFile
        val missing = File(storage, relativePath)
        val directory = File(storage, "directory").apply { mkdir() }
        assertEquals(missing, validateTaildropPath(missing.path, storage.path))
        assertNull(validateTaildropPath(missing.path, storage.path, requireFileExists = true))
        assertNull(validateTaildropPath(directory.path, storage.path, requireFileExists = true))
    }

    @Test
    fun rejectsIncompleteFilesAndInvalidPaths() {
        val storage = temporary.newFolder("storage").canonicalFile
        for (name in listOf(".partial", ".deleted", "file.jpg.partial", "file.jpg.deleted")) {
            val file = File(storage, name).apply { writeText("unfinished") }
            assertNull(file.path, validateTaildropPath(file.path, storage.path))
        }
        for (name in listOf("", ".", "..", "invalid\u0000name")) {
            assertNull(name, validateTaildropPath("${storage.path}/$name", storage.path))
        }
    }

    @Test
    fun allowsInternalSymlinksButRejectsTraversalAndEscapes() {
        val storage = temporary.newFolder("storage").canonicalFile
        val subdirectory = File(storage, "subdirectory").apply { mkdir() }
        val file = File(subdirectory, "received.txt").apply { writeText("received") }
        val outside = temporary.newFolder("storage-elsewhere").canonicalFile
        val outsideFile = File(outside, file.name).apply { writeText("outside") }
        val directLink = Files.createSymbolicLink(File(storage, "link.txt").toPath(), file.toPath())
        val insideLink = Files.createSymbolicLink(File(storage, "inside").toPath(), subdirectory.toPath())
        val outsideLink = Files.createSymbolicLink(File(storage, "outside").toPath(), outside.toPath())
        assertEquals(file, validateTaildropPath(directLink.toString(), storage.path))
        assertEquals(file, validateTaildropPath("$insideLink/${file.name}", storage.path))
        assertEquals(file, validateTaildropPath("/sdcard/inside/${file.name}", storage.path))
        val rejected =
            listOf(
                "$outsideLink/${file.name}",
                "$outsideLink/unindexed.txt",
                "${subdirectory.path}/../subdirectory/${file.name}",
                "${subdirectory.path}/./${file.name}",
                "${subdirectory.path}//${file.name}",
                "/sdcard//subdirectory/${file.name}",
                "${file.path}/",
                outsideFile.path,
                "subdirectory/${file.name}",
            )
        for (path in rejected) {
            assertNull(path, validateTaildropPath(path, storage.path))
        }
    }
}
