package app.allfun.ui.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Where a page's bytes are read from decides whether it is free to slice. These cover the
 * distinction that is easy to get wrong: a `content://` download is not a path, a `file://`
 * URI is, and an imported Windows path is a path rather than a one-letter protocol.
 */
class PageSourceTest {

    @Test
    fun `a downloaded page is a content uri`() {
        val source = PageSource.of("content://com.android.externalstorage.documents/tree/x/document/x")
        assertEquals(PageSource.Kind.CONTENT, source.kind)
    }

    @Test
    fun `a web page is fetched`() {
        assertEquals(PageSource.Kind.HTTP, PageSource.of("https://cdn.example/manga/01.jpg").kind)
        assertEquals(PageSource.Kind.HTTP, PageSource.of("http://cdn.example/manga/01.jpg").kind)
    }

    @Test
    fun `a file uri keeps its path`() {
        val source = PageSource.of("file:///storage/emulated/0/Comics/01.jpg")
        assertEquals(PageSource.Kind.FILE, source.kind)
        assertEquals("/storage/emulated/0/Comics/01.jpg", source.path)
    }

    @Test
    fun `an imported windows path is a path, not a protocol`() {
        // A single-letter scheme is a drive letter. Reading this as a URL would ask the
        // network for a local file and leave the page blank.
        val source = PageSource.of("C:\\Comics\\01.jpg")
        assertEquals(PageSource.Kind.FILE, source.kind)
        assertEquals("C:\\Comics\\01.jpg", source.path)
    }

    @Test
    fun `an unix path is a path`() {
        val source = PageSource.of("/sdcard/Comics/01.jpg")
        assertEquals(PageSource.Kind.FILE, source.kind)
        assertEquals("/sdcard/Comics/01.jpg", source.path)
    }

    @Test
    fun `a content uri has no file path to read`() {
        val source = PageSource.of("content://provider/document/1")
        assertNull(source.path)
    }
}
