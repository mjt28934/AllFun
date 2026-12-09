package app.allfun.data.download

import app.allfun.data.db.DownloadEntity
import app.allfun.data.db.DownloadStatus
import app.allfun.data.model.MediaKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * A chapter queued for a title that is already in the queue joins that title's block.
 *
 * The downloads screen draws one heading per title and puts it where the title's first
 * queued row sits, so a row appended at the global end drew above another title's rows while
 * downloading behind them. These pin the slot arithmetic that keeps the two in step.
 */
class QueueInsertionTest {

    private fun row(key: String, mediaId: String, order: Long) = DownloadEntity(
        key = key,
        mediaId = mediaId,
        unitId = key,
        kind = MediaKind.MANGA,
        mediaTitle = mediaId,
        unitTitle = key,
        status = DownloadStatus.QUEUED,
        queueOrder = order
    )

    /** Applies a plan to the queue, which is what the manager does in two statements. */
    private fun apply(
        active: List<DownloadEntity>,
        mediaId: String,
        maxOrder: Long,
        newKeys: List<String>
    ): List<String> {
        val plan = queueInsertion(active, mediaId, maxOrder, newKeys.size)
        val widened = active.map { row ->
            val after = plan.shiftAfter
            if (after != null && row.queueOrder > after) {
                row.copy(queueOrder = row.queueOrder + plan.shiftBy)
            } else {
                row
            }
        }
        val inserted = newKeys.mapIndexed { index, key ->
            row(key, mediaId, plan.startAt + index + 1)
        }
        return (widened + inserted)
            .sortedWith(compareBy({ it.queueOrder }, { it.createdAt }))
            .map { it.key }
    }

    @Test
    fun `a new chapter lands inside its title's block, not at the end`() {
        // A at 1-2, B at 3-4, C at 5.
        val active = listOf(
            row("a1", "A", 1),
            row("a2", "A", 2),
            row("b1", "B", 3),
            row("b2", "B", 4),
            row("c1", "C", 5)
        )

        val order = apply(active, "A", maxOrder = 5, newKeys = listOf("a3", "a4"))

        assertEquals(listOf("a1", "a2", "a3", "a4", "b1", "b2", "c1"), order)
    }

    @Test
    fun `a title with nothing queued still appends below the queue`() {
        val active = listOf(row("b1", "B", 3), row("c1", "C", 5))

        val order = apply(active, "A", maxOrder = 5, newKeys = listOf("a1"))

        assertEquals(listOf("b1", "c1", "a1"), order)
    }

    @Test
    fun `a title whose chapters are all finished appends rather than leading`() {
        // A's rows are COMPLETED, so they are not in the active queue at all.
        val active = listOf(row("b1", "B", 1))

        val plan = queueInsertion(active, "A", maxOrder = 9, count = 1)

        assertEquals(9L, plan.startAt)
        assertNull(plan.shiftAfter)
        assertEquals(0L, plan.shiftBy)
    }

    @Test
    fun `a batch opens exactly as many slots as it needs`() {
        val active = listOf(row("a1", "A", 1), row("b1", "B", 2))

        val order = apply(active, "A", maxOrder = 2, newKeys = listOf("a2", "a3", "a4"))

        assertEquals(listOf("a1", "a2", "a3", "a4", "b1"), order)
    }

    @Test
    fun `an empty queue starts at one`() {
        val plan = queueInsertion(emptyList(), "A", maxOrder = 0, count = 2)

        assertEquals(0L, plan.startAt)
        assertNull(plan.shiftAfter)
    }

    @Test
    fun `the shift starts after the title's own last row`() {
        // A's last row is at 2, so rows at 3 and 5 move; A's own rows stay put.
        val active = listOf(
            row("a1", "A", 1),
            row("a2", "A", 2),
            row("b1", "B", 3),
            row("c1", "C", 5)
        )

        val plan = queueInsertion(active, "A", maxOrder = 5, count = 1)

        assertEquals(2L, plan.startAt)
        assertEquals(2L, plan.shiftAfter)
        assertEquals(1L, plan.shiftBy)
    }
}
