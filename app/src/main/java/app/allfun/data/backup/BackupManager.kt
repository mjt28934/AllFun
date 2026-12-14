package app.allfun.data.backup

import androidx.room.withTransaction
import app.allfun.data.db.AppDatabase
import app.allfun.data.db.EpisodeDao
import app.allfun.data.db.EpisodeEntity
import app.allfun.data.db.CollectionDao
import app.allfun.data.db.CollectionEntity
import app.allfun.data.db.CollectionMediaEntity
import app.allfun.data.db.MediaDao
import app.allfun.data.db.MediaEntity
import app.allfun.data.db.ProgressDao
import app.allfun.data.db.ProgressEntity
import app.allfun.data.db.ReadingMarkDao
import app.allfun.data.db.ReadingMarkEntity
import app.allfun.data.repo.ChapterSkipRules
import app.allfun.data.settings.AccentPalette
import app.allfun.data.settings.AppTextSize
import app.allfun.data.settings.CornerStyle
import app.allfun.data.settings.LibraryGrid
import app.allfun.data.settings.LibrarySort
import app.allfun.data.settings.LibraryView
import app.allfun.data.settings.MangaFit
import app.allfun.data.settings.NovelFont
import app.allfun.data.settings.NovelTheme
import app.allfun.data.settings.PlaybackSpeed
import app.allfun.data.settings.PreferredSources
import app.allfun.data.settings.ReaderMode
import app.allfun.data.settings.ReaderPreferences
import app.allfun.data.settings.ReadingDirection
import app.allfun.data.settings.RepositoryConfig
import app.allfun.data.settings.SeekStep
import app.allfun.data.settings.Settings
import app.allfun.data.settings.SettingsStore
import app.allfun.data.settings.ThemeMode
import app.allfun.data.settings.ThemeTone
import app.allfun.data.settings.VideoFit
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.IOException

/** A backup the current build cannot understand, with a message safe to show the user. */
class BackupFormatException(message: String) : IOException(message)

@Serializable
data class BackupFile(
    val format: String = BackupManager.FORMAT,
    val schemaVersion: Int = BackupManager.SCHEMA_VERSION,
    val appVersion: String = "",
    val createdAt: Long = 0L,
    val settings: BackupSettings? = null,
    val media: List<BackupMedia> = emptyList(),
    val episodes: List<BackupEpisode> = emptyList(),
    val progress: List<BackupProgress> = emptyList(),
    val readingMarks: List<BackupReadingMark> = emptyList(),
    val collections: List<BackupCollection> = emptyList(),
    val collectionMedia: List<BackupCollectionMedia> = emptyList()
)

@Serializable
data class BackupSettings(
    val readerMode: String = ReaderMode.VERTICAL.name,
    val novelFontSize: Int = 100,
    val novelLineSpacing: Float = 1.72f,
    val novelTheme: String = NovelTheme.DARK.name,
    // Absent from backups written before the reader offered a typeface, so restoring one
    // keeps the reader's current choice instead of forcing serif.
    val novelFont: String? = null,
    val novelPaged: Boolean = false,
    // Matches Settings.dynamicColor, which is off by default. A backup written before this
    // field existed must not silently switch dynamic colour on when it is restored.
    val dynamicColor: Boolean = false,
    val themeMode: String = ThemeMode.DARK.name,
    val amoledBlack: Boolean = false,
    val accent: String = AccentPalette.AMBER.name,
    val tone: String = ThemeTone.WARM.name,
    val cornerStyle: String = CornerStyle.ROUNDED.name,
    val appTextSize: String = AppTextSize.SYSTEM.name,
    val libraryView: String = LibraryView.GRID.name,
    val libraryGrid: String = LibraryGrid.COMFORTABLE.name,
    val librarySort: String = LibrarySort.RECENTLY_UPDATED.name,
    val mangaFit: String = MangaFit.WIDTH.name,
    val readingDirection: String = ReadingDirection.LTR.name,
    val readerKeepScreenOn: Boolean = true,
    val readerPreloadNextChapter: Boolean = true,
    val readerAutoLongStrip: Boolean = true,
    val sliceTallPages: Boolean = true,
    val webtoonSidePadding: Int = 0,
    val webtoonMaxWidthDp: Int = 0,
    val reduceMotion: Boolean = false,
    val resumePlayback: Boolean = true,
    val subtitlesEnabled: Boolean = true,
    /** Empty means no preference, which is also how a pre-field backup restores. */
    val subtitleLanguage: String = "",
    val autoPlayNext: Boolean = true,
    val seekStep: String = SeekStep.TEN.name,
    val playbackSpeed: String = PlaybackSpeed.NORMAL.name,
    val videoFit: String = VideoFit.FIT.name,
    val playerKeepScreenOn: Boolean = true,
    val rememberSearchHistory: Boolean = true,
    val autoCheckUpdates: Boolean = true,
    val notifyUpdates: Boolean = true,
    /** Same defaults as Settings: an older backup restores to the checking behaviour. */
    val autoCheckLibrary: Boolean = true,
    val notifyLibraryUpdates: Boolean = true,
    val launchAnimation: Boolean = true,
    val wifiOnlyDownloads: Boolean = false,
    val notifyDownloads: Boolean = true,
    /**
     * `category|titleKey` to source id, the same map the settings store keeps. Carried so
     * a restore does not throw away the provider chosen for each title. Optional so a
     * backup from before this field restores as "no explicit choices", not as an error.
     */
    val preferredSources: Map<String, String> = emptyMap(),
    /**
     * Media id to a compact `mode|fit|direction` override, the same entries the settings
     * store keeps. Optional so an older backup restores as "every title follows the app".
     */
    val readerPreferences: Map<String, String> = emptyMap(),
    /**
     * Chapters hidden from every list, in the same two-field form the settings store keeps.
     * Blank means "this file has no rules"; a restore then leaves the device's own rules
     * alone instead of un-hiding chapters the user excluded.
     */
    val chapterSkipNumbers: String = "",
    val chapterSkipPatterns: String = "",
    val repositories: List<BackupRepository> = emptyList()
)

