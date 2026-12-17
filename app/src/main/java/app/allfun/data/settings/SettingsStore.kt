package app.allfun.data.settings

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import app.allfun.data.repo.ChapterSkipRules
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore("settings")

/** Enough to be useful without turning the empty search screen into a list. */
private const val MAX_SEARCH_HISTORY = 8

enum class ReaderMode { VERTICAL, PAGED }
enum class ThemeMode { SYSTEM, DARK, LIGHT }
enum class LibraryView { GRID, LIST }

/** Accent used when Material You colour extraction is off. */
enum class AccentPalette(val label: String) {
    AMBER("Amber"),
    OCEAN("Ocean"),
    TEAL("Teal"),
    EMERALD("Emerald"),
    LIME("Lime"),
    CYAN("Cyan"),
    INDIGO("Indigo"),
    VIOLET("Violet"),
    ROSE("Rose"),
    CORAL("Coral"),
    STONE("Stone")
}

/**
 * The neutral colour family behind the accent. It changes the page and card tones, not the
 * accent, so a warm paper look and a cool slate look share the same layout and type.
 */
enum class ThemeTone(val label: String) {
    WARM("Warm"),
    SLATE("Slate"),
    MIDNIGHT("Midnight"),
    FOREST("Forest")
}

/** Corner radius scale shared by cards, sheets, buttons and dialogs. */
enum class CornerStyle(val label: String) {
    ROUNDED("Rounded"),
    SOFT("Soft"),
    SHARP("Sharp")
}

/** App text scale applied on top of the system font size. */
enum class AppTextSize(val label: String, val scale: Float) {
    SYSTEM("System", 1f),
    COMPACT("Compact", 0.92f),
    LARGE("Large", 1.12f),
    EXTRA_LARGE("Extra large", 1.25f)
}

/** How wide each library poster is; the grid keeps its adaptive column count. */
enum class LibraryGrid(val label: String, val minWidth: Int) {
    COMPACT("Compact", 96),
    COMFORTABLE("Comfortable", 132),
    LARGE("Large", 168)
}

enum class LibrarySort(val label: String) {
    RECENTLY_UPDATED("Recently updated"),
    RECENTLY_ADDED("Recently added"),
    RECENTLY_OPENED("Recently opened"),
    TITLE("Title A-Z"),
    AUTHOR("Author A-Z")
}
enum class MangaFit(val label: String) {
    WIDTH("Fit width"),
    HEIGHT("Fit height"),
    WHOLE_PAGE("Whole page")
}
enum class ReadingDirection(val label: String) {
    LTR("Left to right"),
    RTL("Right to left (manga)")
}
enum class NovelTheme(val label: String) {
    DARK("Dark"),
    SEPIA("Sepia"),
    LIGHT("Light")
}

/**
 * The page's typeface, named after the four stacks the WebView can reach.
 *
 * AllFun bundles no reader font, so these are the system stacks a phone reliably has: a
 * book serif, a humanist sans, and a slab/high-legibility pair. [PUBLISHER] leaves the
 * chapter's own choice alone, which is what an EPUB that ships its typography expects.
 */
enum class NovelFont(val label: String) {
    SERIF("Serif"),
    SANS("Sans"),
    HUMANIST("Humanist"),
    PUBLISHER("Publisher")
}

/** Seconds skipped by the player's rewind and forward buttons. */
enum class SeekStep(val label: String, val seconds: Int) {
    FIVE("5 s", 5),
    TEN("10 s", 10),
    THIRTY("30 s", 30)
}

/** Default playback rate for a new video; the player can change it for the current film. */
enum class PlaybackSpeed(val label: String, val value: Float) {
    HALF("0.5×", 0.5f),
    THREE_QUARTERS("0.75×", 0.75f),
    NORMAL("1×", 1f),
    ONE_AND_QUARTER("1.25×", 1.25f),
    ONE_AND_HALF("1.5×", 1.5f),
    DOUBLE("2×", 2f)
}

/** How a video fills the player when its aspect ratio differs from the screen. */
enum class VideoFit(val label: String, val summary: String) {
    FIT("Fit", "Fit to screen"),
    FILL("Fill", "Fill the screen"),
    ZOOM("Zoom", "Zoom to fill")
}

enum class RepositoryKind { MANGA, NOVEL }

