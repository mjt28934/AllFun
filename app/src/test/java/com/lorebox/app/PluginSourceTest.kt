package com.lorebox.app

import com.lorebox.app.data.ChapterContent
import com.lorebox.app.data.SourceException
import com.lorebox.app.data.SourceKind
import com.lorebox.app.data.source.PluginManifest
import com.lorebox.app.data.source.PluginSource
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Exercises the Lorebox plugin protocol against a loopback HTTP server. */
class PluginSourceTest {

    private val demoManifest = """
        {"id":"demo","name":"Demo Plugin","kind":"comic","version":"0.1","description":"A demo plugin",
         "sections":[{"id":"popular","label":"Popular"},{"id":"latest","label":"Latest"}],
         "capabilities":["browse","search"]}
    """.trimIndent()

    private fun source(server: TestServer, manifestJson: String = demoManifest) =
        PluginSource(server.base + "/", PluginManifest.parse(JSONObject(manifestJson)))

    // ---- browse ----

    @Test
    fun `browse resolves relative covers cleans html and skips items without ids`() = TestServer().use { server ->
        server.route("/browse") { req ->
            when (req.param("section")) {
                "popular" -> 200 to """
                    {"items":[
                      {"id":"a","title":"Alpha","cover":"/covers/a.jpg","author":"Ann","subtitle":"A <i>space</i> opera","description":"<b>Bold</b> text<br/>Second line"},
                      {"id":"","title":"No id"},
                      {"id":"b","title":"Beta","coverUrl":"https://cdn.example/b.png"},
                      {"id":"c"}
                    ],"hasMore":true}
                """.trimIndent()
                "empty" -> 200 to """{"items":[],"hasMore":true}"""
                "broken" -> 200 to """<html>not json</html>"""
                else -> 404 to "{}"
            }
        }
        val source = source(server)

        val first = runBlocking { source.browse("popular", 1) }
        assertEquals(listOf("a", "b", "c"), first.items.map { it.id })
        assertEquals(3, first.items.size)
        val alpha = first.items[0]
        assertEquals("Alpha", alpha.title)
        assertEquals(server.base + "/covers/a.jpg", alpha.coverUrl)
        assertEquals("Ann", alpha.author)
        assertEquals("A space opera", alpha.subtitle)
        assertEquals("Bold text\nSecond line", alpha.description)
        assertEquals(SourceKind.COMIC, alpha.kind)
        assertEquals("plugin:demo", alpha.sourceId)
        assertEquals("https://cdn.example/b.png", first.items[1].coverUrl)
        assertNull(first.items[2].coverUrl)
        assertEquals("Untitled", first.items[2].title)
        assertTrue(first.hasMore)
        assertEquals(1, first.page)

        val request = server.requestsTo("/browse").single()
        assertEquals("popular", request.param("section"))
        assertEquals("1", request.param("page"))
        assertEquals("GET", request.method)

        // Second page asks for page=2.
        runBlocking { source.browse("popular", 2) }
        assertEquals("2", server.requestsTo("/browse").last().param("page"))

        // A server claiming more pages with nothing to show reports no more pages.
        val empty = runBlocking { source.browse("empty", 1) }
        assertTrue(empty.items.isEmpty())
        assertFalse(empty.hasMore)

        // A non-JSON body becomes a readable error, not a crash.
        val broken = runCatching { runBlocking { source.browse("broken", 1) } }.exceptionOrNull()
        assertTrue(broken is SourceException)

        // HTTP errors keep their status code.
        val missing = runCatching { runBlocking { source.browse("nope", 1) } }.exceptionOrNull()
        assertTrue(missing is SourceException)
        assertEquals(404, (missing as SourceException).code)
        assertTrue(missing.message!!.contains("wasn't found"))
    }

    // ---- search ----

    @Test
    fun `search encodes the query and accepts results arrays and data uris`() = TestServer().use { server ->
        server.json(
            "/search",
            """{"results":[{"id":"r1","title":"Result","cover":"data:image/png;base64,AAAA"},{"id":"r2","title":"Two","coverUrl":"/c/2.png"}]}""",
        )
        val source = source(server)

        // Blank queries never hit the network.
        val blank = runBlocking { source.search("   ", 1) }
        assertTrue(blank.items.isEmpty())
        assertFalse(blank.hasMore)
        assertTrue(server.requests.isEmpty())

        val paged = runBlocking { source.search("  sp ace&x  ", 1) }
        assertEquals(listOf("r1", "r2"), paged.items.map { it.id })
        assertEquals("data:image/png;base64,AAAA", paged.items[0].coverUrl)
        assertEquals(server.base + "/c/2.png", paged.items[1].coverUrl)
        assertFalse(paged.hasMore)

        val request = server.requestsTo("/search").single()
        assertEquals("q=sp+ace%26x&page=1", request.rawQuery)
    }

