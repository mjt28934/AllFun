package app.allfun.data.repo

import app.allfun.data.db.EpisodeEntity
import app.allfun.data.db.ProgressEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Switching a title to another source must not lose the reader's place or their read
 * chapters. Both are matched by chapter number first, because ids do not survive a switch.
 */
class SourceSwitchTest {

    private fun episode(
        id: String,
        title: String,
        number: Double = 0.0,
        season: Int = 0,
        read: Boolean = false,
        pageCount: Int? = null
    ) = EpisodeEntity(
        mediaId = "m1",
        id = id,
        orderIndex = 0,
        title = title,
        season = season,
        number = number,
        pageCount = pageCount,
        read = read
    )

    @Test
    fun numberedChaptersMatchAcrossSources() {
        val old = episode("a1", "Ch. 5", number = 5.0)
        val candidates = listOf(
            episode("b1", "Chapter 4", number = 4.0),
            episode("b2", "Chapter 5", number = 5.0),
            episode("b3", "Chapter 6", number = 6.0)
        )

        assertEquals("b2", SourceSwitch.match(old, candidates)?.id)
    }

    @Test
    fun aChapterNumberFromAnotherSeasonDoesNotMatch() {
        val old = episode("a1", "Episode 5", number = 5.0, season = 1)
        val candidates = listOf(episode("b1", "Episode 5", number = 5.0, season = 2))

        assertNull(SourceSwitch.match(old, candidates))
    }

    @Test
    fun unnumberedChaptersFallBackToATitleThatIsUnique() {
        val old = episode("a1", "One-shot: The Beach", number = 0.0)
        val candidates = listOf(
            episode("b1", "One-Shot - The Beach!", number = 0.0),
            episode("b2", "Omake", number = 0.0)
        )

        assertEquals("b1", SourceSwitch.match(old, candidates)?.id)
    }

    @Test
    fun aTitleSharedBySeveralChaptersDoesNotGuess() {
        // Every chapter is called "Chapter" because the source dropped the numbers; picking
        // one would move the reader to a random place.
        val old = episode("a1", "Chapter", number = 0.0)
        val candidates = listOf(
            episode("b1", "Chapter", number = 0.0),
            episode("b2", "Chapter", number = 0.0)
        )

        assertNull(SourceSwitch.match(old, candidates))
    }

    @Test
    fun theFractionReadTransfersInsteadOfThePageIndex() {
        // 6 of 10 pages on the old source is 60%; the new source has 30 pages, so 18.
        val old = episode("a1", "Ch. 5", number = 5.0)
        val new = episode("b1", "Chapter 5", number = 5.0, pageCount = 30)
        val progress = ProgressEntity(mediaId = "m1", episodeId = "a1", position = 6, total = 10)

        val carried = SourceSwitch.carryProgress(progress, listOf(old), listOf(new))

        assertEquals("b1", carried?.episodeId)
        assertEquals(18L, carried?.position)
        assertEquals(30L, carried?.total)
    }

    @Test
    fun aChapterWithNoKnownPageCountKeepsTheOldTotal() {
        val old = episode("a1", "Ch. 5", number = 5.0)
        val new = episode("b1", "Chapter 5", number = 5.0, pageCount = null)
        val progress = ProgressEntity(mediaId = "m1", episodeId = "a1", position = 4, total = 8)

        val carried = SourceSwitch.carryProgress(progress, listOf(old), listOf(new))

        // The fraction is preserved against the old total rather than inventing a page count.
        assertEquals(4L, carried?.position)
        assertEquals(8L, carried?.total)
    }

    @Test
    fun noProgressOrNoMatchCarriesNothing() {
        val old = episode("a1", "Ch. 5", number = 5.0)
        val new = episode("b1", "Chapter 5", number = 5.0)

        assertNull(SourceSwitch.carryProgress(null, listOf(old), listOf(new)))
        assertNull(
            SourceSwitch.carryProgress(
                ProgressEntity(mediaId = "m1", episodeId = "a1", position = 1, total = 2),
                listOf(old),
                listOf(episode("b9", "Chapter 40", number = 40.0))
            )
        )
    }

    @Test
    fun readChaptersCarryOverByNumber() {
        val old = listOf(
            episode("a1", "Ch. 1", number = 1.0, read = true),
            episode("a2", "Ch. 2", number = 2.0, read = false),
            episode("a3", "Ch. 3", number = 3.0, read = true)
        )
        val new = listOf(
            episode("b1", "Chapter 1", number = 1.0),
            episode("b2", "Chapter 2", number = 2.0),
            episode("b3", "Chapter 3", number = 3.0)
        )

        val read = SourceSwitch.readChapterIds(old, new)

        assertEquals(setOf("b1", "b3"), read)
    }

    @Test
    fun aReadChapterWithNoCounterpartIsSkipped() {
        val old = listOf(episode("a1", "Ch. 1", number = 1.0, read = true))
        val new = listOf(episode("b1", "Chapter 9", number = 9.0))

        assertTrue(SourceSwitch.readChapterIds(old, new).isEmpty())
    }
}