@Serializable
data class BackupRepository(val kind: String, val url: String)

@Serializable
data class BackupMedia(
    val id: String,
    val kind: String,
    val sourceId: String,
    val sourceKey: String,
    val title: String,
    val author: String? = null,
    val description: String? = null,
    val coverUrl: String? = null,
    val status: String? = null,
    val year: Int? = null,
    val genres: String = "",
    val totalUnits: Int = 0,
    val unitLabel: String = "Chapter",
    val inLibrary: Boolean = false,
    val favorite: Boolean = false,
    val addedAt: Long = 0L,
    val updatedAt: Long = 0L,
    val lastOpenedAt: Long? = null,
    val memo: String? = null,
    /**
     * Detail-page metadata the extension supplied. Missing from backups written before
     * these fields existed, so those restore with the same "unknown" defaults as a fresh
     * row; a backup made from now on carries them.
     */
    val artist: String? = null,
    val backdropUrl: String? = null,
    val cast: String = "",
    /** Library-check state; absent in older backups and then simply re-checked. */
    val newChapterCount: Int = 0,
    val lastCheckedAt: Long = 0L
)

@Serializable
data class BackupEpisode(
    val mediaId: String,
    val id: String,
    val orderIndex: Int,
    val title: String,
    val season: Int = 0,
    val number: Double = 0.0,
    val url: String? = null,
    val payload: String? = null,
    val durationMs: Long? = null,
    val pageCount: Int? = null,
    val sourceUnitId: String? = null,
    val memo: String? = null,
    /** Absent in older backups; treated as unread. */
    val read: Boolean = false
)

@Serializable
data class BackupProgress(
    val mediaId: String,
    val episodeId: String,
    val position: Long,
    val total: Long,
    val updatedAt: Long = 0L
)

@Serializable
data class BackupReadingMark(
    val id: String,
    val mediaId: String,
    val episodeId: String,
    val position: Int,
    val quote: String? = null,
    val note: String? = null,
    val createdAt: Long = 0L
)

@Serializable
data class BackupCollection(val id: String, val name: String, val createdAt: Long = 0L, val updatedAt: Long = 0L)

@Serializable
data class BackupCollectionMedia(val collectionId: String, val mediaId: String, val addedAt: Long = 0L)

data class ImportSummary(
    val media: Int,
    val episodes: Int,
    val progress: Int,
    val readingMarks: Int,
    val collections: Int,
    val repositories: Int,
    val settingsRestored: Boolean,
    /** Entries skipped because this version cannot read them (unknown kind, orphaned rows). */
    val skipped: Int
) {
    fun describe(): String {
        val parts = buildList {
            add("$media ${if (media == 1) "title" else "titles"}")
            if (episodes > 0) add("$episodes chapters/episodes")
            if (progress > 0) add("$progress progress entries")
            if (readingMarks > 0) add("$readingMarks bookmarks or notes")
            if (collections > 0) add("$collections collections")
            if (repositories > 0) add("$repositories repositories")
            if (settingsRestored) add("your settings")
        }
        val restored = if (parts.isEmpty()) "Nothing new" else "Restored ${parts.joinToString(", ")}"
        return if (skipped > 0) {
            "$restored. Skipped $skipped ${if (skipped == 1) "entry" else "entries"} this " +
                "version cannot read."
        } else {
            "$restored."
        }
    }
}

