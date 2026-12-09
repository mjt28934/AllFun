package app.allfun.data.download

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

/**
 * When a transfer is worth another attempt.
 *
 * These rules are shared by the page path, the film path and the torrent path, and they
 * were previously written twice with different behaviour: the page copy refused to retry a
 * 404, while the film copy retried it and held a queue slot for fourteen seconds before
 * failing anyway. Pinning both halves keeps them from drifting again.
 */
class DownloadRetryTest {

    @Test
    fun `the waits are two, four and eight seconds`() {
        assertEquals(2_000L, DownloadRetry.delayMillis(0))
        assertEquals(4_000L, DownloadRetry.delayMillis(1))
        assertEquals(8_000L, DownloadRetry.delayMillis(2))
    }

    @Test
    fun `a retry count beyond the schedule cannot overflow the shift`() {
        // `2L shl 70` in Kotlin/JVM is `2L shl 6`, which would quietly shorten the wait.
        assertTrue(DownloadRetry.delayMillis(70) > 0L)
        assertEquals(DownloadRetry.delayMillis(30), DownloadRetry.delayMillis(31))
    }

    @Test
    fun `a missing or forbidden file is not asked again`() {
        assertTrue(DownloadRetry.isPermanent(400))
        assertTrue(DownloadRetry.isPermanent(403))
        assertTrue(DownloadRetry.isPermanent(404))
        assertTrue(DownloadRetry.isPermanent(410))
    }

    @Test
    fun `a timeout or a rate limit is retryable`() {
        // Both are 4xx, but both are exactly what a later attempt fixes.
        assertFalse(DownloadRetry.isPermanent(408))
        assertFalse(DownloadRetry.isPermanent(429))
    }

    @Test
    fun `a server error and a dropped connection are retryable`() {
        assertFalse(DownloadRetry.isPermanent(500))
        assertFalse(DownloadRetry.isPermanent(502))
        assertFalse(DownloadRetry.isPermanent(503))
    }

    @Test
    fun `a failed page gets a second pass unless another attempt cannot change it`() {
        // No record of a failure at all: the page was never tried, so it is worth a pass.
        assertTrue(DownloadRetry.shouldRetryAfterChapter(null))
        assertTrue(DownloadRetry.shouldRetryAfterChapter(IOException("connection reset")))
        assertTrue(DownloadRetry.shouldRetryAfterChapter(HttpStatusException(503, "busy")))
        assertTrue(DownloadRetry.shouldRetryAfterChapter(HttpStatusException(408, "timeout")))
        assertFalse(DownloadRetry.shouldRetryAfterChapter(HttpStatusException(404, "gone")))
        assertFalse(DownloadRetry.shouldRetryAfterChapter(HttpStatusException(403, "denied")))
        // A page the app itself refused for size is final, and an Error ends the chapter.
        assertFalse(
            DownloadRetry.shouldRetryAfterChapter(PermanentTransferException("over the 32 MB limit"))
        )
        assertFalse(DownloadRetry.shouldRetryAfterChapter(OutOfMemoryError()))
    }

    @Test
    fun `an out of memory error is not retried`() {
        // The retry helper catches Throwable. Without this rule it paused four times and
        // spent memory that was already gone.
        assertFalse(DownloadRetry.shouldRetry(OutOfMemoryError()))
        assertFalse(DownloadRetry.shouldRetry(StackOverflowError()))
    }

    @Test
    fun `a local ceiling is not retried`() {
        assertFalse(DownloadRetry.shouldRetry(PermanentTransferException("over the 32 MB limit")))
    }

    @Test
    fun `an HTTP refusal follows the permanent rule`() {
        assertFalse(DownloadRetry.shouldRetry(HttpStatusException(404, "gone")))
        assertFalse(DownloadRetry.shouldRetry(HttpStatusException(403, "denied")))
        assertTrue(DownloadRetry.shouldRetry(HttpStatusException(503, "busy")))
        assertTrue(DownloadRetry.shouldRetry(HttpStatusException(408, "timeout")))
        assertTrue(DownloadRetry.shouldRetry(HttpStatusException(429, "slow down")))
    }

    @Test
    fun `a socket failure is retried`() {
        assertTrue(DownloadRetry.shouldRetry(IOException("unexpected end of stream")))
        assertTrue(DownloadRetry.shouldRetry(java.net.SocketTimeoutException("read timed out")))
    }

    @Test
    fun `the total attempt budget is what the page path documents`() {
        // Four attempts: the first one plus three retries.
        assertEquals(3, DownloadRetry.MAX_RETRIES)
    }
}
