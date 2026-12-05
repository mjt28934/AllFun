package app.allfun.data.repo

import app.allfun.data.db.DownloadEntity
import app.allfun.data.db.EpisodeEntity
import app.allfun.data.db.ProgressEntity
import app.allfun.data.db.ReadingMarkEntity
import app.allfun.data.model.MediaKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What survives when a title moves to another provider.
 *
 * The database writes cannot be exercised here, but the decision they implement can, and
 * that decision is where a migration goes wrong: progress attached to a chapter that is no
 * longer first, a download re-pointed at the wrong chapter, a mark silently dropped. Every
 * case below is one the old provider and the new one can genuinely disagree about.
 */
class SourceMigrationPlanTest {

    private fun episode(
        id: String,
        number: Double,
        title: String = "Chapter $number",
        pageCount: Int? = null,
        read: Boolean = false
    ) = EpisodeEntity(
        mediaId = "m1",
        id = id,
        orderIndex = number.toInt(),
        title = title,
        number = number,
        pageCount = pageCount,
        read = read
    )

    private fun download(unitId: String, key: String = "m1|$unitId") = DownloadEntity(
        key = key,
        mediaId = "m1",
        unitId = unitId,
        kind = MediaKind.MANGA,
        mediaTitle = "Title",
        unitTitle = "Chapter"
    )

    private fun mark(id: String, episodeId: String) = ReadingMarkEntity(
        id = id,
        mediaId = "m1",
        episodeId = episodeId,
        position = 500
    )

    @Test
    fun `a read chapter is carried to the chapter with the same number`() {
        val plan = MigrationPlan.between(
            oldEpisodes = listOf(episode("a1", 1.0, read = true), episode("a2", 2.0)),
            newEpisodes = listOf(episode("b1", 1.0), episode("b2", 2.0)),
            oldProgress = null,
            oldDownloads = emptyList(),
            oldMarks = emptyList()
        )
        assertEquals(listOf("b1"), plan.readEpisodeIds)
    }

    @Test
    fun `an unread chapter does not become read`() {
        val plan = MigrationPlan.between(
            oldEpisodes = listOf(episode("a1", 1.0)),
            newEpisodes = listOf(episode("b1", 1.0)),
            oldProgress = null,
            oldDownloads = emptyList(),
            oldMarks = emptyList()
        )
        assertTrue(plan.readEpisodeIds.isEmpty())
    }

    @Test
    fun `progress keeps its fraction when the page count changes`() {
        // 60% of 20 pages is 60% of 30 pages, not page 12 of 30.
        val plan = MigrationPlan.between(
            oldEpisodes = listOf(episode("a12", 12.0, pageCount = 20)),
            newEpisodes = listOf(episode("b12", 12.0, pageCount = 30)),
            oldProgress = ProgressEntity("m1", "a12", position = 12, total = 20),
            oldDownloads = emptyList(),
            oldMarks = emptyList()
        )
        assertEquals("b12", plan.progress?.episodeId)
        assertEquals(18L, plan.progress?.position)
        assertEquals(30L, plan.progress?.total)
    }

    @Test
    fun `progress on a chapter the new source lacks is not invented`() {
        val plan = MigrationPlan.between(
            oldEpisodes = listOf(episode("a9", 9.0)),
            newEpisodes = listOf(episode("b1", 1.0)),
            oldProgress = ProgressEntity("m1", "a9", position = 5, total = 10),
            oldDownloads = emptyList(),
            oldMarks = emptyList()
        )
        assertNull(plan.progress)
    }

    @Test
    fun `a download follows its chapter to the new id`() {
        val plan = MigrationPlan.between(
            oldEpisodes = listOf(episode("a5", 5.0, title = "Chapter 5")),
            newEpisodes = listOf(episode("b5", 5.0, title = "Chapter 5")),
            oldProgress = null,
            oldDownloads = listOf(download("a5")),
            oldMarks = emptyList()
        )
        assertEquals(1, plan.downloads.size)
        assertEquals("m1|a5", plan.downloads.single().oldKey)
        assertEquals("b5", plan.downloads.single().unitId)
        assertTrue(plan.droppedDownloads.isEmpty())
    }

    @Test
    fun `a download with no matching chapter is reported, not silently re-pointed`() {
        val plan = MigrationPlan.between(
            oldEpisodes = listOf(episode("a5", 5.0), episode("a6", 6.0)),
            newEpisodes = listOf(episode("b5", 5.0)),
            oldProgress = null,
            oldDownloads = listOf(download("a6")),
            oldMarks = emptyList()
        )
        assertTrue(plan.downloads.isEmpty())
        assertEquals(listOf("m1|a6"), plan.droppedDownloads)
    }

    @Test
    fun `a mark on a moved chapter is re-pointed`() {
        val plan = MigrationPlan.between(
            oldEpisodes = listOf(episode("a3", 3.0)),
            newEpisodes = listOf(episode("b3", 3.0)),
            oldProgress = null,
            oldDownloads = emptyList(),
            oldMarks = listOf(mark("k1", "a3"))
        )
        assertEquals(SourceMigrationPlan_markMove("k1", "b3"), plan.marks.single())
    }

    @Test
    fun `a mark on a chapter whose id did not change needs no write`() {
        val plan = MigrationPlan.between(
            oldEpisodes = listOf(episode("same", 3.0)),
            newEpisodes = listOf(episode("same", 3.0)),
            oldProgress = null,
            oldDownloads = emptyList(),
            oldMarks = listOf(mark("k1", "same"))
        )
        assertTrue(plan.marks.isEmpty())
    }

    @Test
    fun `a special is matched by title because its number is zero on both sides`() {
        // Number 0 says nothing, so two different one-shots would otherwise match each other.
        val plan = MigrationPlan.between(
            oldEpisodes = listOf(episode("a0", 0.0, title = "Omake", read = true)),
            newEpisodes = listOf(
                episode("b0", 0.0, title = "Author's note"),
                episode("b1", 0.0, title = "Omake")
            ),
            oldProgress = null,
            oldDownloads = emptyList(),
            oldMarks = emptyList()
        )
        assertEquals(listOf("b1"), plan.readEpisodeIds)
    }

    @Test
    fun `nothing touched is reported as such`() {
        val plan = MigrationPlan.between(
            oldEpisodes = listOf(episode("a1", 1.0)),
            newEpisodes = listOf(episode("b9", 9.0)),
            oldProgress = null,
            oldDownloads = emptyList(),
            oldMarks = emptyList()
        )
        assertTrue(!plan.touchedAnything)
    }

    private fun SourceMigrationPlan_markMove(markId: String, episodeId: String) =
        MigrationPlan.MarkMove(markId, episodeId)
}
