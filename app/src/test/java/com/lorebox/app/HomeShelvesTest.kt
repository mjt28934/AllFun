package com.lorebox.app

import com.lorebox.app.data.ChapterContent
import com.lorebox.app.data.Paged
import com.lorebox.app.data.SectionInfo
import com.lorebox.app.data.SeriesDetail
import com.lorebox.app.data.SeriesSummary
import com.lorebox.app.data.SourceInfo
import com.lorebox.app.data.SourceKind
import com.lorebox.app.data.SourceOrigin
import com.lorebox.app.data.source.HomeShelves
import com.lorebox.app.data.source.Source
import org.junit.Assert.assertEquals
import org.junit.Test

/** Picks the catalog shelves Home shows: installed add-ons first, one add-on never floods the feed. */
class HomeShelvesTest {

    private open class FakeSource(
        override val info: SourceInfo,
        override val sections: List<SectionInfo>,
    ) : Source {
        var browseCalls = 0
        override suspend fun browse(section: String, page: Int): Paged<SeriesSummary> {
            browseCalls++
            return Paged(listOf(SeriesSummary(sourceId = info.id, id = "$section-$page", title = "$section $page")))
        }

        override suspend fun search(query: String, page: Int) = Paged<SeriesSummary>(emptyList())
        override suspend fun detail(seriesId: String): SeriesDetail = throw UnsupportedOperationException()
        override suspend fun chapter(seriesId: String, chapterId: String): ChapterContent = throw UnsupportedOperationException()
    }

    private fun source(
        id: String,
        kind: SourceKind,
        origin: SourceOrigin,
        sections: List<String> = listOf("Popular", "Latest", "Extra"),
    ) = FakeSource(SourceInfo(id = id, name = id, kind = kind, origin = origin), sections.map { SectionInfo(it.lowercase(), it) })

    @Test
    fun `installed add-ons come before built-ins and each shows at most two sections`() {
        val builtin = source("mangadex", SourceKind.COMIC, SourceOrigin.BUILTIN)
        val plugin = source("plugin:demo", SourceKind.COMIC, SourceOrigin.PLUGIN)
        val shelves = HomeShelves.forKind(listOf(builtin, plugin), SourceKind.COMIC)
        assertEquals(listOf("plugin:demo::popular", "plugin:demo::latest", "mangadex::popular", "mangadex::latest"), shelves.map { it.key })
    }

    @Test
    fun `only sources of the asked kind are used`() {
        val film = source("stremio:cinemeta", SourceKind.FILM, SourceOrigin.STREMIO, listOf("Popular"))
        val comic = source("mangadex", SourceKind.COMIC, SourceOrigin.BUILTIN)
        val shelves = HomeShelves.forKind(listOf(film, comic), SourceKind.FILM)
        assertEquals(listOf("stremio:cinemeta::popular"), shelves.map { it.key })
        assertEquals(SourceKind.FILM, shelves.single().kind)
    }

    @Test
    fun `a Komikku extension counts as one add-on across all of its language sources`() {
        // One extension exposing three sources, as MangaDex does with 62 language sources.
        val extSources = listOf("ext:fr", "ext:en", "ext:es").map { id ->
            source(id, SourceKind.COMIC, SourceOrigin.KOMIKKU, listOf("Popular", "Latest"))
        }
        val builtin = source("mangadex", SourceKind.COMIC, SourceOrigin.BUILTIN)
        val shelves = HomeShelves.forKind(extSources + builtin, SourceKind.COMIC)
        assertEquals(listOf("ext:fr::popular", "ext:fr::latest", "mangadex::popular", "mangadex::latest"), shelves.map { it.key })
    }

    @Test
    fun `a Komikku extension of one kind does not hide other kinds in the For you mix`() {
        val films = source("stremio:cinemeta", SourceKind.FILM, SourceOrigin.STREMIO, listOf("Popular", "Featured"))
        val novels = source("plugin:books", SourceKind.NOVEL, SourceOrigin.PLUGIN, listOf("Popular", "Latest"))
        val shelves = HomeShelves.forYou(listOf(novels, films))
        // One shelf per add-on in the mixed feed, installed order preserved.
        assertEquals(listOf("plugin:books::popular", "stremio:cinemeta::popular"), shelves.map { it.key })
    }

    @Test
    fun `shelves are capped per kind`() {
        val many = (1..30).map { source("plugin:p$it", SourceKind.FILM, SourceOrigin.PLUGIN, listOf("Top")) }
        assertEquals(HomeShelves.MAX_PER_KIND, HomeShelves.forKind(many, SourceKind.FILM).size)
        assertEquals(HomeShelves.MAX_FOR_YOU, HomeShelves.forYou(many).size)
    }

    @Test
    fun `sources without sections and sources that throw are skipped quietly`() {
        val none = source("stremio:empty", SourceKind.FILM, SourceOrigin.STREMIO, emptyList())
        val broken = object : FakeSource(SourceInfo("plugin:broken", "broken", SourceKind.FILM, origin = SourceOrigin.PLUGIN), emptyList()) {
            override val sections: List<SectionInfo> get() = throw IllegalStateException("boom")
        }
        val ok = source("plugin:ok", SourceKind.FILM, SourceOrigin.PLUGIN, listOf("Top"))
        assertEquals(listOf("plugin:ok::top"), HomeShelves.forKind(listOf(none, broken, ok), SourceKind.FILM).map { it.key })
    }

    @Test
    fun `group key is the extension package for Komikku sources and the source id otherwise`() {
        assertEquals("pkg.mangadex", HomeShelves.groupKey(SourceInfo("komikku:pkg.mangadex:123", "MangaDex", SourceKind.COMIC, origin = SourceOrigin.KOMIKKU)))
        assertEquals("stremio:cinemeta", HomeShelves.groupKey(SourceInfo("stremio:cinemeta", "Cinemeta", SourceKind.FILM, origin = SourceOrigin.STREMIO)))
    }
}
