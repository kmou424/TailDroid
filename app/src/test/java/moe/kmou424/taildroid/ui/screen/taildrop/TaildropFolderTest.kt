package moe.kmou424.taildroid.ui.screen.taildrop

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TaildropFolderTest {
    @Test
    fun mapsOnlyPrimarySubfolderTreeUrisAndDecodesOnePathSegment() {
        val provider = "content://com.android.externalstorage.documents"
        assertEquals("/sdcard/Documents/My Files+1", taildropFolderFromTreeUri("$provider/tree/primary%3ADocuments%2FMy%20Files+1"))
        assertEquals("/sdcard/Documents/相册", taildropFolderFromTreeUri("$provider/tree/primary%3ADocuments%2F%E7%9B%B8%E5%86%8C"))
        assertEquals("/sdcard/Download/50%25", taildropFolderFromTreeUri("$provider/tree/primary%3ADownload%2F50%2525"))
        assertNull(taildropFolderFromTreeUri("$provider/tree/primary%3A"))
        assertNull(taildropFolderFromTreeUri("$provider/tree/1234-5678%3AMusic"))
        assertNull(taildropFolderFromTreeUri("$provider/document/primary%3ADocuments"))
        assertNull(taildropFolderFromTreeUri("$provider/tree/primary%3ADocuments/unencoded"))
        assertNull(taildropFolderFromTreeUri("$provider/tree/primary%3ADocuments%"))
        assertNull(taildropFolderFromTreeUri("https://com.android.externalstorage.documents/tree/primary%3ADocuments"))
        assertNull(taildropFolderFromTreeUri("content://other.provider/tree/primary%3ADocuments"))
    }

    @Test
    fun acceptsSupportedCharactersAndNormalizesOneTrailingSlash() {
        for (path in listOf("/sdcard/Download/My Folder", "/storage/emulated/0/folder._-+=,@%' /a..b")) {
            assertEquals(path, normalizeTaildropFolder(path))
            assertEquals(path, normalizeTaildropFolder("$path/"))
        }
    }

    @Test
    fun pickerResultsAlsoFollowTheSaveFolderPathRules() {
        val provider = "content://com.android.externalstorage.documents/tree/primary%3A"

        fun pickedFolder(relative: String) = taildropFolderFromTreeUri(provider + relative)?.let(::normalizeTaildropFolder)

        assertEquals("/sdcard/Download/New Folder", pickedFolder("Download%2FNew%20Folder%2F"))
        assertNull(pickedFolder("Download%2F..%2FFolder"))
        assertNull(pickedFolder("Download%2F%E7%9B%B8%E5%86%8C"))
    }

    @Test
    fun rejectsOtherRootsEmptyDotAndInvalidAsciiSegments() {
        for (path in listOf(
            "",
            "/sdcard",
            "/sdcard/",
            "/storage/emulated/0/",
            "/storage/emulated/10/Download",
            "/sdcard//x",
            "/sdcard/folder//",
            "/sdcard/folder/.",
            "/sdcard/../folder",
            "/sdcard/./",
            "/sdcard/目录",
            "/sdcard/x\n",
            "/sdcard/x\u0000",
            "/sdcard/x;",
            "/sdcard/x\"",
            " /sdcard/Download",
        )) {
            assertNull(path, normalizeTaildropFolder(path))
        }
    }
}