/** A user-added repository URL. Built-in repositories are not stored here. */
data class RepositoryConfig(val kind: RepositoryKind, val url: String)

data class Settings(
    val readerMode: ReaderMode = ReaderMode.VERTICAL,
    val novelFontSize: Int = 100,
    val novelLineSpacing: Float = 1.72f,
    val novelTheme: NovelTheme = NovelTheme.DARK,
    val novelFont: NovelFont = NovelFont.SERIF,
    val novelPaged: Boolean = false,
    val dynamicColor: Boolean = false,
    val themeMode: ThemeMode = ThemeMode.DARK,
    /** True-black backgrounds and cards for OLED displays. */
    val amoledBlack: Boolean = false,
    val accent: AccentPalette = AccentPalette.AMBER,
    val tone: ThemeTone = ThemeTone.WARM,
    val cornerStyle: CornerStyle = CornerStyle.ROUNDED,
    val appTextSize: AppTextSize = AppTextSize.SYSTEM,
    val libraryView: LibraryView = LibraryView.GRID,
    val libraryGrid: LibraryGrid = LibraryGrid.COMFORTABLE,
    val librarySort: LibrarySort = LibrarySort.RECENTLY_UPDATED,
    val mangaFit: MangaFit = MangaFit.WIDTH,
    val readingDirection: ReadingDirection = ReadingDirection.LTR,
    val reduceMotion: Boolean = false,
    /** Keep the screen awake while a chapter or novel is open. */
    val readerKeepScreenOn: Boolean = true,
    /** Warm the next chapter's page list while reading, so it opens without a wait. */
    val readerPreloadNextChapter: Boolean = true,
    /**
     * Open a manhwa/manhua/webtoon in the vertical reader without being asked. A title
     * that carries its own reading mode still wins; see [app.allfun.ui.reader.LongStrip].
     */
    val readerAutoLongStrip: Boolean = true,
    /**
     * Decode a page taller than three times its width in bands instead of whole.
     *
     * On by default: a manhwa strip is routinely taller than the GPU's maximum texture,
     * and a single bitmap of that size fails to draw. Off is for a device where the extra
     * decode pass is worse than the failure, which should be none.
     */
    val sliceTallPages: Boolean = true,
    /** Screen percentage kept clear on each side of a page in the vertical reader. */
    val webtoonSidePadding: Int = 0,
    /** Cap on page width in the vertical reader, so a wide screen does not stretch a strip. */
    val webtoonMaxWidthDp: Int = 0,
    val resumePlayback: Boolean = true,
    val subtitlesEnabled: Boolean = true,
    /**
     * Language last chosen in the player. Applied to the next episode and to any title
     * that offers it. Empty means "no preference yet", which also keeps a backup written
     * before this field restoring exactly as it used to.
     */
    val subtitleLanguage: String = "",
    /** Move to the next episode when one finishes. */
    val autoPlayNext: Boolean = true,
    val seekStep: SeekStep = SeekStep.TEN,
    val playbackSpeed: PlaybackSpeed = PlaybackSpeed.NORMAL,
    val videoFit: VideoFit = VideoFit.FIT,
    /** Keep the display awake while the player is on screen. */
    val playerKeepScreenOn: Boolean = true,
    /** Add committed searches to the recent-search list. */
    val rememberSearchHistory: Boolean = true,
    val autoCheckUpdates: Boolean = true,
    val notifyUpdates: Boolean = true,
    /**
     * Check the shelf for new chapters in the background. On by default: a library that
     * never tells you about new chapters is a list, not a library. Turning it off cancels
     * the periodic job instead of leaving it to run and discard its result.
     */
    val autoCheckLibrary: Boolean = true,
    val notifyLibraryUpdates: Boolean = true,
    /** Most recent global-search terms, newest first. */
    val searchHistory: List<String> = emptyList(),
    val repositories: List<RepositoryConfig> = emptyList(),
    /** Preferred provider per title: "CATEGORY|normalised title" -> source id. */
    val preferredSources: Map<String, String> = emptyMap(),
    /**
     * Reader overrides chosen inside one manga, keyed by media id. A title with no entry
     * follows [readerMode], [mangaFit] and [readingDirection].
     */
    val readerPreferences: Map<String, ReaderPreferences.Entry> = emptyMap(),
    /** True while the user has paused the whole queue, like Komikku's pause action. */
    val downloadQueuePaused: Boolean = false,
    /** Set once the welcome tour has been completed or skipped. */
    val onboardingDone: Boolean = false,
    /** The colophon curtain that plays while the first frame is prepared. */
    val launchAnimation: Boolean = true,
    /** Hold downloads while the current connection is metered. */
    val wifiOnlyDownloads: Boolean = false,
    /** Tell the user when a chapter, episode or film has finished saving. */
    val notifyDownloads: Boolean = true,
    /** Persisted tree URI for downloads, or null to use app storage. */
    val downloadTreeUri: String? = null,
    /** Readable name of the picked folder, so Settings need not query the provider. */
    val downloadTreeLabel: String? = null,
    /**
     * Chapters the user never wants to see, by number and title pattern. Empty means no
     * filtering, which is also what a backup written before this setting existed restores to.
     */
    val chapterSkipRules: ChapterSkipRules = ChapterSkipRules()
)