/**
 * Exports and restores the data that is AllFun's own: preferences, repository URLs, the
 * library, its chapters/episodes, reading/watching progress, novel marks and collections.
 *
 * Deliberately excluded: extension code and Jellyfin/Stremio credentials. Those belong to
 * the user's accounts or to signed packages, so a backup cannot smuggle credentials into a
 * new device (or restore code that no longer matches the installed app).
 *
 * Import is additive: existing rows are replaced by id, nothing is deleted. A backup from a
 * newer schema is refused rather than partially applied.
 */
class BackupManager(
    private val database: AppDatabase,
    private val mediaDao: MediaDao = database.mediaDao(),
    private val episodeDao: EpisodeDao = database.episodeDao(),
    private val progressDao: ProgressDao = database.progressDao(),
    private val readingMarkDao: ReadingMarkDao = database.readingMarkDao(),
    private val collectionDao: CollectionDao = database.collectionDao(),
    private val settingsStore: SettingsStore
) {

    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }

    suspend fun export(appVersion: String): String {
        val settings = settingsStore.current()
        val media = mediaDao.all()
        val ids = media.mapTo(HashSet()) { it.id }
        val episodes = episodeDao.all().filter { it.mediaId in ids }
        val progress = progressDao.all().filter { it.mediaId in ids }
        val marks = readingMarkDao.all().filter { it.mediaId in ids }
        val collections = collectionDao.all()
        val memberships = collectionDao.allMembers().filter { it.mediaId in ids }

        val file = BackupFile(
            appVersion = appVersion,
            createdAt = System.currentTimeMillis(),
            settings = settings.toBackup(),
            media = media.map { it.toBackup() },
            episodes = episodes.map { it.toBackup() },
            progress = progress.map { it.toBackup() },
            readingMarks = marks.map { it.toBackup() },
            collections = collections.map { it.toBackup() },
            collectionMedia = memberships.map { it.toBackup() }
        )
        return json.encodeToString(file)
    }

    /**
     * Parses [text] completely before writing anything, so a truncated file leaves the
     * current library untouched.
     */
    suspend fun import(text: String): ImportSummary {
        if (text.isBlank()) {
            throw BackupFormatException("That file is empty. Choose the JSON file AllFun exported.")
        }
        val file = try {
            json.decodeFromString<BackupFile>(text)
        } catch (e: Exception) {
            throw BackupFormatException(
                "That file is not an AllFun backup. Choose the .json file exported from " +
                    "Settings › Backup and restore."
            )
        }
        if (file.format != FORMAT) {
            throw BackupFormatException(
                "That JSON is not an AllFun backup. Its format marker is missing or different."
            )
        }
        if (file.schemaVersion > SCHEMA_VERSION) {
            throw BackupFormatException(
                "This backup was made by a newer version of AllFun (backup format " +
                    "${file.schemaVersion}). Update AllFun, then restore it."
            )
        }

        // Validate against the ids already on the device as well as the file's own rows,
        // so a partial backup can still add progress/marks to titles already installed.
        val existingMediaIds = mediaDao.all().mapTo(HashSet()) { it.id }
        val existingEpisodeKeys = episodeDao.all()
            .mapTo(HashSet()) { it.mediaId + "\u0000" + it.id }
        val validated = BackupValidation.validate(file, existingMediaIds, existingEpisodeKeys)
        val restoredSettings = file.settings?.toSettings(settingsStore.current(), validated.repositories)

        // One Room transaction: a constraint failure rolls the whole restore back
        // instead of leaving half a library behind.
        database.withTransaction {
            if (validated.media.isNotEmpty()) mediaDao.upsertAll(validated.media)
            if (validated.episodes.isNotEmpty()) episodeDao.upsertAll(validated.episodes)
            validated.progress.forEach { progressDao.upsert(it) }
            if (validated.marks.isNotEmpty()) readingMarkDao.upsertAll(validated.marks)
            if (validated.collections.isNotEmpty()) collectionDao.upsertAll(validated.collections)
            if (validated.memberships.isNotEmpty()) {
                collectionDao.upsertMembers(validated.memberships)
            }
        }

        // Preferences are written only after the database committed, so a failed restore
        // cannot leave the user with new settings and an old library.
        restoredSettings?.let { settingsStore.apply(it) }

        return ImportSummary(
            media = validated.media.size,
            episodes = validated.episodes.size,
            progress = validated.progress.size,
            readingMarks = validated.marks.size,
            collections = validated.collections.size,
            repositories = validated.repositories.size,
            settingsRestored = restoredSettings != null,
            skipped = validated.skipped
        )
    }

    private fun Settings.toBackup() = BackupSettings(
        readerMode = readerMode.name,
        novelFontSize = novelFontSize,
        novelLineSpacing = novelLineSpacing,
        novelTheme = novelTheme.name,
        novelFont = novelFont.name,
        novelPaged = novelPaged,
        dynamicColor = dynamicColor,
        themeMode = themeMode.name,
        amoledBlack = amoledBlack,
        accent = accent.name,
        tone = tone.name,
        cornerStyle = cornerStyle.name,
        appTextSize = appTextSize.name,
        libraryView = libraryView.name,
        libraryGrid = libraryGrid.name,
        librarySort = librarySort.name,
        mangaFit = mangaFit.name,
        readingDirection = readingDirection.name,
        readerKeepScreenOn = readerKeepScreenOn,
        readerPreloadNextChapter = readerPreloadNextChapter,
        readerAutoLongStrip = readerAutoLongStrip,
        sliceTallPages = sliceTallPages,
        webtoonSidePadding = webtoonSidePadding,
        webtoonMaxWidthDp = webtoonMaxWidthDp,
        reduceMotion = reduceMotion,
        resumePlayback = resumePlayback,
        subtitlesEnabled = subtitlesEnabled,
        subtitleLanguage = subtitleLanguage,
        autoPlayNext = autoPlayNext,
        seekStep = seekStep.name,
        playbackSpeed = playbackSpeed.name,
        videoFit = videoFit.name,
        playerKeepScreenOn = playerKeepScreenOn,
        rememberSearchHistory = rememberSearchHistory,
        autoCheckUpdates = autoCheckUpdates,
        notifyUpdates = notifyUpdates,
        // A restore must not leave a check running that the file says is off, so the job is
        // reconciled after the settings are written (see BackupManager.restore).
        autoCheckLibrary = autoCheckLibrary,
        notifyLibraryUpdates = notifyLibraryUpdates,
        launchAnimation = launchAnimation,
        wifiOnlyDownloads = wifiOnlyDownloads,
        notifyDownloads = notifyDownloads,
        preferredSources = preferredSources,
        readerPreferences = ReaderPreferences.toBackup(readerPreferences),
        chapterSkipNumbers = ChapterSkipRules.encodeNumbers(chapterSkipRules.numbers),
        chapterSkipPatterns = ChapterSkipRules.encodePatterns(chapterSkipRules.titlePatterns),
        repositories = repositories.map { BackupRepository(it.kind.name, it.url) }
    )

    /**
     * Fields a backup does not carry keep their current value. The chosen downloads folder
     * is a device-specific grant, and the welcome tour must not run again after a restore,
     * so [current] is the starting point instead of a fresh [Settings].
     */
    private fun BackupSettings.toSettings(
        current: Settings,
        repositories: List<RepositoryConfig>
    ): Settings {
        return current.copy(
            readerMode = readerMode.enumOr(ReaderMode.entries, current.readerMode),
            novelFontSize = novelFontSize.coerceIn(70, 180),
            novelLineSpacing = novelLineSpacing.coerceIn(1.2f, 2.4f),
            novelTheme = novelTheme.enumOr(NovelTheme.entries, current.novelTheme),
            novelFont = novelFont?.enumOr(NovelFont.entries, current.novelFont) ?: current.novelFont,
            novelPaged = novelPaged,
            dynamicColor = dynamicColor,
            themeMode = themeMode.enumOr(ThemeMode.entries, current.themeMode),
            amoledBlack = amoledBlack,
            accent = accent.enumOr(AccentPalette.entries, current.accent),
            tone = tone.enumOr(ThemeTone.entries, current.tone),
            cornerStyle = cornerStyle.enumOr(CornerStyle.entries, current.cornerStyle),
            appTextSize = appTextSize.enumOr(AppTextSize.entries, current.appTextSize),
            libraryView = libraryView.enumOr(LibraryView.entries, current.libraryView),
            libraryGrid = libraryGrid.enumOr(LibraryGrid.entries, current.libraryGrid),
            librarySort = librarySort.enumOr(LibrarySort.entries, current.librarySort),
            mangaFit = mangaFit.enumOr(MangaFit.entries, current.mangaFit),
            readingDirection = readingDirection.enumOr(ReadingDirection.entries, current.readingDirection),
            readerKeepScreenOn = readerKeepScreenOn,
            readerPreloadNextChapter = readerPreloadNextChapter,
            readerAutoLongStrip = readerAutoLongStrip,
            sliceTallPages = sliceTallPages,
            webtoonSidePadding = webtoonSidePadding.coerceIn(0, 30),
            webtoonMaxWidthDp = webtoonMaxWidthDp.coerceIn(0, 1600),
            reduceMotion = reduceMotion,
            resumePlayback = resumePlayback,
            subtitlesEnabled = subtitlesEnabled,
            subtitleLanguage = subtitleLanguage,
            autoPlayNext = autoPlayNext,
            seekStep = seekStep.enumOr(SeekStep.entries, current.seekStep),
            playbackSpeed = playbackSpeed.enumOr(PlaybackSpeed.entries, current.playbackSpeed),
            videoFit = videoFit.enumOr(VideoFit.entries, current.videoFit),
            playerKeepScreenOn = playerKeepScreenOn,
            rememberSearchHistory = rememberSearchHistory,
            autoCheckUpdates = autoCheckUpdates,
            notifyUpdates = notifyUpdates,
            autoCheckLibrary = autoCheckLibrary,
            notifyLibraryUpdates = notifyLibraryUpdates,
            launchAnimation = launchAnimation,
            wifiOnlyDownloads = wifiOnlyDownloads,
            notifyDownloads = notifyDownloads,
            // An older backup has no map at all, so an empty one means "this file made no
            // choices" and must not clear the ones already on the device.
            preferredSources = PreferredSources.restored(
                current.preferredSources,
                preferredSources
            ),
            readerPreferences = ReaderPreferences.restored(
                current.readerPreferences,
                ReaderPreferences.fromBackup(readerPreferences)
            ),
            // A pre-field backup has no skip rules, so an empty pair keeps the device's own;
            // otherwise a restore would silently un-hide chapters the user excluded.
            chapterSkipRules = if (chapterSkipNumbers.isBlank() && chapterSkipPatterns.isBlank()) {
                current.chapterSkipRules
            } else {
                ChapterSkipRules.decode(chapterSkipNumbers, chapterSkipPatterns)
            },
            repositories = repositories
        )
    }

    private fun MediaEntity.toBackup() = BackupMedia(
        id = id,
        kind = kind.name,
        sourceId = sourceId,
        sourceKey = sourceKey,
        title = title,
        author = author,
        description = description,
        coverUrl = coverUrl,
        status = status,
        year = year,
        genres = genres,
        totalUnits = totalUnits,
        unitLabel = unitLabel,
        inLibrary = inLibrary,
        favorite = favorite,
        addedAt = addedAt,
        updatedAt = updatedAt,
        lastOpenedAt = lastOpenedAt,
        memo = memo,
        artist = artist,
        backdropUrl = backdropUrl,
        cast = cast,
        newChapterCount = newChapterCount,
        lastCheckedAt = lastCheckedAt
    )

    private fun EpisodeEntity.toBackup() = BackupEpisode(
        mediaId = mediaId,
        id = id,
        orderIndex = orderIndex,
        title = title,
        season = season,
        number = number,
        url = url,
        payload = payload,
        durationMs = durationMs,
        pageCount = pageCount,
        sourceUnitId = sourceUnitId,
        memo = memo,
        read = read
    )

    private fun ProgressEntity.toBackup() = BackupProgress(
        mediaId = mediaId,
        episodeId = episodeId,
        position = position,
        total = total,
        updatedAt = updatedAt
    )

    private fun ReadingMarkEntity.toBackup() = BackupReadingMark(
        id, mediaId, episodeId, position, quote, note, createdAt
    )

    private fun CollectionEntity.toBackup() = BackupCollection(id, name, createdAt, updatedAt)

    private fun CollectionMediaEntity.toBackup() = BackupCollectionMedia(collectionId, mediaId, addedAt)

    private inline fun <reified T : Enum<T>> String.enumOr(values: List<T>, fallback: T): T =
        values.firstOrNull { it.name == this } ?: fallback

    companion object {
        const val FORMAT = "allfun-backup"
        const val SCHEMA_VERSION = 1
    }
}
