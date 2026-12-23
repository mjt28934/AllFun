package com.lorebox.app

import com.lorebox.app.data.ComicArchive
import com.lorebox.app.data.EpubParser
import com.lorebox.app.data.Formats
import com.lorebox.app.data.HtmlText
import com.lorebox.app.data.ImportType
import com.lorebox.app.data.TxtParser
import com.lorebox.app.data.source.prettyEpisodeTitle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.Charset

class TextAndFormatTest {

    // ---- Formats ----

    @Test
    fun `classifies supported formats case-insensitively`() {
        assertEquals(ImportType.COMIC_ARCHIVE, Formats.classify("Vol.1.CBZ").type)
        assertEquals(ImportType.COMIC_ARCHIVE, Formats.classify("pages.zip").type)
        assertEquals(ImportType.PDF, Formats.classify("book.pdf").type)
        assertEquals(ImportType.IMAGE, Formats.classify("cover.JPEG").type)
        assertEquals(ImportType.EPUB, Formats.classify("novel.epub").type)
        assertEquals(ImportType.TEXT, Formats.classify("notes.txt").type)
        assertEquals(ImportType.VIDEO, Formats.classify("episode.mkv").type)
        assertEquals(ImportType.VIDEO, Formats.classify("clip.M2TS").type)
    }

    @Test
    fun `rejects unknown and missing extensions`() {
        assertEquals(ImportType.UNSUPPORTED, Formats.classify("comic.cbr").type)
        assertEquals(ImportType.UNSUPPORTED, Formats.classify("book.mobi").type)
        assertEquals(ImportType.UNSUPPORTED, Formats.classify("README").type)
        assertEquals(ImportType.UNSUPPORTED, Formats.classify("trailing.").type)
        assertFalse(Formats.isSupported("movie.avi"))
        assertTrue(Formats.isSupported("movie.mp4"))
    }

    @Test
    fun `unsupported messages give a next step`() {
        assertTrue(Formats.unsupportedMessage("x.cbr").contains("CBZ"))
        assertTrue(Formats.unsupportedMessage("x.azw3").contains("EPUB"))
        assertTrue(Formats.unsupportedMessage("x.avi").contains("MP4"))
        assertTrue(Formats.unsupportedMessage("Makefile").contains("extension"))
    }

    @Test
    fun `title from filename cleans separators`() {
        assertEquals("My Cool Manga [v2]", Formats.titleFromFileName("My_Cool_Manga [v2].cbz"))
        assertEquals("Untitled", Formats.titleFromFileName(".cbz"))
        assertEquals("Chapter 1", Formats.titleFromFileName("Chapter  1.txt"))
    }

    // ---- ComicArchive ----

    @Test
    fun `natural ordering puts page 2 before page 10`() {
        val names = listOf("p10.jpg", "p2.jpg", "p1.jpg", "p02.jpg", "P3.png")
        assertEquals(listOf("p1.jpg", "p2.jpg", "p02.jpg", "P3.png", "p10.jpg"), ComicArchive.pageEntries(names))
    }

    @Test
    fun `filters junk entries from comic archives`() {
        val entries = listOf(
            "chapter1/001.jpg",
            "chapter1/",
            "__MACOSX/chapter1/._001.jpg",
            "chapter1/.hidden.png",
            "chapter1/notes.txt",
            "chapter1/cover.webp",
            "chapter1/noext",
        )
        assertEquals(listOf("chapter1/001.jpg", "chapter1/cover.webp"), ComicArchive.pageEntries(entries))
    }

    @Test
    fun `handles large page numbers without overflow`() {
        val big = listOf("p99999999999999999999.jpg", "p100000000000000000000.jpg", "p2.jpg")
        assertEquals(listOf("p2.jpg", "p99999999999999999999.jpg", "p100000000000000000000.jpg"), ComicArchive.pageEntries(big))
    }

    // ---- TxtParser ----

    @Test
    fun `splits txt into chapters on english and chinese headings`() {
        val text = """
            Some intro text.

            Chapter 1 - The Beginning
            It was a dark and stormy night.

            Chapter 2: The Middle
            Things happened.

            第三章 风云再起
            接下来的故事。
        """.trimIndent()
        val chapters = TxtParser.parse(text)
        assertEquals(listOf("Opening", "Chapter 1 - The Beginning", "Chapter 2: The Middle", "第三章 风云再起"), chapters.map { it.title })
        assertEquals("It was a dark and stormy night.", chapters[1].text)
        assertEquals("接下来的故事。", chapters[3].text)
    }

