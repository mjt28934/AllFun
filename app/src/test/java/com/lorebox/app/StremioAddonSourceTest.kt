package com.lorebox.app

import com.lorebox.app.data.ChapterContent
import com.lorebox.app.data.NoStreamsException
import com.lorebox.app.data.SourceException
import com.lorebox.app.data.SourceKind
import com.lorebox.app.data.source.StremioAddonSource
import com.lorebox.app.data.source.StremioManifest
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Exercises the Stremio addon protocol client against a loopback HTTP server. */
class StremioAddonSourceTest {

    private val demoManifest = """
        {"id":"org.demo.addon","version":"1.2.3","name":"Demo Addon","description":"Streams and catalogs",
         "types":["movie","series","channel"],
         "resources":["catalog","meta","stream",{"name":"subtitles","types":["movie"]}],
         "catalogs":[
           {"type":"movie","id":"top","name":"Top Movies","extra":[{"name":"search","isRequired":false},{"name":"skip"}]},
           {"type":"series","id":"shows","name":"Shows","extra":{"search":{}}},
           {"type":"channel","id":"tv","name":"TV"}
         ],
         "idPrefixes":["tt"]}
    """.trimIndent()

    private fun source(server: TestServer, manifestJson: String = demoManifest): StremioAddonSource {
        val manifestUrl = server.base + "/manifest.json"
        return StremioAddonSource(manifestUrl, StremioManifest.parse(JSONObject(manifestJson), manifestUrl))
    }

    // ---- catalog browsing ----

    @Test
    fun `browse pages through a catalog with skip and prefixes ids with their type`() = TestServer().use { server ->
        server.json(
            "/catalog/movie/top.json",
            """
            {"metas":[
              {"id":"tt100","type":"movie","name":"First Film","poster":"/posters/100.jpg","releaseInfo":"2024","imdbRating":"7.5","description":"<p>A film</p>"},
              {"id":"tt101","type":"series","name":"A Show"},
              {"name":"No id"}
            ]}
            """.trimIndent(),
        )
        server.json("/catalog/movie/top/skip=2.json", """{"metas":[{"id":"tt102","type":"movie","name":"Second Film"}]}""")
        server.json("/catalog/movie/top/skip=3.json", """{"metas":[]}""")
        server.json("/catalog/series/shows.json", """{"cacheMaxAge":0}""")
        val source = source(server)

        val first = runBlocking { source.browse("movie|top", 1) }
        assertEquals(listOf("movie:tt100", "series:tt101"), first.items.map { it.id })
        val film = first.items[0]
        assertEquals("First Film", film.title)
        assertEquals(server.base + "/posters/100.jpg", film.coverUrl)
        assertEquals("2024 · ★ 7.5", film.subtitle)
        assertEquals("A film", film.description)
        assertEquals(SourceKind.FILM, film.kind)
        assertEquals("stremio:org.demo.addon", film.sourceId)
        val show = first.items[1]
        assertEquals("A Show", show.title)
        assertNull(show.coverUrl)
        assertEquals("Series", show.subtitle)
        assertTrue(first.hasMore)
        assertEquals(1, first.page)
        assertEquals("GET", server.requestsTo("/catalog/movie/top.json").single().method)

        // Page 2 asks for skip=<items seen so far>, and the next skip is cumulative.
        val second = runBlocking { source.browse("movie|top", 2) }
        assertEquals(listOf("movie:tt102"), second.items.map { it.id })
        assertTrue(second.hasMore)
        assertEquals(1, server.requestsTo("/catalog/movie/top/skip=2.json").size)

        // The server ran out of items: hasMore is false.
        val third = runBlocking { source.browse("movie|top", 3) }
        assertTrue(third.items.isEmpty())
        assertFalse(third.hasMore)
        assertEquals(1, server.requestsTo("/catalog/movie/top/skip=3.json").size)

        // A response without a metas array is an empty page, not an error.
        val noMetas = runBlocking { source.browse("series|shows", 1) }
        assertTrue(noMetas.items.isEmpty())
        assertFalse(noMetas.hasMore)

        // Unknown section ids fall back to the first catalog.
        val fallback = runBlocking { source.browse("does-not-exist", 1) }
        assertEquals(2, fallback.items.size)
        assertEquals(2, server.requestsTo("/catalog/movie/top.json").size)
    }

    @Test
    fun `browse returns nothing when the addon has no video catalogs`() = TestServer().use { server ->
        val source = source(
            server,
            """{"id":"no.catalogs","types":["tv"],"catalogs":[{"type":"channel","id":"tv","name":"TV"}],"resources":["catalog"]}""",
        )
        assertTrue(source.sections.isEmpty())
        val page = runBlocking { source.browse("anything", 1) }
        assertTrue(page.items.isEmpty())
        assertFalse(page.hasMore)
        assertTrue(server.requests.isEmpty())
    }

