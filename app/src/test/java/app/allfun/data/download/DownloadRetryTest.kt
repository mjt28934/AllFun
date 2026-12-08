package app.allfun.data.download

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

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
    fun `a failed page gets a second pass unless the host refused it`() {
        assertTrue(DownloadRetry.shouldRetryAfterChapter(null))
        assertTrue(DownloadRetry.shouldRetryAfterChapter(503))
        assertTrue(DownloadRetry.shouldRetryAfterChapter(408))
        assertFalse(DownloadRetry.shouldRetryAfterChapter(404))
        assertFalse(DownloadRetry.shouldRetryAfterChapter(403))
    }

    @Test
    fun `the total attempt budget is what the page path documents`() {
        // Four attempts: the first one plus three retries.
        assertEquals(3, DownloadRetry.MAX_RETRIES)
    }
}
