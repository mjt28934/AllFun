package app.allfun.data.download

import app.allfun.data.db.DownloadEntity
import app.allfun.data.db.DownloadStatus
import app.allfun.data.model.MediaKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.Locale

/**
 * The path and naming rules the download queue used to carry inline.
 *
 * These were spread through a 1,400-line `DownloadManager`, where the only way to check
 * them was to start a download. They are pure functions now, which is the point of the
 * split: a folder that lands in the wrong place and a page named with the wrong extension
 * are both silent failures, and this is the cheapest place to catch them.
 */
class DownloadLayoutTest {

    @get:Rule
    val temp = TemporaryFolder()

    private fun row(
        kind: MediaKind = MediaKind.SERIES,
        title: String = "Show",
        unit: String = "Episode 1"
    ) = DownloadEntity(
        key = "m1|e1",
        mediaId = "m1",
        unitId = "e1",
        kind = kind,
        mediaTitle = title,
        unitTitle = unit,
        status = DownloadStatus.QUEUED
    )

    @Test
    fun `a unit gets its own folder under its title`() {
        assertEquals(
            listOf("Movies", "Show", "Episode 1"),
            DownloadLayout.unitSegments(row())
        )
    }

    @Test
    fun `a video shares the title folder so a season stays together`() {
        assertEquals(listOf("Movies", "Show"), DownloadLayout.titleSegments(row()))
    }

    @Test
    fun `an episode name carries its season and number`() {
        val episode = row(unit = "Episode 1").copy(unitNumber = 1.0, unitSeason = 1)
        assertEquals("S01E01 - Episode 1", DownloadLayout.videoName(episode))
    }

    @Test
    fun `two seasons naming their first episode the same do not share a file`() {
        // This is the bug: the folder is shared, so the name alone has to tell them apart.
        val first = row(unit = "Episode 1").copy(unitNumber = 1.0, unitSeason = 1)
        val second = row(unit = "Episode 1").copy(unitNumber = 1.0, unitSeason = 2)
        assertNotEquals(DownloadLayout.videoName(first), DownloadLayout.videoName(second))
    }

    @Test
    fun `two episodes with the same label in one season do not share a file`() {
        // Addons do repeat a label ("Episode 1", "Pilot"); the number is what disambiguates.
        val a = row(unit = "Episode 1").copy(unitNumber = 3.0, unitSeason = 1)
        val b = row(unit = "Episode 1").copy(unitNumber = 4.0, unitSeason = 1)
        assertNotEquals(DownloadLayout.videoName(a), DownloadLayout.videoName(b))
    }

    @Test
    fun `an episode with no season still gets a unique prefix`() {
        val episode = row(unit = "Pilot").copy(unitNumber = 2.0, unitSeason = 0)
        assertEquals("E02 - Pilot", DownloadLayout.videoName(episode))
    }

    @Test
    fun `a film keeps its title as its file name`() {
        val film = row(kind = MediaKind.MOVIE, unit = "Film (2021)").copy(
            unitNumber = 0.0,
            unitSeason = 0
        )
        assertEquals("Film (2021)", DownloadLayout.videoName(film))
    }

    @Test
    fun `a row from before the season was stored keeps its old name`() {
        // unitNumber 0 is what a row queued before this change has; renaming its file now
        // would leave the bytes on disk under a name nothing points at.
        val legacy = row(unit = "Episode 1").copy(unitNumber = 0.0, unitSeason = 0)
        assertEquals("Episode 1", DownloadLayout.videoName(legacy))
    }

    @Test
    fun `an episode number with no label is still unique`() {
        val episode = row(unit = "..").copy(unitNumber = 7.0, unitSeason = 1)
        assertEquals("S01E07 - item", DownloadLayout.videoName(episode))
    }

    @Test
    fun `a manga chapter and a film never share a folder`() {
        val manga = DownloadLayout.unitSegments(row(kind = MediaKind.MANGA))
        val film = DownloadLayout.unitSegments(row(kind = MediaKind.MOVIE))
        assertEquals("Manga", manga.first())
        assertEquals("Movies", film.first())
    }

    @Test
    fun `a title with a separator cannot escape its folder`() {
        val segments = DownloadLayout.unitSegments(row(title = "Show/../../etc"))
        // The separators become underscores, so the result is one folder name, not a walk.
        assertEquals("Show_.._.._etc", segments[1])
        assertEquals(3, segments.size)
    }

