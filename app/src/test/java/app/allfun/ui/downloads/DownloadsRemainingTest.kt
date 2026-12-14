package app.allfun.ui.downloads

import app.allfun.data.db.DownloadEntity
import app.allfun.data.db.DownloadStatus
import app.allfun.data.model.MediaKind
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * What the queue screen says is left to download.
 *
 * The number is a floor, not a total: a provider that sends no `Content-Length` leaves
 * [DownloadEntity.totalBytes] at zero, and those rows cannot say how much they have to
 * go. Counting them as zero remaining would make a freshly queued chapter look finished,
 * so they are skipped and the screen only shows the figure while something is in flight.
 */
class DownloadsRemainingTest {

    private fun row(
        key: String,
        status: DownloadStatus = DownloadStatus.QUEUED,
        total: Long = 0L,
        downloaded: Long = 0L
    ) = DownloadEntity(
        key = key,
        mediaId = "media-1",
        unitId = key,
        kind = MediaKind.MOVIE,
        mediaTitle = "A Film",
        unitTitle = key,
        status = status,
        totalBytes = total,
        downloadedBytes = downloaded
    )

    @Test
    fun `remaining is the sum of what each running row still needs`() {
        val state = DownloadsUiState(
            rows = listOf(
                row("a", DownloadStatus.RUNNING, total = 1000, downloaded = 400),
                row("b", DownloadStatus.QUEUED, total = 500, downloaded = 0)
            )
        )
        assertEquals(1100L, state.remainingBytes)
    }

    @Test
    fun `a row with no reported size contributes nothing`() {
        // A provider that hides its length reports zero. Treating that as "finished" was
        // the bug this test exists for.
        val state = DownloadsUiState(
            rows = listOf(
                row("a", DownloadStatus.RUNNING, total = 0, downloaded = 0),
                row("b", DownloadStatus.RUNNING, total = 800, downloaded = 200)
            )
        )
        assertEquals(600L, state.remainingBytes)
    }

    @Test
    fun `a row that overran its reported size counts as nothing left`() {
        // A server that lied about the length must not produce a negative remainder.
        val state = DownloadsUiState(
            rows = listOf(row("a", DownloadStatus.RUNNING, total = 100, downloaded = 130))
        )
        assertEquals(0L, state.remainingBytes)
    }

    @Test
    fun `completed rows are stored bytes, not remaining bytes`() {
        val state = DownloadsUiState(
            rows = listOf(
                row("a", DownloadStatus.COMPLETED, total = 900, downloaded = 900),
                row("b", DownloadStatus.RUNNING, total = 100, downloaded = 40)
            )
        )
        assertEquals(60L, state.remainingBytes)
        assertEquals(900L, state.completedBytes)
    }
}
