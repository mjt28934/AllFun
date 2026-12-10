package app.allfun.ui.player

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Captions used to be drawn at the bottom of the picture, behind the seek bar and the chip row.
 * These are the two numbers that decide where they go and what a skip button actually reports.
 */
class PlayerLayoutTest {

    /** Nothing covers the picture, so the captions stay on its bottom edge. */
    @Test
    fun `no chrome leaves the captions alone`() {
        assertEquals(0f, captionLiftFraction(1080, 1080, 0), 0.0001f)
    }

    /** A full-bleed landscape film: the chrome sits over the picture, so captions move up. */
    @Test
    fun `chrome over a full-bleed video lifts the captions clear of it`() {
        assertEquals(0.30f, captionLiftFraction(1080, 1080, 324), 0.0001f)
    }

    /** A portrait picture is letterboxed above the chrome and must not jump to mid-video. */
    @Test
    fun `a letterboxed video ignores chrome that is below it`() {
        assertEquals(0f, captionLiftFraction(455, 2340, 520), 0.0001f)
    }

    /** A letterboxed video with chrome reaching into its lower edge only moves a little. */
    @Test
    fun `a partial overlap only nudges the captions`() {
        assertEquals(0.268f, captionLiftFraction(1000, 1080, 300, 8f), 0.0001f)
    }

    /** A menu row can make the chrome taller than the film; the fraction stays usable. */
    @Test
    fun `a very tall chrome is capped`() {
        assertEquals(0.5f, captionLiftFraction(300, 1080, 900), 0.0001f)
    }

    /** Before the first layout the view has no size; nothing is moved. */
    @Test
    fun `an unmeasured view is left alone`() {
        assertEquals(0f, captionLiftFraction(0, 0, 400), 0.0001f)
    }

    @Test
    fun `a skip in the middle of the film moves by the step`() {
        assertEquals(70_000L, seekTargetMs(60_000L, 10_000L, 90_000L))
        assertEquals(50_000L, seekTargetMs(60_000L, -10_000L, 90_000L))
    }

    /** Forward at the end has to report the end, not a position past it. */
    @Test
    fun `forward stops at the end of the film`() {
        assertEquals(90_000L, seekTargetMs(85_000L, 10_000L, 90_000L))
        assertEquals(90_000L, seekTargetMs(90_062L, 10_000L, 90_000L))
    }

    @Test
    fun `rewind stops at the start of the film`() {
        assertEquals(0L, seekTargetMs(4_000L, -10_000L, 90_000L))
    }

    /** Live or still-probing streams have no duration yet; only the start is a hard limit. */
    @Test
    fun `an unknown duration still cannot go before the start`() {
        assertEquals(0L, seekTargetMs(3_000L, -10_000L, 0L))
        assertEquals(13_000L, seekTargetMs(3_000L, 10_000L, 0L))
        assertEquals(13_000L, seekTargetMs(3_000L, 10_000L, -1L))
    }

    /** A normal skip keeps its direction and its distance. */
    @Test
    fun `a skip with room to move reports the move`() {
        assertEquals(
            PlayerGestureFeedback.Seek(10_000L, 70_000L),
            skipFeedback(60_000L, 10_000L, 90_000L)
        )
        assertEquals(
            PlayerGestureFeedback.Seek(-4_000L, 0L),
            skipFeedback(4_000L, -10_000L, 90_000L)
        )
    }

    /** Pressing forward at the end says so, instead of claiming a rewind of nothing. */
    @Test
    fun `forward at the end reports the end`() {
        // Landing exactly on the end is still a real move, so it keeps the seek bubble.
        assertEquals(
            PlayerGestureFeedback.Seek(5_000L, 90_000L),
            skipFeedback(85_000L, 10_000L, 90_000L)
        )
        // Already there (the position can sit a frame past the duration): nothing to move.
        assertEquals(
            PlayerGestureFeedback.Edge(atEnd = true, positionMs = 90_000L),
            skipFeedback(90_062L, 10_000L, 90_000L)
        )
        assertEquals(
            PlayerGestureFeedback.Edge(atEnd = true, positionMs = 90_000L),
            skipFeedback(90_000L, 10_000L, 90_000L)
        )
    }

    @Test
    fun `rewind at the start reports the start`() {
        assertEquals(
            PlayerGestureFeedback.Edge(atEnd = false, positionMs = 0L),
            skipFeedback(0L, -10_000L, 90_000L)
        )
    }
}
