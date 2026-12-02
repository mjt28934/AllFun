package app.allfun.data.download

import app.allfun.data.model.SubtitleTrack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A downloaded film used to play with no subtitles, because only the video was saved.
 * Subtitles now travel next to it as `<video>.<lang>.<ext>`, and this is the matching rule
 * that finds them again: same stem, subtitle extension, language read from the file name.
 */
class SubtitleSidecarTest {

    private fun file(name: String, size: Long = 100L) =
        Sibling(name = name, size = size, url = "file:///downloads/$name")

    @Test
    fun findsBothSubtitlesSavedBesideTheVideo() {
        val tracks = DownloadManager.sidecarTracks(
            "Dune.2021.mp4",
            listOf(
                file("Dune.2021.mp4", size = 5_000L),
                file("Dune.2021.en.vtt"),
                file("Dune.2021.pt-BR.srt")
            )
        )

        assertEquals(listOf("en", "pt-BR"), tracks.map(SubtitleTrack::lang))
        assertTrue(tracks.all { it.url.startsWith("file:///downloads/") })
    }

    @Test
    fun ignoresANeighbouringEpisodesSubtitles() {
        // A season download puts every episode in one folder; the subtitle of E02 must not
        // attach itself to E01 just because it shares the directory.
        val tracks = DownloadManager.sidecarTracks(
            "S01E01.mp4",
            listOf(
                file("S01E02.en.vtt"),
                file("S01E01.en.vtt")
            )
        )

        assertEquals(listOf("en"), tracks.map(SubtitleTrack::lang))
        assertTrue(tracks.single().url.endsWith("S01E01.en.vtt"))
    }

    @Test
    fun ignoresNonSubtitleFilesAndEmptyOnes() {
        val tracks = DownloadManager.sidecarTracks(
            "Film.mkv",
            listOf(
                file("Film.mkv.part"),
                file("Film.jpg"),
                file("Film.en.vtt", size = 0L)
            )
        )

        assertEquals(emptyList<SubtitleTrack>(), tracks)
    }

    @Test
    fun namesWithDotsKeepTheirFullStem() {
        // "Blade.Runner.2049.2017.mp4" must look for "...2017.<lang>.vtt", not "...2049".
        val tracks = DownloadManager.sidecarTracks(
            "Blade.Runner.2049.2017.mp4",
            listOf(file("Blade.Runner.2049.2017.en.ass"))
        )

        assertEquals("en", tracks.single().lang)
        assertEquals("ass", tracks.single().format)
    }

    @Test
    fun aSidecarWithoutALanguageIsStillOffered() {
        val tracks = DownloadManager.sidecarTracks("Film.mp4", listOf(file("Film..vtt")))

        assertEquals("und", tracks.single().lang)
        assertEquals("Unlabelled", tracks.single().displayLabel)
    }

    @Test
    fun theNameWrittenForALanguageIsFoundAgainOnPlayback() {
        // saveSubtitle sanitises the addon's language and lowercases it; the listing must
        // still recognise the file and produce the same language back.
        val language = DownloadStorage.safeName("pt-BR").lowercase()
        val written = "Film.2021.$language.vtt"

        val track = DownloadManager.sidecarTracks("Film.2021.mp4", listOf(file(written))).single()

        assertEquals("pt-br", track.lang)
        assertEquals("Portuguese (Brazil)", track.displayLabel)
    }
}
