package app.allfun.ui.settings

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.allfun.BuildConfig
import app.allfun.data.AppContainer
import app.allfun.data.backup.BackupFormatException
import app.allfun.data.download.StorageReport
import app.allfun.data.extension.ExtensionRepository
import app.allfun.data.net.toUserError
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
import app.allfun.data.settings.ReaderMode
import app.allfun.data.settings.ReadingDirection
import app.allfun.data.settings.RepositoryKind
import app.allfun.data.settings.SeekStep
import app.allfun.data.settings.Settings
import app.allfun.data.settings.ThemeMode
import app.allfun.data.settings.ThemeTone
import app.allfun.data.settings.VideoFit
import app.allfun.data.torrent.TorrentEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Settings actions are split into three kinds: preference writes (instant), local
 * maintenance (storage stats/clear) and network calls (repository test, backup file I/O).
 * The last two run off the main thread and report through [messages] so nothing silently
 * fails.
 */
class SettingsViewModel(private val container: AppContainer) : ViewModel() {

    data class StorageStats(
        val cacheBytes: Long = 0L,
        val extensionBytes: Long = 0L,
        val downloadBytes: Long = 0L,
        val databaseBytes: Long = 0L
    ) {
        val totalBytes: Long get() = cacheBytes + extensionBytes + downloadBytes + databaseBytes
    }

