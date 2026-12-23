package com.lorebox.app

import com.lorebox.app.data.source.lnreader.LnReaderPlugin
import com.lorebox.app.data.source.lnreader.LnReaderStore
import com.lorebox.app.data.source.lnreader.NovelHtml
import com.lorebox.app.data.source.lnreader.number
import com.lorebox.app.data.source.lnreader.text
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LnReaderStoreTest {

    private fun plugin(
        id: String,
        name: String = id,
        site: String = "https://$id.example",
        lang: String = "English",
        version: String = "1.0.0",
    ) = LnReaderPlugin(
        id = id,
        name = name,
        site = site,
        lang = lang,
        version = version,
        url = "https://raw.githubusercontent.com/lnreader/lnreader-plugins/plugins/v3.0.0/.js/src/plugins/en/$id.js",
    )

    // ---- parseIndex ----

    @Test
    fun `parses the plugin repository index`() {
        val body = """
            [
              {
                "id": "royalroad",
                "name": "Royal Road",
                "site": "https://www.royalroad.com",
                "lang": "English",
                "version": "2.3.5",
                "url": "https://raw.githubusercontent.com/lnreader/lnreader-plugins/plugins/v3.0.0/.js/src/plugins/english/royalroad.js",
                "iconUrl": "https://raw.githubusercontent.com/lnreader/lnreader-plugins/plugins/v3.0.0/icons/english/royalroad.png",
                "customCSS": "body { color: red }"
              },
              {
                "id": "no-versions",
                "name": "No Versions",
                "site": "https://example.com",
                "lang": "English",
                "url": "https://raw.githubusercontent.com/lnreader/lnreader-plugins/plugins/v0.0.0/.js/src/plugins/english/old.js"
              }
            ]
        """.trimIndent()

        val result = LnReaderStore.parseIndex(body)

        assertEquals(2, result.size)
        val royal = result[0]
        assertEquals("royalroad", royal.id)
        assertEquals("Royal Road", royal.name)
        assertEquals("https://www.royalroad.com", royal.site)
        assertEquals("English", royal.lang)
        assertEquals("2.3.5", royal.version)
        assertTrue(royal.url.endsWith("/royalroad.js"))
        assertTrue(royal.iconUrl.endsWith("/royalroad.png"))
        assertEquals("", result[1].version)
    }

    @Test
    fun `drops entries that are not installable`() {
        val body = """
            [
              { "id": "../escape", "name": "Bad id", "url": "https://example.com/a.js" },
              { "id": "has space", "name": "Bad id 2", "url": "https://example.com/a.js" },
              { "id": "", "name": "No id", "url": "https://example.com/a.js" },
              { "id": "plain-http", "name": "Insecure", "url": "http://example.com/a.js" },
              { "id": "no-url", "name": "Missing url" },
              { "id": "ok_1", "name": "", "url": "https://example.com/ok.js" },
              "not an object"
            ]
        """.trimIndent()

        val result = LnReaderStore.parseIndex(body)

        // "ok_1" survives with its id standing in for the missing name.
        assertEquals(listOf("ok_1"), result.map { it.id })
        assertEquals("ok_1", result.single().name)
        assertEquals("Other", result.single().lang)
    }

    @Test
    fun `unreadable index yields an empty list instead of throwing`() {
        assertTrue(LnReaderStore.parseIndex("").isEmpty())
        assertTrue(LnReaderStore.parseIndex("<html>rate limited</html>").isEmpty())
        assertTrue(LnReaderStore.parseIndex("{\"plugins\": []}").isEmpty())
    }

    // ---- search & language labels ----

    @Test
    fun `matches a multi-word query against name, id, site and language`() {
        val rrl = plugin("royalroad", "Royal Road", "https://www.royalroad.com")
        assertTrue(rrl.matches(""))
        assertTrue(rrl.matches("royal"))
        assertTrue(rrl.matches("royal road"))
        assertTrue(rrl.matches("ROAD royal"))
        assertTrue(rrl.matches("royalroad.com"))
        assertTrue(rrl.matches("english"))
        assertFalse(rrl.matches("royal wuxia"))
        assertFalse(rrl.matches("scribblehub"))
    }

    @Test
    fun `language labels strip direction marks and shorten multi-name values`() {
        assertEquals("English", LnReaderStore.languageLabel("English"))
        assertEquals("Español", LnReaderStore.languageLabel(" Español "))
        assertEquals("العربية", LnReaderStore.languageLabel("\u200Eالعربية"))
        assertEquals("Chinese", LnReaderStore.languageLabel("中文, 汉语, 漢語"))
        assertEquals("Korean", LnReaderStore.languageLabel("조선말, 한국어"))
        assertEquals("Multi-language", LnReaderStore.languageLabel("Multi"))
        assertEquals("Other", LnReaderStore.languageLabel(""))
        assertEquals("Other", LnReaderStore.languageLabel(" \u200E "))
    }

    // ---- filter ----

    @Test
    fun `filter narrows by query and language with installed plugins first`() {
        val all = listOf(
            plugin("zeta", "Zeta Tales", "https://zeta.example", "English"),
            plugin("alpha", "Alpha Tales", "https://alpha.example", "English"),
            plugin("beta", "Beta Tales", "https://beta.example", "Español"),
            plugin("omega", "Omega Tales", "https://omega.example", "English"),
        )

        assertEquals(listOf("alpha", "beta", "omega", "zeta"), LnReaderStore.filter(all, "", null).map { it.id })
        assertEquals(
            listOf("omega", "zeta", "alpha", "beta"),
            LnReaderStore.filter(all, "tales", null, installed = setOf("zeta", "omega")).map { it.id },
        )
        assertEquals(listOf("beta"), LnReaderStore.filter(all, "", "Español").map { it.id })
        assertEquals(listOf("omega"), LnReaderStore.filter(all, "omega", "English").map { it.id })
        assertTrue(LnReaderStore.filter(all, "no such thing", null).isEmpty())
        // "English" the display name is searchable, but the language filter is exact on the repository value.
        assertEquals(listOf("beta"), LnReaderStore.filter(all, "español", null).map { it.id })
        assertTrue(LnReaderStore.filter(all, "tales", "Multi").isEmpty())
    }

    @Test
    fun `available languages are ordered by plugin count then label`() {
        val all = listOf(
            plugin("a", lang = "Español"),
            plugin("b", lang = "English"),
            plugin("c", lang = "English"),
            plugin("d", lang = "\u200Eالعربية"),
            plugin("e", lang = "Multi"),
            plugin("f", lang = "English"),
        )

        assertEquals(listOf("English", "Español", "Multi", "\u200Eالعربية"), LnReaderStore.availableLanguages(all))
    }

    // ---- chapter HTML → reader text ----

    @Test
    fun `chapter html becomes paragraphs without scripts, styles or images`() {
        val html = """
            <div class="chapter-content">
              <script>window.ads = 1</script>
              <style>.ad { display: none }</style>
              <p>First   paragraph with <em>inline</em> tags and&nbsp;spaces.</p>
              <p>Second paragraph.<br>New line inside it.</p>
              <img src="ad.png" alt="ad">
              <noscript>Enable JavaScript</noscript>
              <p>   </p>
              <p>Third paragraph after an empty one.</p>
            </div>
        """.trimIndent()

        val text = NovelHtml.toText(html)

        assertEquals(
            "First paragraph with inline tags and spaces.\n\n" +
                "Second paragraph.\nNew line inside it.\n\n" +
                "Third paragraph after an empty one.",
            text,
        )
    }

    @Test
    fun `chapter html keeps headings, quotes, list items and safe links as plain paragraphs`() {
        val html = """
            <h2>Chapter 12</h2>
            <p>Some dialog.</p>
            <blockquote>“A quote.”</blockquote>
            <ul><li>One</li><li>Two</li></ul>
            <p>See <a href="https://example.com/ad">this link</a> for more.</p>
            <button>Next chapter</button>
            <nav>Home · Library</nav>
        """.trimIndent()

        val text = NovelHtml.toText(html)

        assertEquals(
            listOf("Chapter 12", "Some dialog.", "“A quote.”", "One", "Two", "See this link for more.").joinToString("\n\n"),
            text,
        )
        assertFalse(text.contains("<"))
        assertFalse(text.contains("Next chapter"))
        assertFalse(text.contains("Library"))
    }

    @Test
    fun `empty or textless chapter html yields blank text so the host can report it`() {
        assertEquals("", NovelHtml.toText(""))
        assertEquals("", NovelHtml.toText("   \n  "))
        assertEquals("", NovelHtml.toText("<div><script>only()</script><img src=x></div>"))
        // A blank line already in the text still reads as a paragraph break after normalising.
        assertEquals("Plain text\n\nchapter.", NovelHtml.toText("  Plain   text\n\n\nchapter.  "))
    }

    // ---- lenient JSON field readers ----

    @Test
    fun `text reads trimmed strings and numbers and ignores json nulls`() {
        val obj = JSONObject()
            .put("name", "  Royal Road  ")
            .put("num", 5)
            .put("blank", "   ")
            .put("literalNull", "null")
            .put("jsonNull", JSONObject.NULL)
            .put("flag", true)
            .put("obj", JSONObject().put("a", 1))

        assertEquals("Royal Road", obj.text("name"))
        assertEquals("5", obj.text("num"))
        assertNull(obj.text("blank"))
        assertNull(obj.text("literalNull"))
        assertNull(obj.text("jsonNull"))
        assertNull(obj.text("flag"))
        assertNull(obj.text("obj"))
        assertNull(obj.text("missing"))
    }

    @Test
    fun `number reads numeric values sent as numbers or strings`() {
        val obj = JSONObject()
            .put("int", 12)
            .put("decimal", 3.5)
            .put("str", " 7.25 ")
            .put("empty", "")
            .put("bad", "chapter one")
            .put("jsonNull", JSONObject.NULL)
            .put("flag", true)

        assertEquals(12.0, obj.number("int")!!, 0.0)
        assertEquals(3.5, obj.number("decimal")!!, 0.0)
        assertEquals(7.25, obj.number("str")!!, 0.0)
        assertNull(obj.number("empty"))
        assertNull(obj.number("bad"))
        assertNull(obj.number("jsonNull"))
        assertNull(obj.number("flag"))
        assertNull(obj.number("missing"))
    }
}