class SettingsStore(private val context: Context) {

    private object Keys {
        val readerMode = stringPreferencesKey("reader_mode")
        val novelFontSize = intPreferencesKey("novel_font_size")
        val novelLineSpacing = floatPreferencesKey("novel_line_spacing")
        val novelTheme = stringPreferencesKey("novel_theme")
        val novelFont = stringPreferencesKey("novel_font")
        val novelPaged = booleanPreferencesKey("novel_paged")
        val dynamicColor = booleanPreferencesKey("dynamic_color")
        val themeMode = stringPreferencesKey("theme_mode")
        val amoledBlack = booleanPreferencesKey("amoled_black")
        val accent = stringPreferencesKey("accent_palette")
        val tone = stringPreferencesKey("theme_tone")
        val cornerStyle = stringPreferencesKey("corner_style")
        val appTextSize = stringPreferencesKey("app_text_size")
        val libraryView = stringPreferencesKey("library_view")
        val libraryGrid = stringPreferencesKey("library_grid")
        val librarySort = stringPreferencesKey("library_sort")
        val mangaFit = stringPreferencesKey("manga_fit")
        val readingDirection = stringPreferencesKey("reading_direction")
        val reduceMotion = booleanPreferencesKey("reduce_motion")
        val readerKeepScreenOn = booleanPreferencesKey("reader_keep_screen_on")
        val readerPreloadNextChapter = booleanPreferencesKey("reader_preload_next_chapter")
        val readerAutoLongStrip = booleanPreferencesKey("reader_auto_long_strip")
        val sliceTallPages = booleanPreferencesKey("slice_tall_pages")
        val webtoonSidePadding = intPreferencesKey("webtoon_side_padding")
        val webtoonMaxWidthDp = intPreferencesKey("webtoon_max_width_dp")
        val resumePlayback = booleanPreferencesKey("resume_playback")
        val subtitlesEnabled = booleanPreferencesKey("subtitles_enabled")
        val subtitleLanguage = stringPreferencesKey("subtitle_language")
        val autoPlayNext = booleanPreferencesKey("auto_play_next")
        val seekStep = stringPreferencesKey("seek_step")
        val playbackSpeed = stringPreferencesKey("playback_speed")
        val videoFit = stringPreferencesKey("video_fit")
        val playerKeepScreenOn = booleanPreferencesKey("player_keep_screen_on")
        val rememberSearchHistory = booleanPreferencesKey("remember_search_history")
        val autoCheckUpdates = booleanPreferencesKey("auto_check_updates")
        val notifyUpdates = booleanPreferencesKey("notify_updates")
        val autoCheckLibrary = booleanPreferencesKey("auto_check_library")
        val notifyLibraryUpdates = booleanPreferencesKey("notify_library_updates")
        val searchHistory = stringPreferencesKey("search_history")
        val repositories = stringPreferencesKey("repositories")
        val preferredSources = stringPreferencesKey("preferred_sources")
        val readerPreferences = stringPreferencesKey("reader_preferences")
        val downloadQueuePaused = booleanPreferencesKey("download_queue_paused")
        val onboardingDone = booleanPreferencesKey("onboarding_done")
        val launchAnimation = booleanPreferencesKey("launch_animation")
        val wifiOnlyDownloads = booleanPreferencesKey("wifi_only_downloads")
        val notifyDownloads = booleanPreferencesKey("notify_downloads")
        val downloadTreeUri = stringPreferencesKey("download_tree_uri")
        val downloadTreeLabel = stringPreferencesKey("download_tree_label")
        val chapterSkipNumbers = stringPreferencesKey("chapter_skip_numbers")
        val chapterSkipPatterns = stringPreferencesKey("chapter_skip_patterns")
    }