    // ---- detail ----

    @Test
    fun `detail reads the nested and flat series forms`() = TestServer().use { server ->
        server.route("/series/s1") {
            200 to """
                {"series":{"id":"s1","title":"Alpha","cover":"/c/a.jpg"},
                 "description":"About <i>Alpha</i> &amp; friends.","author":"Ann","artist":"Art","status":"Ongoing","year":"2024",
                 "genres":["Action"," Adventure ",""],
                 "chapters":[
                   {"id":"c1","title":"Chapter 1","number":"1","group":"Scan A","pages":20,"publishedAt":1700000000000},
                   {"id":"c2","title":""},
                   {"id":"","title":"bad"}
                 ]}
            """.trimIndent()
        }
        server.route("/series/s2") {
            200 to """{"id":"s2","title":"Beta","description":"Flat <b>form</b>","chapters":[{"id":"x1","title":"Only","durationSec":95}]}"""
        }
        val source = source(server)

        val detail = runBlocking { source.detail("s1") }
        assertEquals("s1", detail.summary.id)
        assertEquals("Alpha", detail.summary.title)
        assertEquals(server.base + "/c/a.jpg", detail.summary.coverUrl)
        assertEquals("About Alpha & friends.", detail.description)
        assertEquals("About Alpha & friends.", detail.summary.description)
        assertEquals("Ann", detail.author)
        assertEquals("Art", detail.artist)
        assertEquals("Ongoing", detail.status)
        assertEquals("2024", detail.year)
        assertEquals(listOf("Action", "Adventure"), detail.genres)
        assertEquals(listOf("c1", "c2"), detail.chapters.map { it.id })
        val c1 = detail.chapters[0]
        assertEquals("Chapter 1", c1.title)
        assertEquals("1", c1.number)
        assertEquals("Scan A", c1.group)
        assertEquals(20, c1.pages)
        assertEquals(1_700_000_000_000L, c1.publishedAt)
        assertEquals(0L, c1.durationSec)
        val c2 = detail.chapters[1]
        assertEquals("Chapter 2", c2.title)
        assertEquals("", c2.number)
        assertEquals(0L, c2.durationSec)

        // Flat form: the series fields sit at the top level.
        val flat = runBlocking { source.detail("s2") }
        assertEquals("s2", flat.summary.id)
        assertEquals("Beta", flat.summary.title)
        assertNull(flat.summary.coverUrl)
        assertEquals("Flat form", flat.description)
        assertEquals("Flat form", flat.summary.description)
        assertEquals("x1", flat.chapters.single().id)
        assertEquals(95L, flat.chapters.single().durationSec)
        assertTrue(flat.genres.isEmpty())
        assertEquals("", flat.author)
    }

    // ---- chapters: comic ----

    @Test
    fun `comic chapters resolve pages and keep per-page headers`() = TestServer().use { server ->
        server.route("/chapter") { req ->
            when (req.param("chapter")) {
                "c1" -> 200 to """
                    {"type":"Comic","pages":["/p/1.jpg",{"url":"p/2.jpg","headers":{"Referer":"http://ref.example","X-Empty":""}},{"url":"https://img.example/3.jpg?x=1"},42,""]}
                """.trimIndent()
                "empty" -> 200 to """{"type":"comic","pages":[]}"""
                "blank" -> 200 to """{"type":"comic","pages":[""," "]}"""
                else -> 404 to "{}"
            }
        }
        val source = source(server)

        val content = runBlocking { source.chapter("s1", "c1") } as ChapterContent.Comic
        assertEquals(3, content.pages.size)
        assertEquals(server.base + "/p/1.jpg", content.pages[0].url)
        assertTrue(content.pages[0].headers.isEmpty())
        assertEquals(server.base + "/p/2.jpg", content.pages[1].url)
        assertEquals(mapOf("Referer" to "http://ref.example"), content.pages[1].headers)
        assertEquals("https://img.example/3.jpg?x=1", content.pages[2].url)
        assertTrue(content.pages[2].headers.isEmpty())

        val request = server.requestsTo("/chapter").first()
        assertEquals("s1", request.param("series"))
        assertEquals("c1", request.param("chapter"))

        val empty = runCatching { runBlocking { source.chapter("s1", "empty") } }.exceptionOrNull()
        assertTrue(empty is SourceException)
        assertTrue(empty!!.message!!.contains("no pages"))

        val blank = runCatching { runBlocking { source.chapter("s1", "blank") } }.exceptionOrNull()
        assertTrue(blank is SourceException)
    }

    // ---- chapters: novel ----

