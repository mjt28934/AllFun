package app.allfun.data.model

import org.junit.Assert.assertEquals
import org.junit.Test

class PlaybackResumeTest {

    @Test
    fun unfinishedEpisodeResumesWhereItWas() {
        assertEquals(90_000L, PlaybackResume.at(90_000L, 3_600_000L))
    }

    @Test
    fun startOfFileStaysAtZero() {
        assertEquals(0L, PlaybackResume.at(0L, 3_600_000L))
        assertEquals(0L, PlaybackResume.at(-5L, 3_600_000L))
    }

    @Test
    fun finishedEpisodeStartsOver() {
        assertEquals(0L, PlaybackResume.at(3_600_000L, 3_600_000L))
        assertEquals(0L, PlaybackResume.at(3_596_000L, 3_600_000L))
    }

    @Test
    fun aPositionJustBeforeTheEndStillResumes() {
        assertEquals(3_594_000L, PlaybackResume.at(3_594_000L, 3_600_000L))
    }

    @Test
    fun unknownDurationKeepsThePosition() {
        assertEquals(120_000L, PlaybackResume.at(120_000L, 0L))
        assertEquals(120_000L, PlaybackResume.at(120_000L, -1L))
    }

    @Test
    fun aPositionPastTheLengthIsTreatedAsFinished() {
        // The row can be longer than the release actually is; the viewer finished it.
        assertEquals(0L, PlaybackResume.at(4_000_000L, 3_600_000L))
    }
}
