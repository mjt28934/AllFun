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
}