    val settings: Flow<Settings> = context.dataStore.data
        .catch { emit(androidx.datastore.preferences.core.emptyPreferences()) }
        .map { prefs ->
            Settings(
                readerMode = prefs[Keys.readerMode].toEnum(ReaderMode.VERTICAL),
                novelFontSize = prefs[Keys.novelFontSize] ?: 100,
                novelLineSpacing = (prefs[Keys.novelLineSpacing] ?: 1.72f).coerceIn(1.2f, 2.4f),
                novelTheme = prefs[Keys.novelTheme].toEnum(NovelTheme.DARK),
                novelFont = prefs[Keys.novelFont].toEnum(NovelFont.SERIF),
                novelPaged = prefs[Keys.novelPaged] ?: false,
                dynamicColor = prefs[Keys.dynamicColor] ?: false,
                themeMode = prefs[Keys.themeMode].toEnum(ThemeMode.DARK),
                amoledBlack = prefs[Keys.amoledBlack] ?: false,
                accent = prefs[Keys.accent].toEnum(AccentPalette.AMBER),
                tone = prefs[Keys.tone].toEnum(ThemeTone.WARM),
                cornerStyle = prefs[Keys.cornerStyle].toEnum(CornerStyle.ROUNDED),
                appTextSize = prefs[Keys.appTextSize].toEnum(AppTextSize.SYSTEM),
                libraryView = prefs[Keys.libraryView].toEnum(LibraryView.GRID),
                libraryGrid = prefs[Keys.libraryGrid].toEnum(LibraryGrid.COMFORTABLE),
                librarySort = prefs[Keys.librarySort].toEnum(LibrarySort.RECENTLY_UPDATED),
                mangaFit = prefs[Keys.mangaFit].toEnum(MangaFit.WIDTH),
                readingDirection = prefs[Keys.readingDirection].toEnum(ReadingDirection.LTR),
                reduceMotion = prefs[Keys.reduceMotion] ?: false,
                readerKeepScreenOn = prefs[Keys.readerKeepScreenOn] ?: true,
                readerPreloadNextChapter = prefs[Keys.readerPreloadNextChapter] ?: true,
                readerAutoLongStrip = prefs[Keys.readerAutoLongStrip] ?: true,
                sliceTallPages = prefs[Keys.sliceTallPages] ?: true,
                webtoonSidePadding = (prefs[Keys.webtoonSidePadding] ?: 0).coerceIn(0, 30),
                webtoonMaxWidthDp = (prefs[Keys.webtoonMaxWidthDp] ?: 0).coerceIn(0, 1600),
                resumePlayback = prefs[Keys.resumePlayback] ?: true,
                subtitlesEnabled = prefs[Keys.subtitlesEnabled] ?: true,
                subtitleLanguage = prefs[Keys.subtitleLanguage].orEmpty(),
                autoPlayNext = prefs[Keys.autoPlayNext] ?: true,
                seekStep = prefs[Keys.seekStep].toEnum(SeekStep.TEN),
                playbackSpeed = prefs[Keys.playbackSpeed].toEnum(PlaybackSpeed.NORMAL),
                videoFit = prefs[Keys.videoFit].toEnum(VideoFit.FIT),
                playerKeepScreenOn = prefs[Keys.playerKeepScreenOn] ?: true,
                rememberSearchHistory = prefs[Keys.rememberSearchHistory] ?: true,
                autoCheckUpdates = prefs[Keys.autoCheckUpdates] ?: true,
                notifyUpdates = prefs[Keys.notifyUpdates] ?: true,
                autoCheckLibrary = prefs[Keys.autoCheckLibrary] ?: true,
                notifyLibraryUpdates = prefs[Keys.notifyLibraryUpdates] ?: true,
                searchHistory = parseSearchHistory(prefs[Keys.searchHistory]),
                repositories = parseRepositories(prefs[Keys.repositories]),
                preferredSources = parsePreferredSources(prefs[Keys.preferredSources]),
                readerPreferences = ReaderPreferences.decode(prefs[Keys.readerPreferences]),
                downloadQueuePaused = prefs[Keys.downloadQueuePaused] ?: false,
                onboardingDone = prefs[Keys.onboardingDone] ?: false,
                launchAnimation = prefs[Keys.launchAnimation] ?: true,
                wifiOnlyDownloads = prefs[Keys.wifiOnlyDownloads] ?: false,
                notifyDownloads = prefs[Keys.notifyDownloads] ?: true,
                downloadTreeUri = prefs[Keys.downloadTreeUri],
                downloadTreeLabel = prefs[Keys.downloadTreeLabel],
                chapterSkipRules = ChapterSkipRules.decode(
                    prefs[Keys.chapterSkipNumbers],
                    prefs[Keys.chapterSkipPatterns]
                )
            )
        }

