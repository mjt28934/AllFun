package app.allfun.data.download

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What to do when a large file is already partly on disk. The status code is the server's
 * answer to a Range request, and each answer has exactly one safe action.
 */
class DownloadResumeTest {

    @Test
    fun a206ToARangeRequestContinuesAfterTheBytesOnDisk() {
        val plan = DownloadResume.plan(
            alreadyOnDisk = 4_000,
            status = 206,
            contentLength = 6_000,
            ranged = true
        )

        assertEquals(DownloadResume.Continue(4_000, 10_000), plan)
    }

    @Test
    fun a206WithNoReportedLengthContinuesButLeavesTheTotalUnknown() {
        val plan = DownloadResume.plan(
            alreadyOnDisk = 100,
            status = 206,
            contentLength = -1,
            ranged = true
        )

        assertEquals(DownloadResume.Continue(100, -1), plan)
    }

    @Test
    fun a200MeansTheServerIgnoredTheRangeAndThePartialCopyMustBeDiscarded() {
        val plan = DownloadResume.plan(
            alreadyOnDisk = 4_000,
            status = 200,
            contentLength = 10_000,
            ranged = true
        )

        assertEquals(DownloadResume.Restart(10_000), plan)
    }

    @Test
    fun a416MeansWhatIsOnDiskIsAlreadyTheWholeFile() {
        val plan = DownloadResume.plan(
            alreadyOnDisk = 10_000,
            status = 416,
            contentLength = 0,
            ranged = true
        )

        assertEquals(DownloadResume.AlreadyComplete, plan)
    }

    @Test
    fun aFreshDownloadWithNothingOnDiskAlwaysRestarts() {
        // Without an offset there is nothing to continue from, whatever the status says.
        assertEquals(
            DownloadResume.Restart(-1),
            DownloadResume.plan(alreadyOnDisk = 0, status = 206, contentLength = -1, ranged = true)
        )
        assertEquals(
            DownloadResume.Restart(500),
            DownloadResume.plan(alreadyOnDisk = 0, status = 416, contentLength = 500, ranged = true)
        )
    }

    @Test
    fun anUnrangedRequestNeverContinues() {
        // The caller did not ask to resume, so a 206-shaped answer must not be appended to.
        listOf(200, 206, 416, 500).forEach { status ->
            val plan = DownloadResume.plan(
                alreadyOnDisk = 1_000,
                status = status,
                contentLength = 2_000,
                ranged = false
            )
            assertTrue("status $status", plan is DownloadResume.Restart)
        }
    }

    @Test
    fun aNegativeOffsetIsTreatedAsZero() {
        val plan = DownloadResume.plan(
            alreadyOnDisk = -5,
            status = 200,
            contentLength = 42,
            ranged = true
        )

        assertEquals(DownloadResume.Restart(42), plan)
    }
}
