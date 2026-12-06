package app.allfun.data.download

import app.allfun.data.model.MediaKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/**
 * The shared folder layout is user-visible, so it is pinned: a manga chapter and a film
 * never land in the same directory, and a title from a provider cannot escape the folder
 * through a slash or a colon in its name.
 */
class DownloadStorageTest {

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
