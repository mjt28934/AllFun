package com.lorebox.app

import com.lorebox.app.data.SectionInfo
import com.lorebox.app.data.SourceException
import com.lorebox.app.data.SourceKind
import com.lorebox.app.data.SourceOrigin
import com.lorebox.app.data.library.ChapterState
import com.lorebox.app.data.library.SeriesEntry
import com.lorebox.app.data.seriesKey
import com.lorebox.app.data.source.InstalledAddon
import com.lorebox.app.data.source.PluginManifest
import com.lorebox.app.data.source.PluginSource
import com.lorebox.app.data.source.StremioAddonSource
import com.lorebox.app.data.source.StremioManifest
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure-JVM tests for the library models and manifest parsers (no network). */
class SourceModelsTest {

    private fun chapter(
        id: String,
        read: Boolean = false,
        started: Boolean = false,
        progress: Float = 0f,
        lastReadAt: Long = 0L,
        publishedAt: Long = 0L,
        downloaded: Boolean = false,
        durationSec: Long = 0L,
    ) = ChapterState(
        id = id,
        title = "Chapter $id",
        number = id,
        durationSec = durationSec,
        publishedAt = publishedAt,
        read = read,
        started = started,
        progress = progress,
        lastReadAt = lastReadAt,
        downloaded = downloaded,
    )

    private fun entry(chapters: List<ChapterState>, followed: Boolean = true) = SeriesEntry(
        sourceId = "mangadex",
        seriesId = "s1",
        kind = SourceKind.COMIC,
        title = "Alpha",
        followed = followed,
        chapters = chapters,
    )

    // ---- JSON persistence ----

    @Test
    fun `series entry survives a json round trip`() {
        val original = SeriesEntry(
            sourceId = "stremio:org.demo",
            seriesId = "series:tt200",
            kind = SourceKind.FILM,
            title = "A Show — Season 1",
            coverUrl = "https://img.example/p.jpg",
            author = "Jane Doe",
            description = "Line one\n\nLine two \"quoted\"",
            status = "Series",
            year = "2024",
            genres = listOf("Sci-Fi", "Drama"),
            followed = true,
            addedAt = 1_700_000_000_000L,
            lastReadAt = 1_700_000_100_000L,
            chapters = listOf(
                ChapterState(
                    id = "tt200:1:1",
                    title = "Pilot",
                    number = "S1E1",
                    group = "2024-05-01",
                    durationSec = 2700,
                    read = true,
                    started = true,
                    progress = 1f,
                    lastReadAt = 1_700_000_100_000L,
                    downloaded = true,
                ),
                ChapterState(
                    id = "tt200:1:2",
                    title = "Second",
                    number = "S1E2",
                    started = true,
                    progress = 0.4f,
                    lastReadAt = 1_700_000_200_000L,
                ),
            ),
        )
        val restored = SeriesEntry.fromJson(JSONObject(original.toJson().toString()))
        assertEquals(original, restored)
    }

    @Test
    fun `installed addon survives a json round trip`() {
        val addon = InstalledAddon(
            key = "plugin:demo",
            type = "plugin",
            url = "http://10.0.2.2:8765",
            id = "demo",
            name = "Demo Plugin",
            version = "1.0.0",
            kind = "comic",
            description = "A demo plugin",
            manifestJson = """{"id":"demo","kind":"comic"}""",
            installedAt = 42L,
        )
        assertEquals(addon, InstalledAddon.fromJson(JSONObject(addon.toJson().toString())))
    }

    @Test
    fun `json readers tolerate missing fields and clamp progress`() {
        val over = ChapterState.fromJson(JSONObject("""{"id":"c1","title":"One","progress":1.8}"""))
        assertEquals("c1", over.id)
        assertEquals(1f, over.progress)
        assertFalse(over.read)
        assertEquals(0L, over.publishedAt)

        val under = ChapterState.fromJson(JSONObject("""{"id":"c2","title":"Two","progress":-0.5}"""))
        assertEquals(0f, under.progress)

        val entry = SeriesEntry.fromJson(JSONObject("""{"sourceId":"s","seriesId":"i","title":"T"}"""))
        assertEquals(SourceKind.COMIC, entry.kind)
        assertNull(entry.coverUrl)
        assertTrue(entry.genres.isEmpty())
        assertTrue(entry.chapters.isEmpty())
    }