    @Test
    fun `novel chapters turn single newlines into paragraphs`() = TestServer().use { server ->
        server.route("/chapter") { req ->
            when (req.param("chapter")) {
                "multi" -> 200 to """
                    {"type":"novel","chapters":[
                      {"title":"Part One","text":"Line one\nLine two\nLine three"},
                      {"title":"","text":"Second\r\n\r\nPara two"}
                    ]}
                """.trimIndent()
                "flat" -> 200 to """{"type":"novel","title":"Only","text":"Hello\n\nWorld"}"""
                "blank" -> 200 to """{"type":"novel","text":"   "}"""
                else -> 404 to "{}"
            }
        }
        val source = source(server)

        val multi = runBlocking { source.chapter("n1", "multi") } as ChapterContent.Novel
        assertEquals(listOf("Part One", "Chapter 2"), multi.chapters.map { it.title })
        assertEquals("Line one\n\nLine two\n\nLine three", multi.chapters[0].text)
        assertEquals("Second\n\nPara two", multi.chapters[1].text)

        val flat = runBlocking { source.chapter("n1", "flat") } as ChapterContent.Novel
        assertEquals(1, flat.chapters.size)
        assertEquals("Only", flat.chapters[0].title)
        assertEquals("Hello\n\nWorld", flat.chapters[0].text)

        val blank = runCatching { runBlocking { source.chapter("n1", "blank") } }.exceptionOrNull()
        assertTrue(blank is SourceException)
        assertTrue(blank!!.message!!.contains("no readable text"))
    }

    // ---- chapters: streams ----

    @Test
    fun `stream chapters keep direct links headers and explain unsupported ones`() = TestServer().use { server ->
        server.route("/chapter") { req ->
            when (req.param("chapter")) {
                "movie" -> 200 to """
                    {"type":"stream","streams":[
                      {"url":"/v/movie.mp4","label":"720p","detail":"Direct file","headers":{"Referer":"http://ref.example","X-Empty":""}},
                      {"url":"https://cdn.example/1080.mp4","label":"1080p"},
                      {"url":"","externalUrl":"https://example.com/watch","label":"Web","detail":"On the web"},
                      {"url":"/x.mp4","unsupportedReason":"Needs a login","label":"Locked"},
                      {"label":"Nowhere"},
                      {}
                    ]}
                """.trimIndent()
                "single" -> 200 to """{"type":"video","url":"https://cdn.example/one.mp4","label":"Source"}"""
                "none" -> 200 to """{"type":"film","streams":[]}"""
                "mystery" -> 200 to """{"type":"podcast"}"""
                else -> 404 to "{}"
            }
        }
        val source = source(server)

        val options = (runBlocking { source.chapter("f1", "movie") } as ChapterContent.Film).streams
        assertEquals(6, options.size)

        val direct = options[0]
        assertEquals(server.base + "/v/movie.mp4", direct.url)
        assertEquals("720p", direct.label)
        assertEquals("Direct file", direct.detail)
        assertEquals(mapOf("Referer" to "http://ref.example"), direct.headers)
        assertNull(direct.unsupportedReason)
        assertNull(direct.externalUrl)
        assertTrue(direct.playable)

        val absolute = options[1]
        assertEquals("https://cdn.example/1080.mp4", absolute.url)
        assertTrue(absolute.headers.isEmpty())
        assertTrue(absolute.playable)

        val external = options[2]
        assertEquals("https://example.com/watch", external.externalUrl)
        assertFalse(external.playable)
        assertEquals("Opens in your browser", external.unsupportedReason)
        assertEquals("", external.url)

        val locked = options[3]
        assertFalse(locked.playable)
        assertEquals("Needs a login", locked.unsupportedReason)
        assertEquals(server.base + "/x.mp4", locked.url)
        assertNull(locked.externalUrl)

        val nowhere = options[4]
        assertFalse(nowhere.playable)
        assertNotNull(nowhere.unsupportedReason)
        assertEquals("Nowhere", nowhere.label)
        assertNull(nowhere.externalUrl)

        // No url, no externalUrl: listed as unsupported with the default label.
        val bare = options[5]
        assertFalse(bare.playable)
        assertNotNull(bare.unsupportedReason)
        assertEquals("Stream", bare.label)
        assertEquals("", bare.url)

        // A single top-level stream object works for the film/video alias types.
        val single = (runBlocking { source.chapter("f1", "single") } as ChapterContent.Film).streams.single()
        assertEquals("https://cdn.example/one.mp4", single.url)
        assertEquals("Source", single.label)
        assertTrue(single.playable)

        val none = runCatching { runBlocking { source.chapter("f1", "none") } }.exceptionOrNull()
        assertTrue(none is SourceException)
        assertTrue(none!!.message!!.contains("no stream"))

        val mystery = runCatching { runBlocking { source.chapter("f1", "mystery") } }.exceptionOrNull()
        assertTrue(mystery is SourceException)
        assertTrue(mystery!!.message!!.contains("unknown chapter type"))
    }
}