    suspend fun setReaderMode(mode: ReaderMode) {
        context.dataStore.edit { it[Keys.readerMode] = mode.name }
    }

    suspend fun setNovelFontSize(size: Int) {
        context.dataStore.edit { it[Keys.novelFontSize] = size.coerceIn(70, 180) }
    }

    suspend fun setNovelLineSpacing(value: Float) {
        context.dataStore.edit { it[Keys.novelLineSpacing] = value.coerceIn(1.2f, 2.4f) }
    }

    suspend fun setNovelTheme(theme: NovelTheme) {
        context.dataStore.edit { it[Keys.novelTheme] = theme.name }
    }

    suspend fun setNovelFont(font: NovelFont) {
        context.dataStore.edit { it[Keys.novelFont] = font.name }
    }

    suspend fun setNovelPaged(enabled: Boolean) {
        context.dataStore.edit { it[Keys.novelPaged] = enabled }
    }

    suspend fun setDynamicColor(enabled: Boolean) {
        context.dataStore.edit { it[Keys.dynamicColor] = enabled }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.dataStore.edit { it[Keys.themeMode] = mode.name }
    }

    suspend fun setAmoledBlack(enabled: Boolean) {
        context.dataStore.edit { it[Keys.amoledBlack] = enabled }
    }

    suspend fun setAccent(palette: AccentPalette) {
        context.dataStore.edit { it[Keys.accent] = palette.name }
    }

    suspend fun setTone(tone: ThemeTone) {
        context.dataStore.edit { it[Keys.tone] = tone.name }
    }

    suspend fun setCornerStyle(style: CornerStyle) {
        context.dataStore.edit { it[Keys.cornerStyle] = style.name }
    }

    suspend fun setAppTextSize(size: AppTextSize) {
        context.dataStore.edit { it[Keys.appTextSize] = size.name }
    }

    suspend fun setLibraryView(view: LibraryView) {
        context.dataStore.edit { it[Keys.libraryView] = view.name }
    }

    suspend fun setLibraryGrid(grid: LibraryGrid) {
        context.dataStore.edit { it[Keys.libraryGrid] = grid.name }
    }

    suspend fun setLibrarySort(sort: LibrarySort) {
        context.dataStore.edit { it[Keys.librarySort] = sort.name }
    }

    suspend fun setMangaFit(fit: MangaFit) {
        context.dataStore.edit { it[Keys.mangaFit] = fit.name }
    }

    suspend fun setReadingDirection(direction: ReadingDirection) {
        context.dataStore.edit { it[Keys.readingDirection] = direction.name }
    }

    suspend fun setReduceMotion(enabled: Boolean) {
        context.dataStore.edit { it[Keys.reduceMotion] = enabled }
    }

    suspend fun setReaderKeepScreenOn(enabled: Boolean) {
        context.dataStore.edit { it[Keys.readerKeepScreenOn] = enabled }
    }

    suspend fun setReaderPreloadNextChapter(enabled: Boolean) {
        context.dataStore.edit { it[Keys.readerPreloadNextChapter] = enabled }
    }

    suspend fun setReaderAutoLongStrip(enabled: Boolean) {
        context.dataStore.edit { it[Keys.readerAutoLongStrip] = enabled }
    }

    suspend fun setSliceTallPages(enabled: Boolean) {
        context.dataStore.edit { it[Keys.sliceTallPages] = enabled }
    }

    suspend fun setWebtoonSidePadding(percent: Int) {
        context.dataStore.edit { it[Keys.webtoonSidePadding] = percent.coerceIn(0, 30) }
    }