    // ---- SeriesEntry derived state ----

    @Test
    fun `progress counts read chapters and handles empty series`() {
        val e = entry(listOf(chapter("1", read = true), chapter("2"), chapter("3", read = true), chapter("4")))
        assertEquals(4, e.totalCount)
        assertEquals(2, e.readCount)
        assertEquals(2, e.unreadCount)
        assertEquals(0.5f, e.progress, 0.0001f)
        assertTrue(e.hasStarted)

        val empty = entry(emptyList())
        assertEquals(0f, empty.progress, 0f)
        assertFalse(empty.hasStarted)
        assertNull(empty.resumeChapter)
        assertNull(empty.nextChapter)
        assertNull(empty.lastChapter)
    }

    @Test
    fun `next chapter follows the last read chapter`() {
        val middle = entry(listOf(chapter("1", read = true), chapter("2", read = true), chapter("3"), chapter("4")))
        assertEquals("3", middle.nextChapter?.id)

        // Nothing read yet: starts from the top.
        assertEquals("1", entry(listOf(chapter("1"), chapter("2"))).nextChapter?.id)

        // A gap after the last read chapter is picked up before a gap earlier on.
        val gap = entry(listOf(chapter("1"), chapter("2", read = true), chapter("3")))
        assertEquals("3", gap.nextChapter?.id)

        // Everything read: nothing left.
        assertNull(entry(listOf(chapter("1", read = true), chapter("2", read = true))).nextChapter)
    }

    @Test
    fun `resume prefers a part-read chapter over the next unread one`() {
        // Chapter 3 was opened part-way even though chapters 1 and 2 are untouched.
        val partWay = entry(listOf(chapter("1"), chapter("2"), chapter("3", started = true, progress = 0.3f, lastReadAt = 50L)))
        assertEquals("3", partWay.resumeChapter?.id)
        assertEquals("1", partWay.nextChapter?.id)

        // Once that chapter is finished, resume moves on to the next unread chapter.
        val finished = partWay.copy(chapters = partWay.chapters.map { if (it.id == "3") it.copy(read = true, progress = 1f) else it })
        assertEquals("1", finished.resumeChapter?.id)

        // Two part-read chapters: the most recently touched one wins.
        val twoStarted = entry(
            listOf(
                chapter("1", started = true, progress = 0.2f, lastReadAt = 10L),
                chapter("2", started = true, progress = 0.7f, lastReadAt = 90L),
            ),
        )
        assertEquals("2", twoStarted.resumeChapter?.id)
        assertEquals("2", twoStarted.lastChapter?.id)

        // A chapter marked read that was just recorded keeps its timestamp but is skipped.
        val reopened = entry(listOf(chapter("1", read = true, started = true, progress = 1f, lastReadAt = 99L), chapter("2")))
        assertEquals("2", reopened.resumeChapter?.id)

        // Everything read: nothing to resume.
        assertNull(entry(listOf(chapter("1", read = true), chapter("2", read = true))).resumeChapter)
    }

    @Test
    fun `latest chapter time and lookup by id`() {
        val e = entry(listOf(chapter("1", publishedAt = 10), chapter("2", publishedAt = 30), chapter("3", publishedAt = 20)))
        assertEquals(30L, e.latestChapterAt)
        assertEquals(0L, entry(emptyList()).latestChapterAt)
        assertEquals("2", e.chapter("2")?.id)
        assertNull(e.chapter("nope"))
        assertNull(e.chapter(null))
        assertEquals("mangadex::s1", e.key)
        assertEquals("plugin:demo::x y", seriesKey("plugin:demo", "x y"))
    }

    // ---- Plugin manifest ----