    // ---- search ----

    @Test
    fun `search queries only searchable video catalogs and de-duplicates results`() = TestServer().use { server ->
        server.json(
            "/catalog/movie/top/search=dune.json",
            """{"metas":[{"id":"tt1","type":"movie","name":"Dune"},{"id":"tt2","type":"movie","name":"Dune Two"}]}""",
        )
        server.json(
            "/catalog/series/shows/search=dune.json",
            """{"metas":[{"id":"tt2","type":"movie","name":"Dune Two"},{"id":"tt3","type":"series","name":"Dune Show"}]}""",
        )
        server.json("/catalog/movie/top/search=a+b.json", """{"metas":[]}""")
        server.json("/catalog/series/shows/search=a+b.json", """{"metas":[]}""")
        server.json("/catalog/movie/top/search=broken.json", "not json at all")
        server.json("/catalog/series/shows/search=broken.json", """{"metas":[{"id":"tt9","type":"series","name":"Still Here"}]}""")
        val source = source(server)

        // Blank queries and pages past the first never hit the network.
        assertTrue(runBlocking { source.search("   ", 1) }.items.isEmpty())
        assertTrue(runBlocking { source.search("dune", 2) }.items.isEmpty())
        assertTrue(server.requests.isEmpty())

        val merged = runBlocking { source.search("  dune  ", 1) }
        assertEquals(listOf("movie:tt1", "movie:tt2", "series:tt3"), merged.items.map { it.id })
        assertFalse(merged.hasMore)
        // Only the two searchable catalogs were asked; the channel catalog (and its
        // lack of a search extra) was not.
        assertEquals(2, server.requests.size)
        assertEquals("Dune Two", merged.items[1].title)

        // Spaces in the query are form-encoded into the catalog path.
        val spaced = runBlocking { source.search("a b", 1) }
        assertTrue(spaced.items.isEmpty())
        assertEquals(2, server.requestsTo("/catalog/movie/top/search=a+b.json").size + server.requestsTo("/catalog/series/shows/search=a+b.json").size)

        // One catalog failing doesn't sink the whole search.
        val partial = runBlocking { source.search("broken", 1) }
        assertEquals(listOf("series:tt9"), partial.items.map { it.id })
        assertEquals("Still Here", partial.items.single().title)

        // Every catalog failing surfaces the error.
        val allFailed = runCatching { runBlocking { source.search("nowhere", 1) } }.exceptionOrNull()
        assertTrue(allFailed is SourceException)
        assertEquals(404, (allFailed as SourceException).code)
    }

    // ---- detail (meta) ----

    @Test
    fun `movie meta without videos becomes a single watch chapter`() = TestServer().use { server ->
        server.json(
            "/meta/movie/tt100.json",
            """
            {"meta":{"id":"tt100","type":"movie","name":"First Film","poster":"/posters/100.jpg",
              "description":"A <b>film</b> about things.","director":"Jane Doe","releaseInfo":"2024-05-01",
              "genres":["Sci-Fi","Drama"]}}
            """.trimIndent(),
        )
        val source = source(server)

        val detail = runBlocking { source.detail("movie:tt100") }
        assertEquals("movie:tt100", detail.summary.id)
        assertEquals("First Film", detail.summary.title)
        assertEquals(server.base + "/posters/100.jpg", detail.summary.coverUrl)
        assertEquals("Jane Doe", detail.summary.author)
        assertEquals("2024-05-01", detail.summary.subtitle)
        assertEquals("A film about things.", detail.summary.description)
        assertEquals(SourceKind.FILM, detail.summary.kind)
        assertEquals("A film about things.", detail.description)
        assertEquals("Jane Doe", detail.author)
        assertEquals("Film", detail.status)
        assertEquals("2024", detail.year)
        assertEquals(listOf("Sci-Fi", "Drama"), detail.genres)
        val chapter = detail.chapters.single()
        assertEquals("tt100", chapter.id)
        assertEquals("Watch", chapter.title)
        assertEquals("Film", chapter.group)
        assertEquals(1, server.requestsTo("/meta/movie/tt100.json").size)
    }

