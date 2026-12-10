package app.allfun.ui.downloads

import app.allfun.data.db.DownloadEntity
import app.allfun.data.db.DownloadStatus
import app.allfun.data.model.MediaKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The queue screen is the observable part of the download queue, so its pure state rules
 * are pinned here: order comes from the persisted [DownloadEntity.queueOrder], and the
 * two ways of pausing (one item, or the whole queue) read the same to the user.
 */
class DownloadsQueueTest {

    private fun row(
        key: String,
        mediaId: String = "media-1",
        mediaTitle: String = "Slow Test Movie",
        status: DownloadStatus = DownloadStatus.QUEUED,
        note: String? = null,
        order: Long = 0L,
        createdAt: Long = 0L,
        unitNumber: Double = 0.0
    ) = DownloadEntity(
        key = key,
        mediaId = mediaId,
        unitId = key,
        kind = MediaKind.MOVIE,
        mediaTitle = mediaTitle,
        unitTitle = key,
        status = status,
        note = note,
        queueOrder = order,
        createdAt = createdAt,
        unitNumber = unitNumber
    )

    @Test
    fun `queue order comes from the persisted position not creation time`() {
        val state = DownloadsUiState(
            rows = listOf(
                row("c", order = 3, createdAt = 3),
                row("a", order = 1, createdAt = 300),
                row("b", order = 2, createdAt = 200)
            )
        )
        // Moving an item to the top rewrites queueOrder; createdAt must not win.
        assertEquals(listOf("a", "b", "c"), state.active.map { it.key })
        assertEquals(3, state.activeCount)
    }

    @Test
    fun `whole queue pause and single item pause both count as paused`() {
        val state = DownloadsUiState(
            rows = listOf(
                // pauseAll parks running rows back in the queue with this note
                row("global", status = DownloadStatus.QUEUED, note = "Paused"),
                // pausing one item parks it in WAITING
                row("single", status = DownloadStatus.WAITING, note = "Paused"),
                // waiting for Wi-Fi is not the user's pause
                row("wifi", status = DownloadStatus.WAITING, note = "Waiting for Wi-Fi"),
                row("queued")
            )
        )
        assertEquals(2, state.pausedCount)
        assertTrue(state.rows.first { it.key == "global" }.isPaused)
        assertTrue(state.rows.first { it.key == "single" }.isPaused)
        assertFalse(state.rows.first { it.key == "wifi" }.isPaused)
        assertFalse(state.rows.first { it.key == "queued" }.isPaused)
    }

    @Test
    fun `whole queue pause parks queued and running rows but keeps saved and individual pauses`() {
        val rows = listOf(
            row("running", status = DownloadStatus.RUNNING, order = 1),
            row("queued", status = DownloadStatus.QUEUED, order = 2),
            // A row the user paused on its own must not become a global pause.
            row("individual", status = DownloadStatus.WAITING, note = "Paused", order = 3),
            row("saved", status = DownloadStatus.COMPLETED, order = 4)
        )
        // pauseActive() is one UPDATE for QUEUED/RUNNING rows.
        val afterPause = rows.map {
            if (it.status == DownloadStatus.RUNNING || it.status == DownloadStatus.QUEUED) {
                it.copy(status = DownloadStatus.QUEUED, note = "Paused")
            } else {
                it
            }
        }

        val state = DownloadsUiState(rows = afterPause, paused = true)

        assertEquals(3, state.pausedCount)
        assertEquals(3, state.activeCount)
        assertTrue(state.paused)
        assertEquals(1, state.completed.size)
        assertTrue(state.rows.first { it.key == "individual" }.isPaused)
    }

    @Test
    fun `groups follow the first queued item and keep one title together`() {
        val state = DownloadsUiState(
            rows = listOf(
                row("a1", mediaId = "a", mediaTitle = "Alpha", order = 2),
                row("b1", mediaId = "b", mediaTitle = "Beta", order = 1),
                row(
                    "b2",
                    mediaId = "b",
                    mediaTitle = "Beta",
                    status = DownloadStatus.COMPLETED,
                    order = 3,
                    createdAt = 9
                )
            )
        )
        assertEquals(listOf("Beta", "Alpha"), state.groups.map { it.title })
        val beta = state.groups.first()
        // Active parts sort before saved parts inside a title.
        assertEquals(listOf("b1", "b2"), beta.rows.map { it.key })
        assertEquals(1, beta.completed.size)
        assertEquals(1, beta.active.size)
    }

