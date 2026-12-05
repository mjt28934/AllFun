package app.allfun.ui.detail

import app.allfun.data.db.EpisodeEntity
import org.junit.Assert.assertEquals
import org.junit.Test

class ReadingChapterOrderTest {

    private fun chapter(
        id: String,
        number: Double,
        index: Int,
        read: Boolean = false
    ) = EpisodeEntity(
        mediaId = "media",
        id = id,
        orderIndex = index,
        title = "Chapter $number",
        number = number,
        read = read
    )

    private val sourceOrder = listOf(
        chapter("c10", 10.0, 0, read = true),
        chapter("c9", 9.0, 1),
        chapter("c8", 8.0, 2),
        chapter("c8b", 8.0, 3, read = true)
    )

    @Test
    fun sourceOrderKeepsProviderOrder() {
        assertEquals(
            listOf("c10", "c9", "c8", "c8b"),
            orderedChapters(sourceOrder, ChapterSort.SOURCE).map { it.id }
        )
    }

    @Test
    fun newestSortsByNumberThenStoredIndex() {
        assertEquals(
            listOf("c10", "c9", "c8b", "c8"),
            orderedChapters(sourceOrder, ChapterSort.NEWEST).map { it.id }
        )
    }

    @Test
    fun oldestSortsByNumberThenStoredIndex() {
        assertEquals(
            listOf("c8", "c8b", "c9", "c10"),
            orderedChapters(sourceOrder, ChapterSort.OLDEST).map { it.id }
        )
    }

    @Test
    fun unreadFilterKeepsOnlyUnreadChapters() {
        assertEquals(
            listOf("c9", "c8"),
            filteredChapters(sourceOrder, ChapterFilter.UNREAD, emptySet()).map { it.id }
        )
    }

    @Test
    fun downloadedFilterUsesCompletedIds() {
        assertEquals(
            listOf("c10", "c8b"),
            filteredChapters(sourceOrder, ChapterFilter.DOWNLOADED, setOf("c10", "c8b"))
                .map { it.id }
        )
    }

    @Test
    fun allFilterDoesNotDropAnything() {
        assertEquals(
            sourceOrder,
            filteredChapters(sourceOrder, ChapterFilter.ALL, setOf("c10"))
        )
    }

    // ---- Download scope ----------------------------------------------------------------

    /** Fifteen chapters in provider order; the first three are already read. */
    private val shelf = (1..15).map { chapter("c$it", it.toDouble(), index = it - 1) }
        .map { if (it.orderIndex < 3) it.copy(read = true) else it }

    @Test
    fun nextUnreadTakesTenChaptersStartingAtTheFirstUnread() {
        val chosen = chaptersToDownload(shelf, DownloadScope.NEXT_UNREAD, emptySet())

        assertEquals((4..13).map { "c$it" }, chosen.map { it.id })
    }

    @Test
    fun nextUnreadStopsEarlyWhenFewerThanTenAreUnread() {
        val nearlyDone = shelf.map { if (it.orderIndex < 9) it.copy(read = true) else it }

        val chosen = chaptersToDownload(nearlyDone, DownloadScope.NEXT_UNREAD, emptySet())

        assertEquals(listOf("c10", "c11", "c12", "c13", "c14", "c15"), chosen.map { it.id })
    }

    @Test
    fun everyUnreadSkipsTheReadOnesAndIgnoresTheLimit() {
        val chosen = chaptersToDownload(shelf, DownloadScope.ALL_UNREAD, emptySet())

        assertEquals(12, chosen.size)
        assertEquals(false, chosen.any { it.read })
        assertEquals("c4", chosen.first().id)
    }

    @Test
    fun everythingIncludesReadChapters() {
        assertEquals(15, chaptersToDownload(shelf, DownloadScope.EVERYTHING, emptySet()).size)
    }

    @Test
    fun aChapterAlreadyOnDiskIsNeverOfferedAgain() {
        val downloaded = setOf("c4", "c5")

        val next = chaptersToDownload(shelf, DownloadScope.NEXT_UNREAD, downloaded)
        val all = chaptersToDownload(shelf, DownloadScope.ALL_UNREAD, downloaded)

        // The window grows past the saved chapters rather than re-queueing them.
        assertEquals((6..15).map { "c$it" }, next.map { it.id })
        assertEquals(10, all.size)
        assertEquals(false, all.any { it.id in downloaded })
    }

    @Test
    fun theNextUnreadLabelAgreesWithTheCount() {
        assertEquals(10, DownloadScope.NEXT_UNREAD.nextCount)
        assertEquals(true, DownloadScope.NEXT_UNREAD.label.contains("10"))
    }
}
