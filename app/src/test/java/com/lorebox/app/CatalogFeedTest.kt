package com.lorebox.app

import com.lorebox.app.data.ChapterContent
import com.lorebox.app.data.Paged
import com.lorebox.app.data.SectionInfo
import com.lorebox.app.data.SeriesDetail
import com.lorebox.app.data.SeriesSummary
import com.lorebox.app.data.SourceException
import com.lorebox.app.data.SourceInfo
import com.lorebox.app.data.SourceKind
import com.lorebox.app.data.SourceOrigin
import com.lorebox.app.data.source.CatalogFeed
import com.lorebox.app.data.source.ShelfSpec
import com.lorebox.app.data.source.Source
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** Caches each Home shelf's first page, loads it once, and reports failures per shelf. */
class CatalogFeedTest {

    private class FakeSource(
        id: String,
        private val result: () -> Paged<SeriesSummary>,
    ) : Source {
        var browseCalls = 0
        override val info = SourceInfo(id = id, name = id, kind = SourceKind.FILM, origin = SourceOrigin.PLUGIN)
        override val sections = listOf(SectionInfo("top", "Top"))
        override suspend fun browse(section: String, page: Int): Paged<SeriesSummary> {
            browseCalls++
            return result()
        }

        override suspend fun search(query: String, page: Int) = Paged<SeriesSummary>(emptyList())
        override suspend fun detail(seriesId: String): SeriesDetail = throw UnsupportedOperationException()
        override suspend fun chapter(seriesId: String, chapterId: String): ChapterContent = throw UnsupportedOperationException()
    }

    private fun spec(source: Source) = ShelfSpec(source, source.sections.first(), "${source.info.id}::top")

    private suspend fun CatalogFeed.settled(key: String) = withTimeout(5_000) {
        shelves.first { it[key]?.loading == false }[key]!!
    }

    private fun summary(id: String) = SeriesSummary(sourceId = "plugin:a", id = id, title = id)

    @Test
    fun `loads page one once and keeps the result for later requests`() = runBlocking {
        val source = FakeSource("plugin:a") { Paged(listOf(summary("one"), summary("two"))) }
        val feed = CatalogFeed()
        feed.request(spec(source))
        val state = feed.settled("plugin:a::top")
        assertEquals(listOf("one", "two"), state.items.map { it.id })
        assertEquals(true, state.loaded)
        assertNull(state.error)

        feed.request(spec(source))
        feed.request(spec(source))
        Thread.sleep(150)
        assertEquals(1, source.browseCalls)
    }

    @Test
    fun `an empty section is remembered as loaded so it is not asked again`() = runBlocking {
        val source = FakeSource("plugin:empty") { Paged(emptyList()) }
        val feed = CatalogFeed()
        feed.request(spec(source))
        val state = feed.settled("plugin:empty::top")
        assertEquals(emptyList<SeriesSummary>(), state.items)
        assertEquals(true, state.loaded)
        feed.request(spec(source))
        Thread.sleep(150)
        assertEquals(1, source.browseCalls)
    }

    @Test
    fun `a failure is kept on its own shelf and retry asks again`() = runBlocking {
        var fail = true
        val flaky = FakeSource("plugin:flaky") {
            if (fail) throw SourceException("Couldn't reach the plugin")
            Paged(listOf(summary("recovered")))
        }
        val ok = FakeSource("plugin:ok") { Paged(listOf(summary("fine"))) }
        val feed = CatalogFeed()
        feed.request(spec(flaky))
        feed.request(spec(ok))

        val failed = feed.settled("plugin:flaky::top")
        assertEquals("Couldn't reach the plugin", failed.error)
        assertEquals(false, failed.loaded)
        assertEquals(listOf("fine"), feed.settled("plugin:ok::top").items.map { it.id })

        // A plain request doesn't retry a remembered failure; an explicit retry does.
        feed.request(spec(flaky))
        Thread.sleep(150)
        assertEquals(1, flaky.browseCalls)

        fail = false
        feed.request(spec(flaky), retry = true)
        val recovered = withTimeout(5_000) { feed.shelves.first { it["plugin:flaky::top"]?.loaded == true }["plugin:flaky::top"]!! }
        assertEquals(listOf("recovered"), recovered.items.map { it.id })
        assertNull(recovered.error)
    }

    @Test
    fun `a failure without a message gets a readable fallback`() = runBlocking {
        val source = FakeSource("plugin:silent") { throw RuntimeException() }
        val feed = CatalogFeed()
        feed.request(spec(source))
        val state = feed.settled("plugin:silent::top")
        assertNotNull(state.error)
        assertEquals("This source didn't answer. Check your connection and try again.", state.error)
    }
}