    @Test
    fun `group progress ignores rows that never started`() {
        val state = DownloadsUiState(
            rows = listOf(
                row("paused", status = DownloadStatus.QUEUED, note = "Paused", order = 1)
                    .copy(progress = 9),
                row("fresh", order = 2)
            )
        )
        // The untouched queue entry must not drag the header down to 0%.
        assertEquals(9, state.groups.single().progress)
    }

    @Test
    fun `sort by chapter number rewrites the visible order`() {
        val rows = listOf(
            row("ch12", order = 1, unitNumber = 12.0),
            row("ch2", order = 2, unitNumber = 2.0),
            row("ch7", order = 3, unitNumber = 7.0)
        )
        val sorted = DownloadsUiState(rows = rows.sortedByDescending { it.unitNumber })
        assertEquals(listOf("ch12", "ch7", "ch2"), sorted.rows.map { it.key })
    }

    @Test
    fun `the filter narrows a group to the rows it shows`() {
        val state = DownloadsUiState(
            rows = listOf(
                row("running", status = DownloadStatus.RUNNING, order = 1),
                row("done", status = DownloadStatus.COMPLETED, order = 2),
                row("bad", status = DownloadStatus.FAILED, order = 3)
            )
        )
        val group = state.groups.single()

        assertEquals(
            listOf("done"),
            group.only(DownloadFilter.SAVED).rows.map { it.key }
        )
        assertEquals(
            listOf("bad"),
            group.only(DownloadFilter.FAILED).rows.map { it.key }
        )
        assertEquals(
            listOf("running"),
            group.only(DownloadFilter.ACTIVE).rows.map { it.key }
        )
        // Every row belongs to exactly one filter, so nothing becomes unreachable.
        assertEquals(
            3,
            DownloadFilter.entries.sumOf { group.only(it).rows.size }
        )
    }

    /**
     * A saved title's heading shows its total size, because the rows only say how big each
     * file is. A partial download has no readable file, so counting it would promise space
     * the user cannot reclaim.
     */
    @Test
    fun `a saved title totals only the files that are really on disk`() {
        val state = DownloadsUiState(
            rows = listOf(
                row("saved1", status = DownloadStatus.COMPLETED, order = 1)
                    .copy(totalBytes = 2_000_000),
                // A completed row whose size was never recorded falls back to bytes written.
                row("saved2", status = DownloadStatus.COMPLETED, order = 2)
                    .copy(totalBytes = 0, downloadedBytes = 500_000),
                row("partial", status = DownloadStatus.RUNNING, order = 3)
                    .copy(totalBytes = 9_000_000, downloadedBytes = 100_000)
            )
        )
        val group = state.groups.single()

        assertEquals(2_500_000L, group.completedBytes)
        assertEquals(2, group.only(DownloadFilter.SAVED).rows.size)
    }

    /**
     * A paused or re-queued row keeps the bytes it already has, so its percentage stays on
     * screen. It used to be drawn only while the status was RUNNING, which made pausing a
     * film at 60% look as if nothing had been downloaded at all.
     */
    @Test
    fun `a row keeps its percentage when it is paused or queued again`() {
        assertTrue(showsProgress(DownloadStatus.RUNNING, 42))
        assertTrue(showsProgress(DownloadStatus.WAITING, 60))
        assertTrue(showsProgress(DownloadStatus.QUEUED, 60))
        assertTrue(showsProgress(DownloadStatus.FAILED, 40))
        // Nothing arrived yet, so there is nothing to draw.
        assertFalse(showsProgress(DownloadStatus.QUEUED, 0))
        assertFalse(showsProgress(DownloadStatus.RUNNING, -1))
        // A saved row says "Saved": a full bar would add nothing.
        assertFalse(showsProgress(DownloadStatus.COMPLETED, 100))
    }
}
