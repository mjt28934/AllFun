package app.allfun.data.backup

import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import app.allfun.data.settings.AccentPalette
import app.allfun.data.settings.AppTextSize
import app.allfun.data.settings.CornerStyle
import app.allfun.data.settings.LibraryGrid
import app.allfun.data.settings.PlaybackSpeed
import app.allfun.data.settings.SeekStep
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

    @Test
    fun appearanceSettingsSurviveJsonRoundTrip() {
        val expected = BackupSettings(
            amoledBlack = true,
            accent = AccentPalette.VIOLET.name,
            cornerStyle = CornerStyle.SHARP.name,
            appTextSize = AppTextSize.LARGE.name,
            libraryGrid = LibraryGrid.LARGE.name,
            readerKeepScreenOn = false,
            autoPlayNext = false,
            seekStep = SeekStep.THIRTY.name
        )

        val actual = json.decodeFromString<BackupSettings>(json.encodeToString(expected))

        assertTrue(actual.amoledBlack)
        assertEquals(AccentPalette.VIOLET.name, actual.accent)
        assertEquals(CornerStyle.SHARP.name, actual.cornerStyle)
        assertEquals(AppTextSize.LARGE.name, actual.appTextSize)
        assertEquals(LibraryGrid.LARGE.name, actual.libraryGrid)
        assertFalse(actual.readerKeepScreenOn)
        assertFalse(actual.autoPlayNext)
        assertEquals(SeekStep.THIRTY.name, actual.seekStep)
    }

    @Test
    fun olderSettingsWithoutAppearanceFieldsKeepDefaults() {
        val actual = json.decodeFromString<BackupSettings>("{}")

        assertFalse(actual.amoledBlack)
        assertEquals(AccentPalette.AMBER.name, actual.accent)
        assertEquals(CornerStyle.ROUNDED.name, actual.cornerStyle)
        assertEquals(AppTextSize.SYSTEM.name, actual.appTextSize)
        assertEquals(LibraryGrid.COMFORTABLE.name, actual.libraryGrid)
        assertTrue(actual.readerKeepScreenOn)
        assertTrue(actual.autoPlayNext)
        assertEquals(SeekStep.TEN.name, actual.seekStep)
        // Settings.dynamicColor is off by default, so a file written before the field
        // existed has to restore as "off" rather than switching the feature on.
        assertFalse(actual.dynamicColor)
    }

    @Test
    fun preferredSourcesSurviveJsonRoundTrip() {
        val expected = BackupSettings(
            preferredSources = mapOf(
                "MOVIES|one piece" to "stremio-a",
                "BOOKS|dune" to "lnreader-b"
            )
        )

        val actual = json.decodeFromString<BackupSettings>(json.encodeToString(expected))

        assertEquals(expected.preferredSources, actual.preferredSources)
    }

    @Test
    fun olderSettingsWithoutPreferredSourcesHaveAnEmptyMap() {
        val actual = json.decodeFromString<BackupSettings>("{}")

        // Empty is the signal the importer uses to keep the device's own choices.
        assertTrue(actual.preferredSources.isEmpty())
    }

    @Test
    fun detailMetadataSurvivesJsonRoundTrip() {
        val expected = BackupFile(
            media = listOf(
                BackupMedia(
                    id = "a",
                    kind = "MOVIE",
                    sourceId = "source",
                    sourceKey = "a",
                    title = "A",
                    artist = "Art by Someone",
                    backdropUrl = "https://cdn.example/backdrop.jpg",
                    cast = "Ada, Grace",
                    newChapterCount = 2,
                    lastCheckedAt = 1_700_000_000_000L
                )
            )
        )

        val actual = json.decodeFromString<BackupFile>(json.encodeToString(expected)).media.single()

        assertEquals("Art by Someone", actual.artist)
        assertEquals("https://cdn.example/backdrop.jpg", actual.backdropUrl)
        assertEquals("Ada, Grace", actual.cast)
        assertEquals(2, actual.newChapterCount)
        assertEquals(1_700_000_000_000L, actual.lastCheckedAt)
    }

    @Test
    fun olderMediaRowsWithoutDetailMetadataStillLoad() {
        val file = json.decodeFromString<BackupFile>(
            """{"format":"allfun-backup","schemaVersion":1,"media":[""" +
                """{"id":"a","kind":"MOVIE","sourceId":"s","sourceKey":"a","title":"A"}]}"""
        )

        val row = file.media.single()
        assertNull(row.artist)
        assertEquals("", row.cast)
        assertEquals(0, row.newChapterCount)
    }
}
