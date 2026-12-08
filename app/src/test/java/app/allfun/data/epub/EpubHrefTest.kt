package app.allfun.data.epub

import org.junit.Assert.assertEquals
import org.junit.Test

class EpubHrefTest {

    @Test
    fun `percent escapes become the file name the archive holds`() {
        assertEquals("Chapter 1.xhtml", EpubHref.decode("Chapter%201.xhtml"))
        assertEquals("Amélie.xhtml", EpubHref.decode("Am%C3%A9lie.xhtml"))
        assertEquals("50% off.xhtml", EpubHref.decode("50%25%20off.xhtml"))
    }

    @Test
    fun `a multi byte escape decodes as one character`() {
        // `%C3%A9` is `é` only when the bytes are decoded together as UTF-8.
        assertEquals("Café.xhtml", EpubHref.decode("Caf%C3%A9.xhtml"))
        assertEquals("日本語.xhtml", EpubHref.decode("%E6%97%A5%E6%9C%AC%E8%AA%9E.xhtml"))
    }

    @Test
    fun `a plus is a plus and not a space`() {
        // URLDecoder would turn this into "Chapter 1 2.xhtml" and miss the real file.
        assertEquals("Chapter 1+2.xhtml", EpubHref.decode("Chapter%201+2.xhtml"))
    }

    @Test
    fun `a malformed escape is kept literally`() {
        assertEquals("100% sure.xhtml", EpubHref.decode("100% sure.xhtml"))
        assertEquals("%zz.xhtml", EpubHref.decode("%zz.xhtml"))
        assertEquals("end%2", EpubHref.decode("end%2"))
    }

    @Test
    fun `an href without escapes is returned unchanged`() {
        assertEquals("text/chapter-01.xhtml", EpubHref.decode("text/chapter-01.xhtml"))
    }
}