    @Test
    fun `series meta videos become numbered chapters`() = TestServer().use { server ->
        server.json(
            "/meta/series/tt200.json",
            """
            {"meta":{"id":"tt200","type":"series","name":"A Show","poster":"https://img.example/p.jpg","logo":"/logo.png",
              "description":["Line one","Line two"],"releaseInfo":"2023–2024","imdbRating":"8.1","genres":"Drama, Mystery",
              "videos":[
                {"id":"tt200:1:1","season":1,"episode":1,"title":"Pilot","released":"2023-01-01T00:00:00Z"},
                {"id":"tt200:1:2","season":1,"episode":2,"name":"Second","released":"2023-01-08"},
                {"id":"tt200:sp1","season":0,"episode":1,"title":"Special"},
                {"id":"","title":"bad"}
              ]}}
            """.trimIndent(),
        )
        val source = source(server)

        val detail = runBlocking { source.detail("series:tt200") }
        assertEquals("series:tt200", detail.summary.id)
        assertEquals("A Show", detail.summary.title)
        assertEquals("https://img.example/p.jpg", detail.summary.coverUrl)
        assertEquals("Series · 2023–2024 · ★ 8.1", detail.summary.subtitle)
        assertEquals("Line one", detail.description)
        assertEquals("Line one", detail.summary.description)
        assertEquals("", detail.author)
        assertEquals("Series", detail.status)
        assertEquals("2023", detail.year)
        assertEquals(listOf("Drama", "Mystery"), detail.genres)

        assertEquals(listOf("tt200:1:1", "tt200:1:2", "tt200:sp1"), detail.chapters.map { it.id })
        assertEquals(listOf("Pilot", "Second", "Special"), detail.chapters.map { it.title })
        assertEquals(listOf("S1E1", "S1E2", "Ep. 1"), detail.chapters.map { it.number })
        assertEquals(listOf("2023-01-01", "2023-01-08", ""), detail.chapters.map { it.group })
        assertEquals(1, server.requestsTo("/meta/series/tt200.json").size)
    }

    @Test
    fun `meta ids containing colons stay literal in the request path`() = TestServer().use { server ->
        server.json(
            "/meta/movie/tt:100.json",
            """{"meta":{"id":"tt:100","type":"movie","name":"Colon Film","videos":[{"id":"tt:100","title":"Feature"}]}}""",
        )
        val source = source(server)

        val detail = runBlocking { source.detail("movie:tt:100") }
        assertEquals("Colon Film", detail.summary.title)
        assertEquals("movie:tt:100", detail.summary.id)
        assertEquals("Feature", detail.chapters.single().title)
        assertEquals(1, server.requestsTo("/meta/movie/tt:100.json").size)
    }

    @Test
    fun `missing meta is reported as a readable error`() = TestServer().use { server ->
        val source = source(server)
        for (id in listOf("movie:tt404", "series:tt404")) {
            val error = runCatching { runBlocking { source.detail(id) } }.exceptionOrNull()
            assertTrue("expected SourceException for $id", error is SourceException)
            assertTrue(error!!.message!!.contains("Demo Addon"))
        }
    }

    // ---- streams ----

    @Test
    fun `streams sort playable links first and explain torrents youtube and external links`() = TestServer().use { server ->
        server.json(
            "/stream/movie/tt100.json",
            """
            {"streams":[
              {"url":"https://cdn.example/noname.mp4"},
              {"infoHash":"abc123","name":"Torrentio","title":"1080p torrent"},
              {"ytId":"dQw4w9WgXcQ","name":"YouTube","title":"Trailer"},
              {"url":"https://cdn.example/direct.mp4","name":"Direct","title":"1080p direct",
               "behaviorHints":{"proxyHeaders":{"request":{"Referer":"http://ref.example","User-Agent":"Custom UA","X-Empty":""}}}},
              {"externalUrl":"https://example.com/watch","name":"Web","title":"Opens in a browser"},
              {"url":"http://insecure.example/hls.m3u8","name":"HLS","description":"Adaptive"},
              {"name":"Nothing useful"}
            ]}
            """.trimIndent(),
        )
        val source = source(server)

        val options = (runBlocking { source.chapter("movie:tt100", "tt100") } as ChapterContent.Film).streams
        assertEquals(6, options.size)

        val unnamed = options[0]
        assertEquals("https://cdn.example/noname.mp4", unnamed.url)
        assertEquals("Demo Addon", unnamed.label)
        assertEquals("", unnamed.detail)
        assertTrue(unnamed.playable)

        val direct = options[1]
        assertEquals("https://cdn.example/direct.mp4", direct.url)
        assertEquals("Direct", direct.label)
        assertEquals("1080p direct", direct.detail)
        assertEquals(mapOf("Referer" to "http://ref.example", "User-Agent" to "Custom UA"), direct.headers)
        assertNull(direct.unsupportedReason)
        assertNull(direct.externalUrl)
        assertTrue(direct.playable)

        val hls = options[2]
        assertEquals("http://insecure.example/hls.m3u8", hls.url)
        assertEquals("HLS", hls.label)
        assertEquals("Adaptive", hls.detail)
        assertTrue(hls.playable)

        val torrent = options[3]
        assertFalse(torrent.playable)
        assertEquals("", torrent.url)
        assertEquals("Torrentio", torrent.label)
        assertEquals("1080p torrent", torrent.detail)
        assertTrue(torrent.unsupportedReason!!.contains("Torrent"))
        assertNull(torrent.externalUrl)

        val youtube = options[4]
        assertFalse(youtube.playable)
        assertEquals("YouTube", youtube.label)
        assertEquals("Trailer", youtube.detail)
        assertTrue(youtube.unsupportedReason!!.contains("YouTube"))

        val external = options[5]
        assertFalse(external.playable)
        assertEquals("https://example.com/watch", external.externalUrl)
        assertEquals("", external.url)
        assertEquals("Web", external.label)
        assertEquals("Opens in a browser", external.detail)
        assertEquals("Opens in your browser", external.unsupportedReason)
    }

