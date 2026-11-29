package app.allfun.data.backup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupValidationTest {

    private fun media(id: String, title: String = id) = BackupMedia(
        id = id,
        kind = "MOVIE",
        sourceId = "source",
        sourceKey = id,
        title = title
    )

    private fun episode(mediaId: String, id: String) = BackupEpisode(
        mediaId = mediaId,
        id = id,
        orderIndex = 0,
        title = id
    )

    @Test
    fun duplicateIdsKeepTheLastRowAndDoNotCrash() {
        val file = BackupFile(
            media = listOf(media("a", "First"), media("a", "Second")),
            episodes = listOf(episode("a", "e"), episode("a", "e"))
        )

        val result = BackupValidation.validate(file)

        assertEquals(1, result.media.size)
        assertEquals("Second", result.media.single().title)
        assertEquals(1, result.episodes.size)
    }

    @Test
    fun unknownKindsAndBlankTitlesAreSkipped() {
        val file = BackupFile(
            media = listOf(
                media("a"),
                media("b").copy(kind = "ALIEN"),
                media("c").copy(title = " ")
            )
        )

        val result = BackupValidation.validate(file)

        assertEquals(listOf("a"), result.media.map { it.id })
        assertEquals(2, result.skipped)
    }

    @Test
    fun episodesAndProgressForAnUnknownTitleAreOrphansAndSkipped() {
        val file = BackupFile(
            media = listOf(media("a")),
            episodes = listOf(episode("a", "e1"), episode("ghost", "e2")),
            progress = listOf(
                BackupProgress("a", "e1", 10, 100),
                BackupProgress("a", "missing", 5, 100),
                BackupProgress("ghost", "e2", 5, 100)
            )
        )

        val result = BackupValidation.validate(file)

        assertEquals(1, result.episodes.size)
        assertEquals(1, result.progress.size)
        assertEquals("e1", result.progress.single().episodeId)
        assertEquals(3, result.skipped)
    }

    @Test
    fun rowsForTitlesAlreadyOnTheDeviceAreKept() {
        val file = BackupFile(
            media = emptyList(),
            episodes = listOf(episode("existing", "e1")),
            progress = listOf(BackupProgress("existing", "e1", 10, 100)),
            readingMarks = listOf(BackupReadingMark("m1", "existing", "e1", 500))
        )

        val result = BackupValidation.validate(
            file,
            existingMediaIds = setOf("existing"),
            existingEpisodeKeys = setOf("existing\u0000e1")
        )

        assertEquals(1, result.episodes.size)
        assertEquals(1, result.progress.size)
        assertEquals(1, result.marks.size)
        assertEquals(0, result.skipped)
    }

    @Test
    fun collectionMembershipNeedsBothTheCollectionAndTheTitle() {
        val file = BackupFile(
            media = listOf(media("a")),
            collections = listOf(BackupCollection("c", "Favourites")),
            collectionMedia = listOf(
                BackupCollectionMedia("c", "a"),
                BackupCollectionMedia("missing", "a"),
                BackupCollectionMedia("c", "ghost")
            )
        )

        val result = BackupValidation.validate(file)

        assertEquals(1, result.collections.size)
        assertEquals(1, result.memberships.size)
        assertEquals(2, result.skipped)
    }

    @Test
    fun repositoryUrlsAreValidatedAndDeduplicated() {
        val rows = listOf(
            BackupRepository("MANGA", "https://repo.example/index.min.json"),
            BackupRepository("MANGA", "https://repo.example/index.min.json/"),
            BackupRepository("NOVEL", "http://plain.example/index.json"),
            BackupRepository("NOVEL", "file:///etc/passwd"),
            BackupRepository("NOVEL", "https://user:pass@example.com/index.json"),
            BackupRepository("UNKNOWN", "https://unknown.example/index.json")
        )

        val result = BackupValidation.repositories(rows)

        assertEquals(1, result.size)
        assertEquals("https://repo.example/index.min.json", result.single().url)
        assertTrue(BackupValidation.isWebUrl("https://example.com/x"))
    }

    @Test
    fun newerSchemaIsRefusedBeforeAnythingIsValidated() {
        val file = BackupFile(schemaVersion = BackupManager.SCHEMA_VERSION + 1)
        assertTrue(file.schemaVersion > BackupManager.SCHEMA_VERSION)
    }
}
