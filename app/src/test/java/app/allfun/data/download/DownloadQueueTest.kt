package app.allfun.data.download

import app.allfun.data.db.DownloadEntity
import app.allfun.data.db.DownloadStatus
import app.allfun.data.model.MediaKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The queue width is a user-visible promise: manga downloads run four chapters at a time.
 * These cases pin the rule, including the two mistakes it is easy to make here — starting
 * a fifth chapter while four are already downloading, and letting four chapters use up the
 * slots a film in the same queue needs.
 */
class DownloadQueueTest {

    private fun row(
        key: String,
        kind: MediaKind = MediaKind.MANGA,
        order: Long = 0L
    ) = DownloadEntity(
        key = key,
        mediaId = "media-$key",
        unitId = key,
        kind = kind,
        mediaTitle = "Title",
        unitTitle = key,
        status = DownloadStatus.QUEUED,
        queueOrder = order
    )

    @Test
    fun mangaIsWiderThanOneChapterButNarrowerThanTheWholePool() {
        assertEquals(4, activeWidthFor(MediaKind.MANGA))
        assertEquals(MAX_ACTIVE_DOWNLOADS, activeWidthFor(MediaKind.MOVIE))
        assertEquals(MAX_ACTIVE_DOWNLOADS, activeWidthFor(MediaKind.SERIES))
        assertEquals(MAX_ACTIVE_DOWNLOADS, activeWidthFor(MediaKind.NOVEL))
        assertTrue(MAX_ACTIVE_MANGA_CHAPTERS < MAX_ACTIVE_DOWNLOADS)
    }

    @Test
    fun fourChaptersStartAndTheFifthWaits() {
        val rows = (1..7).map { row("ch$it", order = it.toLong()) }

        val chosen = chooseNextDownloads(rows, running = emptyMap(), capacity = 10)

        assertEquals(listOf("ch1", "ch2", "ch3", "ch4"), chosen.map { it.key })
    }

    @Test
    fun chaptersAlreadyDownloadingCountAgainstTheFour() {
        val rows = (1..7).map { row("ch$it", order = it.toLong()) }

        // Two chapters are in flight; only two more may start.
        val chosen = chooseNextDownloads(
            rows,
            running = mapOf(MediaKind.MANGA to 2),
            capacity = 10
        )

        assertEquals(listOf("ch1", "ch2"), chosen.map { it.key })
    }

    @Test
    fun aFullMangaQueueLeavesRoomForAFilmInTheSameQueue() {
        val rows = (1..6).map { row("ch$it", order = it.toLong()) } +
            row("film", kind = MediaKind.MOVIE, order = 7)

        val chosen = chooseNextDownloads(
            rows,
            running = mapOf(MediaKind.MANGA to 3),
            capacity = 5
        )

        // One manga slot is free, and the film is not held back by the manga width.
        assertEquals(listOf("ch1", "film"), chosen.map { it.key })
    }

    @Test
    fun theGlobalPoolStillCapsAMixedQueue() {
        val rows = listOf(
            row("a", kind = MediaKind.MOVIE, order = 1),
            row("b", kind = MediaKind.NOVEL, order = 2),
            row("c", kind = MediaKind.MOVIE, order = 3)
        )

        assertEquals(0, chooseNextDownloads(rows, emptyMap(), capacity = 0).size)
        assertEquals(2, chooseNextDownloads(rows, emptyMap(), capacity = 2).size)
        assertEquals(
            listOf("a", "b", "c"),
            chooseNextDownloads(rows, emptyMap(), capacity = 10).map { it.key }
        )
    }
}
