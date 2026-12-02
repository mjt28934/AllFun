package app.allfun.data.model

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Subtitle labels and formats are what the player's language picker shows, so they are
 * pinned here: an addon's own label wins, a readable name is derived from the code when it
 * has none, and a format is guessed from the URL so Media3 gets the right parser.
 */
class SubtitleTrackTest {

    @Test
    fun addonLabelIsPreferredOverTheLanguageName() {
        val track = SubtitleTrack(lang = "pt-BR", url = "https://x/a.vtt", label = "Brazilian")

        assertEquals("Brazilian", track.displayLabel)
    }

    @Test
    fun blankAddonLabelFallsBackToTheLanguageName() {
        val track = SubtitleTrack(lang = "pt-BR", url = "https://x/a.vtt", label = "  ")

        assertEquals("Portuguese (Brazil)", track.displayLabel)
    }

    @Test
    fun regionalCodesFallBackToTheBaseLanguage() {
        assertEquals("English", SubtitleTrack.languageName("en-GB"))
        // Addons write either separator; both name the same language.
        assertEquals("Portuguese (Brazil)", SubtitleTrack.languageName("pt_br"))
    }

    @Test
    fun languageNamesSentByAddonsAreUnderstood() {
        assertEquals("Japanese", SubtitleTrack.languageName("Japanese"))
    }

    @Test
    fun unknownCodesAreShownRatherThanHidden() {
        assertEquals("XY", SubtitleTrack.languageName("xy"))
        assertEquals("Unlabelled", SubtitleTrack.languageName("und"))
        assertEquals("Unlabelled", SubtitleTrack.languageName(""))
    }

    @Test
    fun formatComesFromTheExtensionAndIgnoresAQueryString() {
        assertEquals("srt", SubtitleTrack("en", "https://x/a.srt").format)
        assertEquals("srt", SubtitleTrack("en", "https://x/a.srt?token=1").format)
        assertEquals("ass", SubtitleTrack("en", "https://x/a.ASS").format)
        assertEquals("ass", SubtitleTrack("en", "https://x/a.ssa").format)
        assertEquals("ttml", SubtitleTrack("en", "https://x/a.ttml").format)
        // Addons that serve cues from a script endpoint still mean WebVTT.
        assertEquals("vtt", SubtitleTrack("en", "https://x/subtitles/en").format)
    }
}