    suspend fun setWebtoonMaxWidth(widthDp: Int) {
        context.dataStore.edit { it[Keys.webtoonMaxWidthDp] = widthDp.coerceIn(0, 1600) }
    }

    suspend fun setResumePlayback(enabled: Boolean) {
        context.dataStore.edit { it[Keys.resumePlayback] = enabled }
    }

    suspend fun setSubtitlesEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.subtitlesEnabled] = enabled }
    }

    suspend fun setSubtitleLanguage(language: String) {
        context.dataStore.edit { it[Keys.subtitleLanguage] = language }
    }

    suspend fun setAutoPlayNext(enabled: Boolean) {
        context.dataStore.edit { it[Keys.autoPlayNext] = enabled }
    }

    suspend fun setSeekStep(step: SeekStep) {
        context.dataStore.edit { it[Keys.seekStep] = step.name }
    }

    suspend fun setPlaybackSpeed(speed: PlaybackSpeed) {
        context.dataStore.edit { it[Keys.playbackSpeed] = speed.name }
    }

    suspend fun setVideoFit(fit: VideoFit) {
        context.dataStore.edit { it[Keys.videoFit] = fit.name }
    }

    suspend fun setPlayerKeepScreenOn(enabled: Boolean) {
        context.dataStore.edit { it[Keys.playerKeepScreenOn] = enabled }
    }

    suspend fun setRememberSearchHistory(enabled: Boolean) {
        context.dataStore.edit { it[Keys.rememberSearchHistory] = enabled }
    }

    suspend fun setAutoCheckUpdates(enabled: Boolean) {
        context.dataStore.edit { it[Keys.autoCheckUpdates] = enabled }
    }

    suspend fun setNotifyUpdates(enabled: Boolean) {
        context.dataStore.edit { it[Keys.notifyUpdates] = enabled }
    }

    suspend fun setAutoCheckLibrary(enabled: Boolean) {
        context.dataStore.edit { it[Keys.autoCheckLibrary] = enabled }
    }

    suspend fun setNotifyLibraryUpdates(enabled: Boolean) {
        context.dataStore.edit { it[Keys.notifyLibraryUpdates] = enabled }
    }

    /** Pausing the queue is persisted, so a restart does not silently resume downloads. */
    suspend fun setDownloadQueuePaused(paused: Boolean) {
        context.dataStore.edit { it[Keys.downloadQueuePaused] = paused }
    }

    suspend fun setOnboardingDone(done: Boolean) {
        context.dataStore.edit { it[Keys.onboardingDone] = done }
    }

    suspend fun setLaunchAnimation(enabled: Boolean) {
        context.dataStore.edit { it[Keys.launchAnimation] = enabled }
    }

    suspend fun setWifiOnlyDownloads(enabled: Boolean) {
        context.dataStore.edit { it[Keys.wifiOnlyDownloads] = enabled }
    }

    suspend fun setNotifyDownloads(enabled: Boolean) {
        context.dataStore.edit { it[Keys.notifyDownloads] = enabled }
    }

    /** A null [treeUri] switches back to app storage and drops the persisted grant. */
    suspend fun setDownloadFolder(treeUri: String?, label: String?) {
        context.dataStore.edit { prefs ->
            if (treeUri == null) {
                prefs.remove(Keys.downloadTreeUri)
                prefs.remove(Keys.downloadTreeLabel)
            } else {
                prefs[Keys.downloadTreeUri] = treeUri
                prefs[Keys.downloadTreeLabel] = label.orEmpty()
            }
        }
    }

    /** Records a completed search; newest first, no duplicates, capped at 8 entries. */
    suspend fun addSearchTerm(term: String) {
        val clean = term.trim()
        if (clean.isBlank()) return
        context.dataStore.edit { prefs ->
            val existing = parseSearchHistory(prefs[Keys.searchHistory])
                .filterNot { it.equals(clean, ignoreCase = true) }
            prefs[Keys.searchHistory] = (listOf(clean) + existing)
                .take(MAX_SEARCH_HISTORY)
                .joinToString("\n")
        }
    }

    suspend fun removeSearchTerm(term: String) {
        context.dataStore.edit { prefs ->
            val existing = parseSearchHistory(prefs[Keys.searchHistory])
                .filterNot { it.equals(term, ignoreCase = true) }
            prefs[Keys.searchHistory] = existing.joinToString("\n")
        }
    }

    suspend fun clearSearchHistory() {
        context.dataStore.edit { it.remove(Keys.searchHistory) }
    }

    suspend fun setRepositories(repositories: List<RepositoryConfig>) {
        context.dataStore.edit {
            it[Keys.repositories] = repositories
                .distinctBy { repo -> "${repo.kind}:${repo.url}" }
                .joinToString("\n") { repo -> "${repo.kind.name}|${repo.url}" }
        }
    }

    /** Remembers the provider a user picked for one title. */
    suspend fun setPreferredSource(key: String, sourceId: String) {
        context.dataStore.edit { prefs ->
            val current = parsePreferredSources(prefs[Keys.preferredSources]).toMutableMap()
            current[key] = sourceId
            prefs[Keys.preferredSources] = encodePreferredSources(current)
        }
    }

    /**
     * Stores how one title is read. Each call changes only the fields it was given, so the
     * reader's three chips can be used in any order without the last one wiping the rest;
     * [ReaderPreferences.Edit.Clear] is how one field goes back to the app setting on its
     * own. [clearReaderPreference] returns the whole title to the app settings.
     */
    suspend fun setReaderPreference(
        mediaId: String,
        mode: ReaderPreferences.Edit<ReaderMode> = ReaderPreferences.Edit.Keep,
        fit: ReaderPreferences.Edit<MangaFit> = ReaderPreferences.Edit.Keep,
        direction: ReaderPreferences.Edit<ReadingDirection> = ReaderPreferences.Edit.Keep
    ) {
        context.dataStore.edit { prefs ->
            val current = ReaderPreferences.decode(prefs[Keys.readerPreferences]).toMutableMap()
            val before = current[mediaId] ?: ReaderPreferences.Entry()
            val next = ReaderPreferences.Entry(
                mode = mode.resolved(before.mode),
                fit = fit.resolved(before.fit),
                direction = direction.resolved(before.direction)
            )
            if (next.isEmpty) current.remove(mediaId) else current[mediaId] = next
            prefs[Keys.readerPreferences] = ReaderPreferences.encode(current)
        }
    }

    /** Drops every per-title reader override, so each title follows the app settings. */
    suspend fun clearReaderPreferences() {
        context.dataStore.edit { it.remove(Keys.readerPreferences) }
    }

    /** Removes the overrides stored for one title, used when it leaves the library. */
    suspend fun clearReaderPreference(mediaId: String) {
        context.dataStore.edit { prefs ->
            val current = ReaderPreferences.decode(prefs[Keys.readerPreferences]).toMutableMap()
            if (current.remove(mediaId) != null) {
                prefs[Keys.readerPreferences] = ReaderPreferences.encode(current)
            }
        }
    }

    /** Hides chapters whose recognised number is in [numbers] from every chapter list. */
    suspend fun setChapterSkipNumbers(numbers: Set<Double>) {
        context.dataStore.edit {
            it[Keys.chapterSkipNumbers] = ChapterSkipRules.encodeNumbers(numbers)
        }
    }

    /** Hides chapters whose title matches any of [patterns], one per line. */
    suspend fun setChapterSkipPatterns(patterns: List<String>) {
        context.dataStore.edit {
            it[Keys.chapterSkipPatterns] = ChapterSkipRules.encodePatterns(patterns)
        }
    }

    /** Writes every preference at once; used when restoring a backup. */
    suspend fun apply(settings: Settings) {
        context.dataStore.edit { prefs ->
            prefs[Keys.readerMode] = settings.readerMode.name
            prefs[Keys.novelFontSize] = settings.novelFontSize.coerceIn(70, 180)
            prefs[Keys.novelLineSpacing] = settings.novelLineSpacing.coerceIn(1.2f, 2.4f)
            prefs[Keys.novelTheme] = settings.novelTheme.name
            prefs[Keys.novelFont] = settings.novelFont.name
            prefs[Keys.novelPaged] = settings.novelPaged
            prefs[Keys.dynamicColor] = settings.dynamicColor
            prefs[Keys.themeMode] = settings.themeMode.name
            prefs[Keys.amoledBlack] = settings.amoledBlack
            prefs[Keys.accent] = settings.accent.name
            prefs[Keys.tone] = settings.tone.name
            prefs[Keys.cornerStyle] = settings.cornerStyle.name
            prefs[Keys.appTextSize] = settings.appTextSize.name
            prefs[Keys.libraryView] = settings.libraryView.name
            prefs[Keys.libraryGrid] = settings.libraryGrid.name
            prefs[Keys.librarySort] = settings.librarySort.name
            prefs[Keys.mangaFit] = settings.mangaFit.name
            prefs[Keys.readingDirection] = settings.readingDirection.name
            prefs[Keys.reduceMotion] = settings.reduceMotion
            prefs[Keys.readerKeepScreenOn] = settings.readerKeepScreenOn
            prefs[Keys.readerPreloadNextChapter] = settings.readerPreloadNextChapter
            prefs[Keys.readerAutoLongStrip] = settings.readerAutoLongStrip
            prefs[Keys.sliceTallPages] = settings.sliceTallPages
            prefs[Keys.webtoonSidePadding] = settings.webtoonSidePadding.coerceIn(0, 30)
            prefs[Keys.webtoonMaxWidthDp] = settings.webtoonMaxWidthDp.coerceIn(0, 1600)
            prefs[Keys.resumePlayback] = settings.resumePlayback
            prefs[Keys.subtitlesEnabled] = settings.subtitlesEnabled
            prefs[Keys.subtitleLanguage] = settings.subtitleLanguage
            prefs[Keys.autoPlayNext] = settings.autoPlayNext
            prefs[Keys.seekStep] = settings.seekStep.name
            prefs[Keys.playbackSpeed] = settings.playbackSpeed.name
            prefs[Keys.videoFit] = settings.videoFit.name
            prefs[Keys.playerKeepScreenOn] = settings.playerKeepScreenOn
            prefs[Keys.rememberSearchHistory] = settings.rememberSearchHistory
            prefs[Keys.autoCheckUpdates] = settings.autoCheckUpdates
            prefs[Keys.notifyUpdates] = settings.notifyUpdates
            prefs[Keys.autoCheckLibrary] = settings.autoCheckLibrary
            prefs[Keys.notifyLibraryUpdates] = settings.notifyLibraryUpdates
            prefs[Keys.downloadQueuePaused] = settings.downloadQueuePaused
            prefs[Keys.launchAnimation] = settings.launchAnimation
            prefs[Keys.wifiOnlyDownloads] = settings.wifiOnlyDownloads
            prefs[Keys.notifyDownloads] = settings.notifyDownloads
            prefs[Keys.repositories] = settings.repositories
                .distinctBy { repo -> "${repo.kind}:${repo.url}" }
                .joinToString("\n") { repo -> "${repo.kind.name}|${repo.url}" }
            prefs[Keys.preferredSources] = encodePreferredSources(settings.preferredSources)
            prefs[Keys.readerPreferences] = ReaderPreferences.encode(settings.readerPreferences)
            prefs[Keys.chapterSkipNumbers] =
                ChapterSkipRules.encodeNumbers(settings.chapterSkipRules.numbers)
            prefs[Keys.chapterSkipPatterns] =
                ChapterSkipRules.encodePatterns(settings.chapterSkipRules.titlePatterns)
        }
    }

    /** Current values, for callers that are not collecting the flow (backup, export). */
    suspend fun current(): Settings = settings.first()

    private fun parseSearchHistory(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        return raw.lineSequence()
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinctBy { it.lowercase() }
            .take(MAX_SEARCH_HISTORY)
            .toList()
    }

    private fun parseRepositories(raw: String?): List<RepositoryConfig> {
        if (raw.isNullOrBlank()) return emptyList()
        return raw.lineSequence().mapNotNull { line ->
            val kind = line.substringBefore('|', "").let { value ->
                RepositoryKind.entries.firstOrNull { it.name == value }
            } ?: return@mapNotNull null
            val url = line.substringAfter('|', "").trim()
            if (url.isBlank()) null else RepositoryConfig(kind, url)
        }.toList()
    }

    private fun parsePreferredSources(raw: String?): Map<String, String> =
        PreferredSources.decode(raw)

    private fun encodePreferredSources(values: Map<String, String>): String =
        PreferredSources.encode(values)

    private inline fun <reified T : Enum<T>> String?.toEnum(fallback: T): T =
        this?.let { value -> enumValues<T>().firstOrNull { it.name == value } } ?: fallback
}
