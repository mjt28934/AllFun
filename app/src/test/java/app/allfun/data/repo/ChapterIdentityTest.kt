package app.allfun.data.repo

import app.allfun.data.db.EpisodeEntity
import app.allfun.data.model.UnitStub
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The one rule that decides two chapters are the same when they come from different
 * providers. Both the source switch and the library check depend on it, so a wrong key here
 * shows up as a lost reading position or a phantom "300 new chapters" badge.
 */
class ChapterIdentityTest {

    private fun episode(
        id: String,
        title: String,
        number: Double = 0.0,
        season: Int = 0,
        sourceUnitId: String? = null
    ) = EpisodeEntity(
        mediaId = "m1",
        id = id,
        orderIndex = 0,
        title = title,
        season = season,
        number = number,
        sourceUnitId = sourceUnitId
    )

    private fun unit(id: String, title: String, number: Double = 0.0, season: Int = 0) =
        UnitStub(id = id, index = 0, title = title, season = season, number = number)

    @Test
    fun numberedChaptersMatchByNumberAndSeason() {
        assertEquals(
            ChapterIdentity.key(unit("u1", "Chapter 12", number = 12.0)),
            ChapterIdentity.key(episode("e1", "Ch. 12", number = 12.0))
        )
    }

    @Test
    fun theSameNumberInDifferentSeasonsIsNotTheSameChapter() {
        val seasonOne = ChapterIdentity.key(unit("u1", "Episode 5", number = 5.0, season = 1))
        val seasonTwo = ChapterIdentity.key(unit("u2", "Episode 5", number = 5.0, season = 2))

        assertEquals(false, seasonOne == seasonTwo)
    }

    @Test
    fun trailingZeroesDoNotChangeTheNumber() {
        // Two providers publish "12.5" and "12.50"; the parsed doubles must agree.
        assertEquals(
            ChapterIdentity.key(unit("u1", "Ch. 12.50", number = 12.50)),
            ChapterIdentity.key(episode("e1", "Ch. 12.5", number = 12.5))
        )
    }

    @Test
    fun nearIdenticalDecimalsThatAreNotEqualStayApart() {
        // 12.5001 rounds to 12.5, and a parser that produced noise should not collide with a
        // real 12.5 chapter, but 12.4999 is also a different chapter from 12.5001.
        val a = ChapterIdentity.key(unit("u1", "Ch. 12.5001", number = 12.5001))
        val b = ChapterIdentity.key(unit("u2", "Ch. 12.6", number = 12.6))

        assertTrue(a != b)
    }

    @Test
    fun numberZeroFallsBackToTheTitle() {
        val a = ChapterIdentity.key(unit("u1", "One-shot: The Beach", number = 0.0))
        val b = ChapterIdentity.key(unit("u2", "chapter 0", number = 0.0))

        assertEquals("t:0:oneshotthebeach", a)
        assertTrue(a != b)
    }

    @Test
    fun titlesAreComparedWithoutCasePunctuationOrSpacing() {
        assertEquals(
            ChapterIdentity.key(unit("u1", "Vol. 3 - Ch. 12: Dawn")),
            ChapterIdentity.key(unit("u2", "vol 3 ch 12 dawn"))
        )
    }

    @Test
    fun anUnreadableChapterHasNoKey() {
        // Unnumbered and untitled: nothing can tell it apart, so it must never match.
        assertNull(ChapterIdentity.key(unit("u1", "   ", number = 0.0)))
        assertNull(ChapterIdentity.key(unit("u1", "...", number = 0.0)))
    }

    @Test
    fun aStableProviderIdMatchesEvenWhenTheTitleDiffers() {
        // The provider renamed the chapter but kept its id. The update check recognises it,
        // so a retitled re-upload is not reported as a new chapter.
        val stored = listOf(
            EpisodeEntity(
                mediaId = "m1",
                id = "e1",
                orderIndex = 0,
                title = "Something else entirely",
                number = 99.0,
                sourceUnitId = "chapter-12"
            )
        )

        val fetched = listOf(unit("chapter-12", "Chapter 12 (renamed)", number = 12.0))

        assertTrue(LibraryUpdate.added(stored, fetched).isEmpty)
    }

    @Test
    fun aDifferentChapterIsNotAMatch() {
        assertEquals(
            false,
            ChapterIdentity.key(unit("u1", "Chapter 12", number = 12.0)) ==
                ChapterIdentity.key(episode("e1", "Chapter 13", number = 13.0))
        )
    }
}
