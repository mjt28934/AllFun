package app.allfun.data.importer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Page order and page selection for a CBZ.
 *
 * Both are silent when wrong: a chapter still opens with the pages shuffled, and an archive
 * with three thumbnails still imports as a title. So the two rules are pinned here rather than
 * discovered by a reader halfway through a volume.
 */
class ComicArchiveTest {

    @Test
    fun `pages sort by number, not by text`() {
        val pages = ComicArchive.pages(
            listOf("page10.jpg", "page2.jpg", "page1.jpg", "page100.jpg")
        )
        assertEquals(
            listOf("page1.jpg", "page2.jpg", "page10.jpg", "page100.jpg"),
            pages
        )
    }

    @Test
    fun `padded names keep their order`() {
        val pages = ComicArchive.pages(listOf("003.jpg", "001.jpg", "002.jpg"))
        assertEquals(listOf("001.jpg", "002.jpg", "003.jpg"), pages)
    }

    @Test
    fun `a leading zero run does not tie with the bare number`() {
        // Sorting these as equal would leave the order up to the sort's stability. The
        // direction is arbitrary but must not depend on the device, so it is asserted.
        assertTrue(ComicArchive.naturalCompare("01.jpg", "1.jpg") != 0)
        assertTrue(ComicArchive.naturalCompare("01.jpg", "1.jpg") > 0)
        assertTrue(ComicArchive.naturalCompare("1.jpg", "01.jpg") < 0)
    }

    @Test
    fun `only image entries are pages`() {
        val pages = ComicArchive.pages(
            listOf(
                "001.jpg",
                "ComicInfo.xml",
                "Thumbs.db",
                "__MACOSX/._001.jpg",
                "subdir/",
                ".DS_Store",
                "002.PNG"
            )
        )
        assertEquals(listOf("001.jpg", "002.PNG"), pages)
    }

    @Test
    fun `a directory entry that looks like an image is not a page`() {
        assertFalse(ComicArchive.isPage("chapter/"))
        assertFalse(ComicArchive.isPage("chapter\\"))
        assertTrue(ComicArchive.isPage("chapter/1.jpg"))
    }

    @Test
    fun `extension matching ignores case`() {
        assertTrue(ComicArchive.isPage("001.JPEG"))
        assertTrue(ComicArchive.isPage("001.WebP"))
        assertFalse(ComicArchive.isPage("001.txt"))
        assertFalse(ComicArchive.isPage("noextension"))
    }

    @Test
    fun `pages in different folders do not interleave`() {
        val pages = ComicArchive.pages(
            listOf(
                "chapter 10/1.jpg",
                "chapter 2/2.jpg",
                "chapter 2/1.jpg",
                "chapter 10/2.jpg"
            )
        )
        assertEquals(
            listOf(
                "chapter 2/1.jpg",
                "chapter 2/2.jpg",
                "chapter 10/1.jpg",
                "chapter 10/2.jpg"
            ),
            pages
        )
    }

    @Test
    fun `an empty archive has no pages`() {
        assertTrue(ComicArchive.pages(emptyList()).isEmpty())
        assertTrue(ComicArchive.pages(listOf("ComicInfo.xml", "Thumbs.db")).isEmpty())
    }

    @Test
    fun `a very long digit run is compared by length instead of overflowing`() {
        val small = "9".repeat(20) + ".jpg"
        val large = "1" + "0".repeat(30) + ".jpg"
        assertTrue(ComicArchive.naturalCompare(small, large) < 0)
    }

    @Test
    fun `comparison is stable for identical names`() {
        assertEquals(0, ComicArchive.naturalCompare("001.jpg", "001.jpg"))
    }

    @Test
    fun `case differences do not reorder a chapter`() {
        assertEquals(0, ComicArchive.naturalCompare("Page.JPG", "page.jpg"))
    }
}
