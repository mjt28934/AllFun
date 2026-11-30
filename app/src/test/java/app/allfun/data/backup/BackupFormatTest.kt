package app.allfun.data.backup

import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import app.allfun.data.settings.PlaybackSpeed
import app.allfun.data.settings.VideoFit

class BackupFormatTest {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }

    @Test
    fun previousBackupWithoutNewCollectionsOrMarksStillLoads() {
        val file = json.decodeFromString<BackupFile>(
            """{"format":"allfun-backup","schemaVersion":1,"media":[],"episodes":[],"progress":[]}"""
        )

        assertEquals(emptyList<BackupReadingMark>(), file.readingMarks)
        assertEquals(emptyList<BackupCollection>(), file.collections)
        assertEquals(emptyList<BackupCollectionMedia>(), file.collectionMedia)
    }

    @Test
    fun novelMarksAndCollectionMembershipSurviveJsonRoundTrip() {
        val expected = BackupFile(
            readingMarks = listOf(
                BackupReadingMark(
                    id = "mark-1",
                    mediaId = "book-1",
                    episodeId = "chapter-2",
                    position = 420,
                    quote = "Saved passage",
                    note = "Remember this"
                )
            ),
            collections = listOf(BackupCollection("collection-1", "Read later")),
            collectionMedia = listOf(BackupCollectionMedia("collection-1", "book-1"))
        )

        val actual = json.decodeFromString<BackupFile>(json.encodeToString(expected))

        assertEquals(expected.readingMarks, actual.readingMarks)
        assertEquals(expected.collections, actual.collections)
        assertEquals(expected.collectionMedia, actual.collectionMedia)
        assertNull(actual.settings)
    }

    @Test
    fun playerPreferencesSurviveJsonRoundTrip() {
        val expected = BackupSettings(
            playbackSpeed = PlaybackSpeed.ONE_AND_HALF.name,
            videoFit = VideoFit.ZOOM.name,
            playerKeepScreenOn = false,
            rememberSearchHistory = false
        )

        val actual = json.decodeFromString<BackupSettings>(json.encodeToString(expected))

        assertEquals(PlaybackSpeed.ONE_AND_HALF.name, actual.playbackSpeed)
        assertEquals(VideoFit.ZOOM.name, actual.videoFit)
        assertFalse(actual.playerKeepScreenOn)
        assertFalse(actual.rememberSearchHistory)
    }

    @Test
    fun olderSettingsWithoutPlayerPreferencesUseDefaults() {
        val actual = json.decodeFromString<BackupSettings>("{}")

        assertEquals(PlaybackSpeed.NORMAL.name, actual.playbackSpeed)
        assertEquals(VideoFit.FIT.name, actual.videoFit)
        assertTrue(actual.playerKeepScreenOn)
        assertTrue(actual.rememberSearchHistory)
    }
}
