package eu.kanade.tachiyomi.source.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The lib 1.6 extension surface, which extensions probe by reflection before they use it.
 *
 * A missing member does not crash an extension: it checks for the setter and silently
 * falls back to the old single-value field. These tests pin the members that the probe
 * looks for so the modern path keeps being taken.
 */
class SourceModelTest {

    @Test
    fun `a new chapter reports no scanlators`() {
        assertEquals(emptyList<String>(), SChapter.create().scanlators)
    }

    @Test
    fun `scanlators round-trip through the chapter`() {
        val chapter = SChapter.create()
        chapter.scanlators = listOf("Group A", "Group B")
        assertEquals(listOf("Group A", "Group B"), chapter.scanlators)
    }

    @Test
    fun `a new chapter has no thumbnail`() {
        assertNull(SChapter.create().thumbnail)
    }

    @Test
    fun `a thumbnail keeps its url and aspect ratio`() {
        val thumbnail = SChapter.Thumbnail("https://img.example/ch1.jpg", 0.75)
        assertEquals("https://img.example/ch1.jpg", thumbnail.url)
        assertEquals(0.75, thumbnail.aspectRatio, 0.0)

        val chapter = SChapter.create()
        chapter.thumbnail = thumbnail
        assertEquals(thumbnail, chapter.thumbnail)
    }

    @Test
    fun `a new manga reports no genres`() {
        assertEquals(emptyList<String>(), SManga.create().genres)
    }

    @Test
    fun `genres round-trip through the manga and leave the old field alone`() {
        val manga = SManga.create()
        manga.genres = listOf("Action", "Romance")
        assertEquals(listOf("Action", "Romance"), manga.genres)
        assertNull(manga.genre)
    }
}
