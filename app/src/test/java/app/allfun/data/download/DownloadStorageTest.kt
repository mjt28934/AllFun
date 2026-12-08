package app.allfun.data.download

import app.allfun.data.model.MediaKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The shared folder layout is user-visible, so it is pinned: a manga chapter and a film
 * never land in the same directory, and a title from a provider cannot escape the folder
 * through a slash or a colon in its name.
 */
class DownloadStorageTest {

    @Test
    fun `a folder grant owns the documents under it`() {
        assertTrue(
            DownloadStorage.ownsDocumentId(
                "primary:Download/AllFun",
                "primary:Download/AllFun/Manga/Naruto/page_001.jpg"
            )
        )
        // The grant's own document.
        assertTrue(
            DownloadStorage.ownsDocumentId("primary:Download/AllFun", "primary:Download/AllFun")
        )
    }

    @Test
    fun `a grant on the storage root owns everything on that volume`() {
        // Picking "internal storage" itself gives the tree id `primary:`, and its children's
        // ids continue it with no slash. Comparing against `primary:/` made every one of
        // them look foreign: deletes were refused and cleanup skipped the folder.
        assertTrue(DownloadStorage.ownsDocumentId("primary:", "primary:Download/AllFun/a.jpg"))
        assertTrue(DownloadStorage.ownsDocumentId("primary:", "primary:DCIM/x.jpg"))
    }

    @Test
    fun `a sibling folder and a differently named volume are not owned`() {
        assertFalse(
            DownloadStorage.ownsDocumentId(
                "primary:Download/AllFun",
                "primary:Download/AllFun2/secret.jpg"
            )
        )
        assertFalse(
            DownloadStorage.ownsDocumentId("primary:Download", "secondary:Download/x.jpg")
        )
        // A volume prefix must not match a longer volume name.
        assertFalse(DownloadStorage.ownsDocumentId("primary:", "primary2:x"))
    }

    @Test
    fun `an empty id owns nothing`() {
        assertFalse(DownloadStorage.ownsDocumentId("", "primary:x"))
        assertFalse(DownloadStorage.ownsDocumentId("primary:", ""))
    }

    @Test
    fun mediaKindsGetTheirOwnFolder() {
        assertEquals("Manga", DownloadStorage.folderFor(MediaKind.MANGA))
        assertEquals("Books", DownloadStorage.folderFor(MediaKind.NOVEL))
        assertEquals("Movies", DownloadStorage.folderFor(MediaKind.MOVIE))
        assertEquals("Movies", DownloadStorage.folderFor(MediaKind.SERIES))
    }

    @Test
    fun namesLosePathSeparatorsAndReservedCharacters() {
        assertEquals("Re_Zero", DownloadStorage.safeName("Re:Zero"))
        assertEquals("a_b_c_d_e_f_g_h_i_j", DownloadStorage.safeName("a/b\\c:d*e?f\"g<h>i|j"))
        assertEquals("item", DownloadStorage.safeName("   "))
    }

    @Test
    fun namesAreTrimmedToSixtyCharacters() {
        val long = "Chapter ".repeat(20)
        val safe = DownloadStorage.safeName(long)
        assertEquals(60, safe.length)
        assertFalse(safe.contains('/'))
    }

    @Test
    fun dotAndDotDotCannotEscapeTheDownloadsRoot() {
        // A provider title or chapter named `..` used to survive safeName, and
        // `File(root, "Manga/../..")` resolves above the downloads root.
        assertEquals("item", DownloadStorage.safeName("."))
        assertEquals("item", DownloadStorage.safeName(".."))
        assertEquals("item", DownloadStorage.safeName(" .. "))
        // Three dots is an ordinary name and cannot leave the folder, so it is kept.
        assertEquals("...", DownloadStorage.safeName(" ... "))
    }

    @Test
    fun aNameThatReducesToOneDotIsRejected() {
        // Only dot-only names are path segments. A title such as ".hack" is a real name and
        // must keep its dot, because that is what the user sees in the folder.
        assertEquals(".hack", DownloadStorage.safeName(".hack"))
        assertEquals("..and more", DownloadStorage.safeName("..and more"))
    }
}