    @Test
    fun `pages are numbered from one and carry the real extension`() {
        assertEquals("page_001.jpg", DownloadLayout.pageName(0, "https://cdn/a/1"))
        assertEquals("page_010.png", DownloadLayout.pageName(9, "https://cdn/a/10.png"))
        assertEquals("page_100.webp", DownloadLayout.pageName(99, "https://cdn/a/p.webp?sig=1"))
    }

    /**
     * `String.format` without a locale writes the device's own digits. On an Arabic or
     * Persian phone that put `page_٠٠١.jpg` on disk: a different name from the one the
     * manifest listed, so the chapter could be downloaded and then never open.
     */
    @Test
    fun `page numbers keep latin digits on a locale that writes others`() {
        val original = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag("ar-EG"))
            assertEquals("page_001.jpg", DownloadLayout.pageName(0, "https://cdn/a/1"))
            assertEquals("page_042.webp", DownloadLayout.pageName(41, "https://cdn/a/42.webp"))
        } finally {
            Locale.setDefault(original)
        }
    }

    @Test
    fun `an extension is only taken from a file-like suffix`() {
        assertEquals(".jpg", DownloadLayout.extensionFor("https://cdn/a/1", "jpg"))
        // A query string is not an extension, and neither is a very long segment.
        assertEquals(".jpg", DownloadLayout.extensionFor("https://cdn/a/image?id=x.png", "jpg"))
        assertEquals(".jpg", DownloadLayout.extensionFor("https://cdn/a/toolong", "jpg"))
    }

    @Test
    fun `a subtitle keeps its language in the file name`() {
        assertEquals(
            "Film.2021.en.vtt",
            DownloadLayout.subtitleName("Film.2021.mp4", "en", "vtt")
        )
        assertEquals(
            "Film.2021.pt-br.srt",
            DownloadLayout.subtitleName("Film.2021.mp4", "pt-BR", "srt")
        )
    }

    @Test
    fun `a language from an addon cannot become a folder`() {
        val name = DownloadLayout.subtitleName("Film.mp4", "EN/Sub", "vtt")
        assertEquals("Film.en_sub.vtt", name)
    }

    @Test
    fun `a neighbouring episode's subtitles are not picked up`() {
        val files = listOf(
            Sibling("Show.S01E01.en.vtt", 100L, "file:///a"),
            Sibling("Show.S01E02.en.vtt", 100L, "file:///b"),
            Sibling("Show.S01E01.mp4", 5_000L, "file:///c")
        )
        val tracks = DownloadLayout.sidecarTracks("Show.S01E01.mp4", files)
        assertEquals(listOf("en"), tracks.map { it.lang })
        assertEquals("file:///a", tracks.single().url)
    }

    @Test
    fun `an empty subtitle file is ignored`() {
        val tracks = DownloadLayout.sidecarTracks(
            "Film.mp4",
            listOf(Sibling("Film.en.vtt", 0L, "file:///empty"))
        )
        assertEquals(emptyList<Any>(), tracks)
    }

    @Test
    fun `a sidecar is recognised by its video's stem, not by any subtitle name`() {
        assertTrue(DownloadLayout.isSidecar("Show.S01E01.mp4", "Show.S01E01.en.vtt"))
        assertTrue(DownloadLayout.isSidecar("Film.mp4", "Film.pt-BR.srt"))
        assertFalse(DownloadLayout.isSidecar("Show.S01E01.mp4", "Show.S01E02.en.vtt"))
        assertFalse(DownloadLayout.isSidecar("Film.mp4", "Film.mp4"))
        assertFalse(DownloadLayout.isSidecar("Film.mp4", "Film.en.txt"))
    }

    @Test
    fun `novel text is escaped into paragraphs`() {
        val html = DownloadLayout.novelHtml("One & two\nstill two\n\nThree <four>")
        // `&` and `<` must be escaped; `>` is harmless in text and is left alone, which is
        // what the old inline version did and what a reader renders identically.
        assertEquals("<p>One &amp; two\nstill two</p>\n<p>Three &lt;four></p>", html)
    }

    @Test
    fun `subtitle mime types match their extension`() {
        assertEquals("text/vtt", DownloadLayout.subtitleMime("vtt"))
        assertEquals("application/x-subrip", DownloadLayout.subtitleMime("srt"))
        assertEquals("text/x-ssa", DownloadLayout.subtitleMime("ass"))
        assertEquals("text/x-ssa", DownloadLayout.subtitleMime("ssa"))
        assertEquals("text/vtt", DownloadLayout.subtitleMime("unknown"))
    }

    @Test
    fun `the manifest name is stable`() {
        assertEquals("pages.json", DownloadLayout.PAGES_MANIFEST)
        assertNull(null)
    }
}
