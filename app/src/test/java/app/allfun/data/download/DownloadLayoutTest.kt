package app.allfun.data.download

import app.allfun.data.db.DownloadEntity
import app.allfun.data.db.DownloadStatus
import app.allfun.data.model.MediaKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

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
