package app.allfun.ui.downloads

import app.allfun.data.db.DownloadEntity
import app.allfun.data.db.DownloadStatus
import app.allfun.data.model.MediaKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Dragging a row inside one title may only reorder that title.
 *
 * The queue order is a single global sequence and every title sits in a contiguous block of
 * it. A drag hands the screen one title's keys in their new order, and writing those as
 * positions 1..n would jump that title above everything else in the queue. These pin the
 * narrower rule: the new order goes back into the slots the title already held.
 */
class DownloadsReorderTest {

    private fun row(key: String, mediaId: String) = DownloadEntity(
        key = key,
        mediaId = mediaId,
        unitId = key,
        kind = MediaKind.MANGA,
        mediaTitle = mediaId,
        unitTitle = key,
        status = DownloadStatus.QUEUED
    )

    @Test
    fun `a drag reorders one title and leaves the others in place`() {
        // Two titles interleaved in the queue: A1 A2 B1 A3 B2.
        val active = listOf(
            row("a1", "A"),
            row("a2", "A"),
            row("b1", "B"),
            row("a3", "A"),
            row("b2", "B")
        )

        val merged = mergeGroupOrder(active, "A", listOf("a3", "a1", "a2"))

        // A's three rows took A's three slots (0, 1, 3) in their new order; B never moved.
        assertEquals(listOf("a3", "a1", "b1", "a2", "b2"), merged)
    }

    @Test
    fun `a title that gained a row while dragging is not half-written`() {
        val active = listOf(row("a1", "A"), row("a2", "A"), row("b1", "B"))

        // Only one of the two keys arrived, so the drag is dropped rather than applied to
        // one row and left inconsistent with the other.
        assertNull(mergeGroupOrder(active, "A", listOf("a2")))
    }

    @Test
    fun `a repeated key cannot shift a row twice`() {
        val active = listOf(row("a1", "A"), row("a2", "A"))

        assertNull(mergeGroupOrder(active, "A", listOf("a2", "a2")))
    }

    @Test
    fun `a key from another title is ignored`() {
        val active = listOf(row("a1", "A"), row("a2", "A"), row("b1", "B"))

        assertNull(mergeGroupOrder(active, "A", listOf("b1", "a1")))
    }

    @Test
    fun `a title with nothing queued changes nothing`() {
        val active = listOf(row("b1", "B"))

        assertNull(mergeGroupOrder(active, "A", listOf("a1")))
    }

    @Test
    fun `the order of the whole queue is preserved when one title is untouched`() {
        val active = listOf(row("a1", "A"), row("b1", "B"), row("a2", "A"))

        assertEquals(
            listOf("a1", "b1", "a2"),
            mergeGroupOrder(active, "A", listOf("a1", "a2"))
        )
    }
}