    @Test
    fun `series episode streams use the episode id in the path`() = TestServer().use { server ->
        server.json(
            "/stream/series/tt200:1:1.json",
            """{"streams":[{"url":"https://cdn.example/ep1.m3u8","name":"HLS","title":"Episode 1"}]}""",
        )
        server.json("/stream/movie/empty.json", """{"streams":[]}""")
        val source = source(server)

        val single = (runBlocking { source.chapter("series:tt200", "tt200:1:1") } as ChapterContent.Film).streams.single()
        assertEquals("https://cdn.example/ep1.m3u8", single.url)
        assertEquals("HLS", single.label)
        assertEquals("Episode 1", single.detail)
        assertTrue(single.playable)
        assertEquals(1, server.requestsTo("/stream/series/tt200:1:1.json").size)

        val empty = runCatching { runBlocking { source.chapter("movie:empty", "empty") } }.exceptionOrNull()
        assertTrue(empty is NoStreamsException)
        assertTrue(empty!!.message!!.contains("no playable streams"))
        assertNotNull(server.requestsTo("/stream/movie/empty.json").firstOrNull())

        // No /stream/ route at all (a catalog-only addon): also reported as no streams, not a crash.
        val missing = runCatching { runBlocking { source.chapter("movie:tt404", "tt404") } }.exceptionOrNull()
        assertTrue(missing is NoStreamsException)
        assertTrue(missing!!.message!!.contains("Demo Addon"))
        assertTrue(missing.message!!.contains("catalog add-on"))
    }

    @Test
    fun `same-named catalogs for different types get a type suffix`() = TestServer().use { server ->
        val manifest = """
            {"id":"org.demo.dup","version":"1.0.0","name":"Dup Addon","types":["movie","series"],
             "resources":["catalog"],
             "catalogs":[
               {"type":"movie","id":"top","name":"Popular"},
               {"type":"series","id":"top","name":"Popular"},
               {"type":"movie","id":"year","name":"New"}
             ]}
        """.trimIndent()
        val source = source(server, manifest)
        assertEquals(listOf("Popular · Movies", "Popular · Series", "New"), source.sections.map { it.label })
        assertEquals(listOf("movie|top", "series|top", "movie|year"), source.sections.map { it.id })
    }

    @Test
    fun `catalogs that require an extra Lorebox cannot supply are left out`() = TestServer().use { server ->
        // Shape of a real catalog addon (Cinemeta): "Popular" and "Featured" work as-is, while the
        // year and last-videos catalogs can't be requested without a genre/ids, so they are skipped.
        val manifest = """
            {"id":"org.demo.catalogs","version":"3.0.0","name":"Catalogs","types":["movie","series"],
             "resources":["catalog","meta"],"idPrefixes":["tt"],
             "catalogs":[
               {"type":"movie","id":"top","name":"Popular","extra":[{"name":"search"},{"name":"skip"}]},
               {"type":"series","id":"top","name":"Popular","extra":[{"name":"search"},{"name":"skip"}]},
               {"type":"movie","id":"year","name":"New","extra":[{"name":"genre","isRequired":true},{"name":"skip"}]},
               {"type":"series","id":"last-videos","name":"Last videos","extra":[{"name":"lastVideosIds","isRequired":true}],"extraRequired":["lastVideosIds"]},
               {"type":"movie","id":"imdbRating","name":"Featured","extra":{"skip":{}}}
             ]}
        """.trimIndent()
        val source = source(server, manifest)
        assertEquals(
            listOf("movie|top", "series|top", "movie|imdbRating"),
            source.sections.map { it.id },
        )
        assertEquals(listOf("Popular · Movies", "Popular · Series", "Featured"), source.sections.map { it.label })
    }
}