    @Test
    fun `plugin manifest parses sections capabilities and defaults`() {
        val manifest = PluginManifest.parse(
            JSONObject(
                """
                {"id":" demo ","name":"Demo Plugin","kind":"COMIC","version":"0.3.0","description":"A <b>demo</b> plugin.",
                 "sections":[{"id":"popular","label":"Popular"},{"id":"latest"},{"label":"no id"}],
                 "capabilities":["browse","search","","download"]}
                """.trimIndent(),
            ),
        )
        assertEquals("demo", manifest.id)
        assertEquals("Demo Plugin", manifest.name)
        assertEquals(SourceKind.COMIC, manifest.kind)
        assertEquals("0.3.0", manifest.version)
        assertEquals("A demo plugin.", manifest.description)
        assertEquals(listOf(SectionInfo("popular", "Popular"), SectionInfo("latest", "latest")), manifest.sections)
        assertEquals(listOf("browse", "search", "download"), manifest.capabilities)

        val minimal = PluginManifest.parse(JSONObject("""{"id":"solo","kind":"novel"}"""))
        assertEquals("solo", minimal.name)
        assertEquals(SourceKind.NOVEL, minimal.kind)
        assertEquals("", minimal.description)
        assertTrue(minimal.sections.isEmpty())
        assertTrue(minimal.capabilities.isEmpty())

        assertEquals(SourceKind.FILM, PluginManifest.parse(JSONObject("""{"id":"f","kind":"Film"}""")).kind)
    }

    @Test
    fun `plugin manifest rejects missing id and unknown kind`() {
        val noId = runCatching { PluginManifest.parse(JSONObject("""{"kind":"comic"}""")) }.exceptionOrNull()
        assertTrue(noId is SourceException)
        assertTrue(noId!!.message!!.contains("id"))

        val badKind = runCatching { PluginManifest.parse(JSONObject("""{"id":"x","kind":"manga"}""")) }.exceptionOrNull()
        assertTrue(badKind is SourceException)
        assertTrue(badKind!!.message!!.contains("comic, novel or film"))

        val noKind = runCatching { PluginManifest.parse(JSONObject("""{"id":"x"}""")) }.exceptionOrNull()
        assertTrue(noKind is SourceException)
    }

    @Test
    fun `plugin source builds info and default sections from its manifest`() {
        val manifest = PluginManifest.parse(JSONObject("""{"id":"solo","name":"Solo","kind":"film","version":"2.0","description":"Films"}"""))
        val source = PluginSource("http://plugins.example/solo/manifest.json", manifest)
        assertEquals("http://plugins.example/solo", source.base)
        assertEquals("plugin:solo", source.info.id)
        assertEquals("Solo", source.info.name)
        assertEquals(SourceKind.FILM, source.info.kind)
        assertEquals(SourceOrigin.PLUGIN, source.info.origin)
        assertEquals("http://plugins.example/solo", source.info.homepage)
        assertEquals(listOf(SectionInfo("popular", "Popular"), SectionInfo("latest", "Latest")), source.sections)

        val withSections = PluginSource(
            "https://plugins.example/x/",
            PluginManifest.parse(JSONObject("""{"id":"x","kind":"comic","sections":[{"id":"new","label":"New"}]}""")),
        )
        assertEquals(listOf(SectionInfo("new", "New")), withSections.sections)
    }

    @Test
    fun `plugin base url is normalised`() {
        assertEquals("http://10.0.2.2:8765", PluginSource.normalizeBase("  http://10.0.2.2:8765/  "))
        assertEquals("http://10.0.2.2:8765", PluginSource.normalizeBase("http://10.0.2.2:8765/manifest.json"))
        assertEquals("https://plugins.example/demo", PluginSource.normalizeBase("https://plugins.example/demo/manifest.json/"))
        assertEquals("https://plugins.example/demo", PluginSource.normalizeBase("https://plugins.example/demo/"))
        for (bad in listOf("ftp://example.com", "example.com/plugin", "", "file:///tmp/plugin")) {
            val error = runCatching { PluginSource.normalizeBase(bad) }.exceptionOrNull()
            assertTrue("expected SourceException for '$bad'", error is SourceException)
        }
    }

