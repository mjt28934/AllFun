package app.allfun.ui.settings

import app.allfun.data.settings.PlaybackSpeed
import app.allfun.data.settings.SeekStep
import app.allfun.data.settings.Settings
import app.allfun.data.settings.VideoFit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/** The Settings hub rows summarise a page in one line; the Playback row used to say "Fit Fit". */
class SettingsSubtitleTest {

    @Test
    fun playbackSubtitleSpellsOutTheFitChoiceOnce() {
        val text = playbackSubtitle(
            Settings(
                playbackSpeed = PlaybackSpeed.NORMAL,
                videoFit = VideoFit.FIT,
                seekStep = SeekStep.TEN
            )
        )
        assertEquals("Speed 1× · Fit to screen · Skip 10s", text)
        assertFalse(text.contains("Fit Fit"))
    }

    @Test
    fun playbackSubtitleNamesEveryFitChoice() {
        assertEquals(
            "Speed 1.5× · Fill the screen · Skip 30s",
            playbackSubtitle(
                Settings(
                    playbackSpeed = PlaybackSpeed.ONE_AND_HALF,
                    videoFit = VideoFit.FILL,
                    seekStep = SeekStep.THIRTY
                )
            )
        )
        assertEquals(
            "Speed 0.5× · Zoom to fill · Skip 5s",
            playbackSubtitle(
                Settings(
                    playbackSpeed = PlaybackSpeed.HALF,
                    videoFit = VideoFit.ZOOM,
                    seekStep = SeekStep.FIVE
                )
            )
        )
    }
}