    @Test
    fun `chunks long text without headings`() {
        val paragraph = "Lorem ipsum dolor sit amet. ".repeat(20).trim()
        val text = (1..10).joinToString("\n\n") { paragraph }
        val chapters = TxtParser.parse(text, chunkSize = 600)
        assertTrue(chapters.size > 1)
        assertEquals("Part 1", chapters.first().title)
        assertTrue(chapters.all { it.text.length <= 700 })
    }

    @Test
    fun `blank text yields no chapters`() {
        assertTrue(TxtParser.parse("   \n\n  ").isEmpty())
    }

    @Test
    fun `decodes utf8 with bom, utf16, and gb18030`() {
        val utf8 = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + "Hello 世界".toByteArray(Charsets.UTF_8)
        assertEquals("Hello 世界", TxtParser.decode(utf8))

        val utf16 = byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + "Hi there".toByteArray(Charsets.UTF_16LE)
        assertEquals("Hi there", TxtParser.decode(utf16))

        val gb = "第一章 开始".toByteArray(Charset.forName("GB18030"))
        assertEquals("第一章 开始", TxtParser.decode(gb))
    }

    // ---- HtmlText ----

    @Test
    fun `html converts to paragraphs and drops scripts`() {
        val html = """
            <html><head><title>Ignore</title><style>p{color:red}</style></head>
            <body><h1>Chapter One</h1><p>Hello <b>world</b>.</p><script>alert(1)</script>
            <p>Line one<br/>Line two&nbsp;&amp; more</p></body></html>
        """.trimIndent()
        val paragraphs = HtmlText.toParagraphs(html)
        assertEquals(listOf("Chapter One", "Hello world.", "Line one", "Line two & more"), paragraphs)
        assertEquals("Chapter One", HtmlText.firstHeading(html))
    }

    @Test
    fun `decodes named and numeric entities`() {
        assertEquals("A & B < C > D", HtmlText.decodeEntities("A &amp; B &lt; C &gt; D"))
        assertEquals("café — “yes”…", HtmlText.decodeEntities("caf&eacute; &mdash; &ldquo;yes&rdquo;&hellip;"))
        assertEquals("A→B", HtmlText.decodeEntities("A&#8594;B"))
        assertEquals("A→B", HtmlText.decodeEntities("A&#x2192;B"))
        assertEquals("&bogus;", HtmlText.decodeEntities("&bogus;"))
        assertNull(HtmlText.firstHeading("<p>no heading</p>"))
    }

    // ---- EpubParser path handling ----

    @Test
    fun `resolves epub hrefs relative to the opf folder`() {
        assertEquals("OEBPS/Text/ch1.xhtml", EpubParser.resolvePath("OEBPS", "Text/ch1.xhtml"))
        assertEquals("OEBPS/ch1.xhtml", EpubParser.resolvePath("OEBPS/Text", "../ch1.xhtml"))
        assertEquals("OEBPS/Text/ch 1.xhtml", EpubParser.resolvePath("OEBPS", "Text/ch%201.xhtml#top"))
        assertEquals("root.xhtml", EpubParser.resolvePath("OEBPS", "/root.xhtml?x=1"))
        assertEquals("OEBPS/Text/ch1.xhtml", EpubParser.resolvePath("OEBPS", "./Text/ch1.xhtml"))
    }

    // ---- Internet Archive episode titles ----

    @Test
    fun `pretty-prints archive episode titles`() {
        assertEquals("S01E01 · Enterthe Lone Ranger", prettyEpisodeTitle("s01e01 EntertheLoneRanger"))
        assertEquals("S01E03 · The Lone Rangers Triumph", prettyEpisodeTitle("s01e03TheLoneRangersTriumph"))
        assertEquals("S02E12 · Warhorse", prettyEpisodeTitle("S02E12_Warhorse"))
        assertEquals("S01E06", prettyEpisodeTitle("s01e06"))
        assertEquals("S01E11 · Episode", prettyEpisodeTitle("s1e11 Episode"))
        assertEquals("His Girl Friday (1940)", prettyEpisodeTitle("His Girl Friday (1940)"))
        assertEquals("", prettyEpisodeTitle("   "))
    }
}