    // ---- Stremio manifest ----

    @Test
    fun `stremio manifest parses catalogs resources and search extras`() {
        val manifest = StremioManifest.parse(
            JSONObject(
                """
                {"id":"org.demo.addon","version":"1.2.3","name":"Demo Addon","description":"<p>Streams &amp; catalogs</p>",
                 "types":["movie","series","channel"],
                 "resources":["catalog","meta","stream",{"name":"subtitles","types":["movie"]},""],
                 "catalogs":[
                   {"type":"movie","id":"top","name":"Top Movies","extra":[{"name":"search","isRequired":false},{"name":"skip"}]},
                   {"type":"series","id":"shows","name":"Shows","extra":{"search":{}}},
                   {"type":"channel","id":"tv","name":"TV"},
                   {"type":"movie","id":"","name":"Broken"},
                   {"type":"movie","id":"noname"}
                 ],
                 "idPrefixes":["tt","kitsu"]}
                """.trimIndent(),
            ),
            "https://addon.example/config/manifest.json",
        )
        assertEquals("org.demo.addon", manifest.id)
        assertEquals("Demo Addon", manifest.name)
        assertEquals("1.2.3", manifest.version)
        assertEquals("Streams & catalogs", manifest.description)
        assertEquals(listOf("movie", "series", "channel"), manifest.types)
        assertEquals(listOf("catalog", "meta", "stream", "subtitles"), manifest.resources)
        assertEquals(listOf("tt", "kitsu"), manifest.idPrefixes)
        assertEquals(4, manifest.catalogs.size)
        assertEquals(listOf(true, true, false, false), manifest.catalogs.map { it.searchable })
        assertEquals("noname", manifest.catalogs.last().name)
        assertEquals("shows", manifest.catalogs[1].id)
    }

    @Test
    fun `stremio manifest rejects a missing id and defaults optional fields`() {
        val noId = runCatching { StremioManifest.parse(JSONObject("""{"name":"x","types":["movie"]}"""), "http://h/manifest.json") }.exceptionOrNull()
        assertTrue(noId is SourceException)

        val bare = StremioManifest.parse(JSONObject("""{"id":"bare"}"""), "http://h/manifest.json")
        assertEquals("bare", bare.name)
        assertTrue(bare.types.isEmpty())
        assertTrue(bare.catalogs.isEmpty())
        assertTrue(bare.resources.isEmpty())
        assertTrue(bare.idPrefixes.isEmpty())
    }

    @Test
    fun `stremio source exposes only video catalogs as sections`() {
        val manifest = StremioManifest.parse(
            JSONObject(
                """
                {"id":"org.demo","name":"Demo","types":["movie","series","channel"],
                 "catalogs":[{"type":"movie","id":"top","name":"Top Movies"},{"type":"channel","id":"tv","name":"TV"},{"type":"series","id":"shows","name":"Shows"}]}
                """.trimIndent(),
            ),
            "https://addon.example/manifest.json",
        )
        val source = StremioAddonSource("https://addon.example/abc/manifest.json", manifest)
        assertEquals("stremio:org.demo", source.info.id)
        assertEquals(SourceKind.FILM, source.info.kind)
        assertEquals(SourceOrigin.STREMIO, source.info.origin)
        assertEquals("https://addon.example/abc/manifest.json", source.info.homepage)
        assertEquals(listOf(SectionInfo("movie|top", "Top Movies"), SectionInfo("series|shows", "Shows")), source.sections)
    }

    @Test
    fun `stremio base url strips the manifest file name`() {
        assertEquals("https://addon.example/abc", StremioAddonSource.baseOf("https://addon.example/abc/manifest.json"))
        assertEquals("https://addon.example/abc", StremioAddonSource.baseOf(" https://addon.example/abc/ "))
        assertEquals("https://addon.example/abc", StremioAddonSource.baseOf("https://addon.example/abc"))
    }
}
