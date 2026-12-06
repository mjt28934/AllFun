package app.allfun.ui.detail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.allfun.data.AppContainer
import app.allfun.data.content.ContentSourceRef
import app.allfun.data.content.ContentCategory
import app.allfun.data.content.SourceOption
import app.allfun.data.content.category
import app.allfun.data.db.EpisodeEntity
import app.allfun.data.db.DownloadEntity
import app.allfun.data.db.MediaEntity
import app.allfun.data.db.ProgressEntity
import app.allfun.data.net.userMessage
import app.allfun.data.repo.ChapterSkipRules
import app.allfun.data.repo.SourceSwitch
import app.allfun.data.source.StremioSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Loads one library title, refreshes it from its provider, and discovers which other
 * installed providers can serve the same title. A provider is only offered once its own
 * search returned an exact title match, and switching is always an explicit action.
 */
class DetailViewModel(
    private val mediaId: String,
    private val container: AppContainer
) : ViewModel() {

    data class SourceState(
        val loading: Boolean = false,
        val switching: Boolean = false,
        /** Movies list stream providers; their options have no key and never switch media. */
        val streamProviders: Boolean = false,
        /**
         * The title's own provider no longer loads: the extension was removed, or its APK
         * cannot be initialised. The row can never refresh again, so the sheet offers to
         * move it instead of only listing alternatives.
         */
        val primaryStranded: Boolean = false,
        val options: List<SourceOption> = emptyList(),
        val error: String? = null
    )

    val media = container.library.observeMedia(mediaId).stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = null
    )

    val episodes = container.library.observeEpisodes(mediaId).stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList<EpisodeEntity>()
    )

    val progress = container.progress.observe(mediaId).stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = null as ProgressEntity?
    )

    /** Real offline rows for this title; empty when nothing was downloaded. */
    val downloads = container.downloads.forMedia(mediaId).stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList<DownloadEntity>()
    )

    private val _canDownload = MutableStateFlow(false)

    /** True only when the installed provider exposes data AllFun can save. */
    val canDownload: StateFlow<Boolean> = _canDownload.asStateFlow()

    /**
     * Chapters the user never wants to see. Read from settings rather than remembered by
     * this screen, so changing the rules in Settings updates an already-open chapter list
     * instead of only affecting titles opened afterwards.
     */
    val skipRules: StateFlow<ChapterSkipRules> = container.settings.settings
        .map { it.chapterSkipRules }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = ChapterSkipRules()
        )

    /**
     * True while provider metadata is being fetched for this title. A category result
     * opens from its catalogue card, so the episode list arrives after the screen does;
     * the empty state must not claim the provider has no chapters during that window.
     */
    private val _preparing = MutableStateFlow(true)
    val preparing: StateFlow<Boolean> = _preparing.asStateFlow()

    private val _sources = MutableStateFlow(SourceState())
    val sources: StateFlow<SourceState> = _sources.asStateFlow()

    /** Non-null after the user explicitly picks another confirmed provider. */
    val switchMediaId = MutableStateFlow<String?>(null)

    private val _messages = Channel<String>(Channel.BUFFERED)
    val messages = _messages.receiveAsFlow()

    /** Installed provider's display name, shown under the title like Komikku's source line. */
    val sourceName = combine(container.sources.observeAll(), media) { sources, item ->
        sources.firstOrNull { it.id == item?.sourceId }?.name.orEmpty()
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = ""
    )

    private var sourcesJob: Job? = null

    init {
        viewModelScope.launch {
            container.library.touchOpened(mediaId)
            // Opening the title is what the badge on the poster was asking for, so it goes
            // away here rather than after the reader finishes a chapter. The refresh below
            // fetches the current list, so the new chapters are on screen either way.
            container.library.clearNewChapters(mediaId)
            _canDownload.value = container.library.media(mediaId)
                ?.let { container.sourceHub.sourceFor(it.sourceId)?.supportsDownloads } == true
            refresh()
            findSources()
        }
    }

    /** Pulls fresh metadata and units from the source, silently failing when offline. */
    suspend fun refresh(force: Boolean = false) {
        _preparing.value = true
        try {
            val media = container.library.media(mediaId) ?: return
            val source = container.sourceHub.sourceFor(media.sourceId) ?: return
            // Torrent playback needs libtorrent's session and DHT; warming them while
            // the viewer reads the detail page removes that wait from the Play button.
            if (media.kind.isVideo && source is StremioSource) {
                container.torrents.warmUp()
            }
            val ref = ContentSourceRef(
                sourceId = media.sourceId,
                sourceName = source.name,
                key = media.sourceKey,
                type = source.type
            )
            // Metadata may come from another installed addon when this title's catalogue
            // addon has none (Stremio separates catalogues from metadata).
            val bundle = container.content.detailsWithUnits(ref, force = force).getOrNull()
            if (bundle == null) {
                // Nothing can answer `meta`, but a film is still playable from the id its
                // catalogue card carried, so keep one unit instead of an empty list.
                container.library.ensurePlayableUnit(mediaId)
                return
            }
            container.library.savePreview(
                sourceId = media.sourceId,
                sourceType = source.type,
                details = bundle.details,
                units = bundle.units
            )
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            // Keep whatever is cached in the database.
        } finally {
            _preparing.value = false
        }
    }

    /**
     * Builds the "Available sources" list. This does not auto-select anything: every
     * option shows its real confirmation state and the user decides.
     */
    fun findSources() {
        if (sourcesJob?.isActive == true) return
        sourcesJob = viewModelScope.launch {
            val item = container.library.media(mediaId) ?: return@launch
            _sources.update { it.copy(loading = true, error = null) }
            try {
                val category = item.kind.category()
                val entity = container.sources.byId(item.sourceId)
                val primary = ContentSourceRef(
                    sourceId = item.sourceId,
                    sourceName = entity?.name ?: "Current source",
                    key = item.sourceKey,
                    type = entity?.type ?: category.sourceType
                )
                // Resolved once: a null source is the exact condition a migration exists for,
                // and asking twice could disagree if an extension finishes loading between
                // the two calls.
                val currentSource = container.sourceHub.sourceFor(item.sourceId)
                val stremioOrigin = currentSource is StremioSource
                val streamMode = category == ContentCategory.MOVIES && stremioOrigin
                val stranded = currentSource == null
                val options: List<SourceOption> = if (streamMode) {
                    // Catalogue addons supplied the cover only; list the addons that can
                    // actually answer a stream request for this id.
                    container.content.streamSources(
                        key = item.sourceKey,
                        category = category,
                        title = item.title
                    )
                } else {
                    val found = container.content.alternateSources(
                        title = item.title,
                        category = category,
                        primary = primary,
                        primaryStatus = primaryStatus(item)
                    ).toMutableList()
                    if (found.none { it.isPrimary }) {
                        found.add(
                            0,
                            SourceOption(
                                sourceId = item.sourceId,
                                sourceName = primary.sourceName,
                                key = item.sourceKey,
                                category = category,
                                isPrimary = true,
                                isPreferred = false,
                                available = true,
                                statusLabel = primaryStatus(item)
                            )
                        )
                    }
                    found
                }
                _sources.update {
                    it.copy(
                        loading = false,
                        streamProviders = streamMode,
                        primaryStranded = stranded,
                        options = options
                    )
                }
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                _sources.update {
                    it.copy(loading = false, error = t.userMessage("available sources"))
                }
            }
        }
    }

    /**
     * Moves this title onto [option]'s provider instead of opening a second copy.
     *
     * The difference from [useSource] is what survives: that action opens the other provider
     * as a new title and carries the place across, which is right when the old provider still
     * works. This is for a provider that has stopped working, where the old title would stay
     * on the shelf forever, unrefreshable and holding the downloads. The row itself moves, so
     * the chapter list is replaced and progress, marks and downloaded files follow it.
     */
    fun migrateTo(option: SourceOption) {
        val item = media.value ?: return
        if (!option.available || option.key == null || option.isPrimary) return
        viewModelScope.launch {
            _sources.update { it.copy(switching = true) }
            try {
                val source = container.sourceHub.sourceFor(option.sourceId)
                    ?: error("That source is no longer installed")
                val ref = ContentSourceRef(
                    sourceId = option.sourceId,
                    sourceName = option.sourceName,
                    key = option.key,
                    type = source.type
                )
                val bundle = container.content.detailsWithUnits(ref).getOrThrow()
                val report = container.migration.migrate(
                    media = item,
                    newSourceId = option.sourceId,
                    newSourceName = option.sourceName,
                    newKey = bundle.details.key,
                    units = bundle.units
                )
                rememberPreferred(item, option.sourceId)
                switchMediaId.value = report.mediaId
                // The message names what actually moved, so a migration that found no
                // matching chapters does not claim the reader's place came with it.
                val carried = buildList {
                    if (report.chaptersStillRead > 0) {
                        add("${report.chaptersStillRead} read " +
                            (if (report.chaptersStillRead == 1) "chapter" else "chapters"))
                    }
                    if (report.keptProgress) add("your place")
                    if (report.keptDownloads > 0) {
                        add("${report.keptDownloads} saved " +
                            (if (report.keptDownloads == 1) "chapter" else "chapters"))
                    }
                }
                val detail = if (carried.isEmpty()) {
                    "no reading history matched the new chapter list"
                } else {
                    "carried ${carried.joinToString(", ")}"
                }
                val orphaned = report.droppedDownloads.size
                val tail = if (orphaned > 0) {
                    " $orphaned saved " + (if (orphaned == 1) "chapter has" else "chapters have") +
                        " no match on the new source and can be removed in Downloads."
                } else {
                    ""
                }
                _messages.send("Moved to ${option.sourceName}; $detail.$tail")
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                _messages.send(t.userMessage("that source"))
            } finally {
                _sources.update { it.copy(switching = false) }
            }
        }
    }

    /**
     * Switches the detail page to another provider that already confirmed it has this
     * title. The preview is saved first so the reader/player always has a database id.
     */
    fun useSource(option: SourceOption) {
        val item = media.value ?: return
        if (!option.available) return
        viewModelScope.launch {
            if (_sources.value.streamProviders) {
                // A stream provider supplies playback, not metadata, so the detail page
                // keeps its catalogue source and only the preference changes.
                rememberPreferred(item, option.sourceId)
                _messages.send("${option.sourceName} is now preferred for playback.")
                return@launch
            }
            if (option.key == null) return@launch
            if (option.isPrimary) {
                rememberPreferred(item, option.sourceId)
                return@launch
            }
            _sources.update { it.copy(switching = true) }
            try {
                val source = container.sourceHub.sourceFor(option.sourceId)
                    ?: error("That source is no longer installed")
                val ref = ContentSourceRef(
                    sourceId = option.sourceId,
                    sourceName = option.sourceName,
                    key = option.key,
                    type = source.type
                )
                val bundle = container.content.detailsWithUnits(ref).getOrThrow()
                val newId = container.library.savePreview(
                    sourceId = option.sourceId,
                    sourceType = source.type,
                    details = bundle.details,
                    units = bundle.units
                )
                val carried = carryProgress(item.id, newId)
                rememberPreferred(item, option.sourceId)
                switchMediaId.value = newId
                if (carried > 0) {
                    _messages.send(
                        if (carried == 1) {
                            "Opened ${option.sourceName} and carried your place across."
                        } else {
                            "Opened ${option.sourceName} and carried your place across " +
                                "$carried chapters."
                        }
                    )
                }
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                _messages.send(t.userMessage("that source"))
            } finally {
                _sources.update { it.copy(switching = false) }
            }
        }
    }

    /**
     * Moves the reader's place from the old title to the new one. Returns the number of
     * chapters now marked read on the new source, so the message can say what happened
     * instead of claiming a success the match did not find.
     */
    private suspend fun carryProgress(oldId: String, newId: String): Int {
        if (oldId == newId) return 0
        val oldEpisodes = container.library.episodes(oldId)
        val newEpisodes = container.library.episodes(newId)
        if (oldEpisodes.isEmpty() || newEpisodes.isEmpty()) return 0

        val read = SourceSwitch.readChapterIds(oldEpisodes, newEpisodes)
        if (read.isNotEmpty()) container.library.markEpisodesRead(newId, read)

        SourceSwitch.carryProgress(
            container.progress.get(oldId),
            oldEpisodes,
            newEpisodes
        )?.let { carried ->
            // Saving before navigating means the detail page's progress row and the reader's
            // starting page agree the moment the new title opens.
            container.progress.save(newId, carried.episodeId, carried.position, carried.total)
        }
        return read.size
    }

    private suspend fun rememberPreferred(item: MediaEntity, sourceId: String) {
        container.content.rememberPreferredSource(item.title, item.kind.category(), sourceId)
        _sources.update { state ->
            state.copy(
                options = state.options.map { option ->
                    option.copy(isPreferred = option.sourceId == sourceId)
                }
            )
        }
    }

    fun toggleLibrary() {
        viewModelScope.launch {
            val item: MediaEntity = container.library.media(mediaId) ?: return@launch
            container.library.setInLibrary(mediaId, !item.inLibrary)
        }
    }

    fun toggleFavorite() {
        viewModelScope.launch { container.library.toggleFavorite(mediaId) }
    }

    /**
     * Queues one chapter/episode, or every unit of the title when [unitId] is null. The
     * wording comes from what really happened: rows already queued/completed are skipped.
     */
    fun download(unitId: String? = null) {
        viewModelScope.launch {
            val ids = if (unitId == null) episodes.value.map { it.id } else listOf(unitId)
            queue(ids)
        }
    }

    /**
     * Queues an explicit set, used by the download menu where the scope (next ten unread,
     * everything) is decided on the detail screen.
     */
    fun downloadChapters(chapters: List<EpisodeEntity>) {
        viewModelScope.launch { queue(chapters.map { it.id }) }
    }

    private suspend fun queue(ids: List<String>) {
        if (ids.isEmpty()) {
            _messages.send("This provider has not listed any chapters or episodes yet.")
            return
        }
        if (!container.downloads.canDownload(mediaId)) {
            _messages.send("This provider does not offer downloads.")
            return
        }
        val queued = container.downloads.enqueue(mediaId, ids)
        _messages.send(
            when {
                queued == 0 -> "Everything selected is already downloaded or queued."
                queued == 1 -> "Added 1 download to the queue."
                else -> "Added $queued downloads to the queue."
            }
        )
    }

    fun cancelDownload(key: String) {
        viewModelScope.launch {
            container.downloads.cancel(key)
            _messages.send("Download cancelled.")
        }
    }

    fun removeDownload(key: String) {
        viewModelScope.launch {
            container.downloads.remove(key)
            _messages.send("Downloaded files removed.")
        }
    }

    fun retryDownload(key: String) {
        viewModelScope.launch { container.downloads.retry(key) }
    }

    /** Marks one chapter read or unread from the chapter list or its action sheet. */
    fun setRead(episodeId: String, read: Boolean) {
        viewModelScope.launch { container.library.setEpisodeRead(mediaId, episodeId, read) }
    }

    fun markAllRead() {
        viewModelScope.launch {
            container.library.setAllEpisodesRead(mediaId, true)
            _messages.send("Marked every chapter as read.")
        }
    }

    /** Pull-to-refresh equivalent for the toolbar overflow. */
    fun refreshNow() {
        viewModelScope.launch { refresh(force = true) }
    }

    fun clearSwitch() {
        switchMediaId.value = null
    }

    private fun primaryStatus(media: MediaEntity): String = buildList {
        media.kind.label.takeIf { media.kind.isVideo }?.let(::add)
        media.year?.let { add(it.toString()) }
        media.status?.takeIf { it.isNotBlank() }?.let(::add)
        media.author?.takeIf { it.isNotBlank() }?.let(::add)
        media.genreList.take(2).joinToString(", ").takeIf { it.isNotBlank() }?.let(::add)
    }.joinToString(" · ").ifBlank { "Available" }
}