    val settings = container.settings.settings.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = Settings()
    )

    private val _storage = MutableStateFlow<StorageStats?>(null)
    val storage = _storage.asStateFlow()

    /** Per-title usage plus orphan/partial files, shown in the Storage page. */
    private val _storageReport = MutableStateFlow<StorageReport?>(null)
    val storageReport = _storageReport.asStateFlow()

    /** Non-null while a slow action runs; the screen shows it and disables repeat taps. */
    private val _busy = MutableStateFlow<String?>(null)
    val busy = _busy.asStateFlow()

    /**
     * Hosts the user allowed plain HTTP for. Shown in the Network page so an approval
     * made once while adding a server can be taken back; the policy offers no other way
     * to undo it short of clearing app data.
     */
    private val _approvedHosts = MutableStateFlow<List<String>>(emptyList())
    val approvedHosts = _approvedHosts.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages = _messages.asSharedFlow()

    init {
        refreshStorage()
        refreshApprovedHosts()
    }

    // ---- Appearance -------------------------------------------------------------------

    fun setTheme(mode: ThemeMode) = launchSettings { setThemeMode(mode) }

    fun setDynamicColor(enabled: Boolean) = launchSettings { setDynamicColor(enabled) }

    fun setAmoledBlack(enabled: Boolean) = launchSettings { setAmoledBlack(enabled) }

    fun setAccent(palette: AccentPalette) = launchSettings { setAccent(palette) }

    fun setTone(tone: ThemeTone) = launchSettings { setTone(tone) }

    fun setCornerStyle(style: CornerStyle) = launchSettings { setCornerStyle(style) }

    fun setAppTextSize(size: AppTextSize) = launchSettings { setAppTextSize(size) }

    fun setReduceMotion(enabled: Boolean) = launchSettings { setReduceMotion(enabled) }

    fun setReaderKeepScreenOn(enabled: Boolean) = launchSettings { setReaderKeepScreenOn(enabled) }

    fun setReaderPreloadNextChapter(enabled: Boolean) =
        launchSettings { setReaderPreloadNextChapter(enabled) }

    fun setReaderAutoLongStrip(enabled: Boolean) =
        launchSettings { setReaderAutoLongStrip(enabled) }

    fun setSliceTallPages(enabled: Boolean) =
        launchSettings { setSliceTallPages(enabled) }

    fun setWebtoonSidePadding(percent: Int) =
        launchSettings { setWebtoonSidePadding(percent) }

    fun setWebtoonMaxWidth(widthDp: Int) =
        launchSettings { setWebtoonMaxWidth(widthDp) }

    // ---- Reading ----------------------------------------------------------------------

    fun setReaderMode(mode: ReaderMode) = launchSettings { setReaderMode(mode) }

    fun setFontSize(size: Int) = launchSettings { setNovelFontSize(size) }

    fun setLineSpacing(value: Float) = launchSettings { setNovelLineSpacing(value) }

    fun setNovelTheme(theme: NovelTheme) = launchSettings { setNovelTheme(theme) }

    fun setNovelFont(font: NovelFont) = launchSettings { setNovelFont(font) }

    fun setMangaFit(fit: MangaFit) = launchSettings { setMangaFit(fit) }

    fun setReadingDirection(direction: ReadingDirection) =
        launchSettings { setReadingDirection(direction) }

    /** Replaces the hidden chapter numbers; the settings screen parses the user's text. */
    fun setChapterSkipNumbers(numbers: Set<Double>) =
        launchSettings { setChapterSkipNumbers(numbers) }

    /** Replaces the title patterns whose chapters are hidden, one per line. */
    fun setChapterSkipPatterns(patterns: List<String>) =
        launchSettings { setChapterSkipPatterns(patterns) }

    // ---- Library ----------------------------------------------------------------------

    fun setLibraryView(view: LibraryView) = launchSettings { setLibraryView(view) }
    fun setLibraryGrid(grid: LibraryGrid) = launchSettings { setLibraryGrid(grid) }

    fun setLibrarySort(sort: LibrarySort) = launchSettings { setLibrarySort(sort) }

    /**
     * Toggling the check reschedules the periodic job immediately. Without this a user who
     * turns it on would wait up to a day for the existing schedule, or worse, keep a job
     * running after turning it off.
     */
    fun setAutoCheckLibrary(enabled: Boolean) = viewModelScope.launch {
        container.settings.setAutoCheckLibrary(enabled)
        app.allfun.data.update.LibraryUpdateScheduler.sync(container.appContext, enabled)
    }

    fun setNotifyLibraryUpdates(enabled: Boolean) =
        launchSettings { setNotifyLibraryUpdates(enabled) }

    // ---- Playback ---------------------------------------------------------------------

    fun setResumePlayback(enabled: Boolean) = launchSettings { setResumePlayback(enabled) }

    fun setSubtitlesEnabled(enabled: Boolean) = launchSettings { setSubtitlesEnabled(enabled) }

    fun setSubtitleLanguage(language: String) = launchSettings { setSubtitleLanguage(language) }

    fun setAutoPlayNext(enabled: Boolean) = launchSettings { setAutoPlayNext(enabled) }

    fun setSeekStep(step: SeekStep) = launchSettings { setSeekStep(step) }

    fun setPlaybackSpeed(speed: PlaybackSpeed) = launchSettings { setPlaybackSpeed(speed) }

    fun setVideoFit(fit: VideoFit) = launchSettings { setVideoFit(fit) }

    fun setPlayerKeepScreenOn(enabled: Boolean) =
        launchSettings { setPlayerKeepScreenOn(enabled) }

    fun setRememberSearchHistory(enabled: Boolean) =
        launchSettings { setRememberSearchHistory(enabled) }

    fun clearSearchHistory() = launchSettings { clearSearchHistory() }

    /**
     * Wi-Fi only is a rule the queue reads on every pump, so changing it has to wake the
     * queue itself. Without the kick, rows parked as "Waiting for Wi-Fi" stayed parked on
     * a metered link until a network change or a relaunch, even though the user had just
     * allowed mobile data.
     */
    fun setWifiOnlyDownloads(enabled: Boolean) {
        viewModelScope.launch {
            container.settings.setWifiOnlyDownloads(enabled)
            container.downloads.kick()
        }
    }

    // ---- Storage ----------------------------------------------------------------------

    fun refreshStorage() {
        viewModelScope.launch {
            // One pass over the download store: the report already carries the byte total
            // that used to be asked for separately with a second full folder walk, so
            // opening Settings no longer walks the saved chapters twice.
            val report = withContext(Dispatchers.IO) { container.downloads.storageReport() }
            _storage.value = withContext(Dispatchers.IO) {
                StorageStats(
                    cacheBytes = sizeOf(container.cacheDir),
                    extensionBytes = sizeOf(File(container.filesDir, "extensions")),
                    downloadBytes = report.totalBytes,
                    // Room keeps allfun.db beside files/, not inside it, so asking for
                    // files/databases always reported 0 B. Ask for the real path.
                    databaseBytes = container.appContext.getDatabasePath("allfun.db")
                        .parentFile?.let(::sizeOf) ?: 0L
                )
            }
            _storageReport.value = report
        }
    }

    /** Removes files under Downloads that no queue row owns. Caller confirms first. */
    fun cleanOrphanDownloads() {
        if (_busy.value != null) return
        _busy.value = "Cleaning downloads"
        viewModelScope.launch {
            val freed = withContext(Dispatchers.IO) { container.downloads.cleanupOrphans() }
            refreshStorage()
            _messages.tryEmit(
                if (freed > 0L) {
                    "Removed ${formatBytes(freed)} of files that no download referenced."
                } else {
                    "There were no orphaned download files to remove."
                }
            )
            _busy.value = null
        }
    }

    /** Drops failed/cancelled rows and their partial bytes. Completed files are untouched. */
    fun removeStalePartials() {
        if (_busy.value != null) return
        _busy.value = "Removing partial downloads"
        viewModelScope.launch {
            val count = withContext(Dispatchers.IO) { container.downloads.removeStalePartials() }
            refreshStorage()
            _messages.tryEmit(
                if (count > 0) {
                    "Removed $count failed or cancelled download" +
                        (if (count == 1) "" else "s") + " and their partial files."
                } else {
                    "There were no failed or cancelled downloads to remove."
                }
            )
            _busy.value = null
        }
    }

    fun clearCache() {
        if (_busy.value != null) return
        _busy.value = "Clearing cache"
        viewModelScope.launch {
            val freed = withContext(Dispatchers.IO) {
                val before = sizeOf(container.cacheDir)
                // Everything here is regenerable except what the torrent engine owns: a
                // live magnet's metadata and the pieces of the stream being watched are
                // not caches in the "safe to throw away" sense, and re-fetching them can
                // stall on a swarm that never sends the file list twice.
                container.cacheDir.listFiles()
                    ?.filterNot { it.name in TorrentEngine.CACHED_DIRECTORIES }
                    ?.forEach { it.deleteRecursively() }
                before - sizeOf(container.cacheDir)
            }
            refreshStorage()
            _messages.tryEmit(
                if (freed > 0L) {
                    "Cleared ${formatBytes(freed)} of temporary files. Installed extensions " +
                        "and your library were not touched."
                } else {
                    "There was no cached data to clear."
                }
            )
            _busy.value = null
        }
    }

    // ---- Network ----------------------------------------------------------------------

    private fun refreshApprovedHosts() {
        _approvedHosts.value = container.networkPolicy.approvedHosts().sorted()
    }

    /**
     * Takes back an approval granted while adding a server. Only the host's plain-HTTP
     * permission is affected; a source already installed keeps working over HTTPS.
     */
    fun revokeCleartext(host: String) {
        container.networkPolicy.revokeCleartext(host)
        refreshApprovedHosts()
        _messages.tryEmit("Plain HTTP is no longer allowed for $host.")
    }

    fun testConnection() {
        if (_busy.value != null) return
        _busy.value = "Testing connection"
        viewModelScope.launch {
            val repo = ExtensionRepository.BUILT_IN.first { it.kind == RepositoryKind.MANGA }
            val started = System.currentTimeMillis()
            runCatching { container.extensionRepo.load(repo.kind, repo.url) }
                .onSuccess { contents ->
                    val elapsed = System.currentTimeMillis() - started
                    _messages.emit(
                        "Connection works. Keiyoushi listed ${contents.extensions.size} " +
                            "extensions in $elapsed ms."
                    )
                }
                .onFailure { error ->
                    val message = if (error is IllegalArgumentException) {
                        error.message ?: "That repository URL is not valid."
                    } else {
                        error.toUserError("the extension repository").message
                    }
                    _messages.emit("Repository test failed. $message")
                }
            _busy.value = null
        }
    }

    // ---- Backup -----------------------------------------------------------------------

    fun exportBackup(uri: Uri) {
        if (_busy.value != null) return
        _busy.value = "Writing backup"
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    val text = container.backups.export(BuildConfig.VERSION_NAME)
                    val resolver = container.appContext.contentResolver
                    val stream = resolver.openOutputStream(uri, "wt")
                        ?: throw IllegalStateException("That location could not be opened for writing.")
                    stream.use { it.write(text.toByteArray(Charsets.UTF_8)) }
                    text.length
                }
            }.onSuccess {
                _messages.emit(
                    "Backup written. It contains settings, repositories, your library, progress, " +
                        "reading notes and collections."
                )
            }.onFailure { error ->
                _messages.emit(
                    "Could not write the backup. " +
                        (error.message ?: "The selected location is not writable.")
                )
            }
            _busy.value = null
        }
    }

    fun importBackup(uri: Uri) {
        if (_busy.value != null) return
        _busy.value = "Reading backup"
        viewModelScope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    val resolver = container.appContext.contentResolver
                    val text = resolver.openInputStream(uri)?.use { stream ->
                        stream.readBytes().toString(Charsets.UTF_8)
                    } ?: throw IllegalStateException("That file could not be opened.")
                    if (text.length > MAX_BACKUP_CHARS) {
                        throw BackupFormatException(
                            "That file is too large to be an AllFun backup."
                        )
                    }
                    container.backups.import(text)
                }
            }
            result.onSuccess { summary ->
                refreshStorage()
                _messages.emit("${summary.describe()} Extensions and account credentials are " +
                    "not part of a backup, so reinstall them from Extensions.")
            }.onFailure { error ->
                val message = when (error) {
                    is BackupFormatException -> error.message
                    else -> error.toUserError("that backup").message
                }
                _messages.emit("Could not restore this backup. $message")
            }
            _busy.value = null
        }
    }

    private fun launchSettings(write: suspend app.allfun.data.settings.SettingsStore.() -> Unit) {
        viewModelScope.launch { container.settings.run { write() } }
    }

    private fun sizeOf(dir: File): Long {
        if (!dir.exists()) return 0L
        return runCatching {
            dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
        }.getOrDefault(0L)
    }

    companion object {
        /** ~32 MB of JSON is far beyond a real library export; refuse instead of OOMing. */
        private const val MAX_BACKUP_CHARS = 32 * 1024 * 1024

        fun formatBytes(bytes: Long): String {
            if (bytes < 1024L) return "$bytes B"
            val kb = bytes / 1024.0
            if (kb < 1024.0) return String.format(java.util.Locale.US, "%.0f KB", kb)
            val mb = kb / 1024.0
            if (mb < 1024.0) return String.format(java.util.Locale.US, "%.1f MB", mb)
            return String.format(java.util.Locale.US, "%.2f GB", mb / 1024.0)
        }
    }
}
