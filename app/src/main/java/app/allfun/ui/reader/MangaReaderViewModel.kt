package app.allfun.ui.reader

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.allfun.data.AppContainer
import app.allfun.data.db.EpisodeEntity
import app.allfun.data.db.MediaEntity
import app.allfun.data.db.ReadingMarkEntity
import app.allfun.data.model.MediaKind
import app.allfun.data.net.UserError
import app.allfun.data.net.toUserError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class MangaReaderViewModel(
    private val container: AppContainer,
    private val mediaId: String,
    private val startEpisodeId: String?
) : ViewModel() {

    data class State(
        val title: String = "",
        /** Genres of the title, used to pick the reader; see [LongStrip]. */
        val genres: List<String> = emptyList(),
        val episodes: List<EpisodeEntity> = emptyList(),
        val episodeIndex: Int = 0,
        val currentEpisode: EpisodeEntity? = null,
        val pages: List<String> = emptyList(),
        val page: Int = 0,
        val loading: Boolean = true,
        val error: UserError? = null,
        /** Saved pages and notes for this title, newest first. */
        val marks: List<ReadingMarkEntity> = emptyList()
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    private var media: MediaEntity? = null
    private var saveJob: Job? = null

    /** Chapters whose page list this screen has already tried to warm. */
    private val prefetched = mutableSetOf<String>()

    init {
        load()
        viewModelScope.launch {
            container.database.readingMarkDao().observeForMedia(mediaId).collect { marks ->
                _state.update { it.copy(marks = marks) }
            }
        }
    }

    private fun load() {
        viewModelScope.launch {
            try {
                val item = container.library.media(mediaId)
                    ?: error("That title is no longer in your library")
                if (item.kind != MediaKind.MANGA) error("That title is not a manga")
                media = item
                container.library.touchOpened(mediaId)
                val chapters = container.library.episodes(mediaId)
                if (chapters.isEmpty()) error("This title has no chapters yet")
                val saved = container.progress.get(mediaId)
                val wantedId = startEpisodeId ?: saved?.episodeId
                val index = chapters.indexOfFirst { it.id == wantedId }.coerceAtLeast(0)
                _state.update {
                    it.copy(
                        title = item.title,
                        genres = item.genreList,
                        episodes = chapters
                    )
                }
                val startPage = if (saved?.episodeId == chapters[index].id) {
                    saved.position.toInt()
                } else 0
                openChapter(index, startPage)
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                _state.update { it.copy(loading = false, error = t.toUserError("this manga")) }
            }
        }
    }

    fun openChapter(index: Int, startPage: Int = 0) {
        val chapter = _state.value.episodes.getOrNull(index) ?: return
        val item = media ?: return
        // A page save still inside its debounce belongs to the chapter being left. Write it
        // before the state switches to the new chapter, then let it go: a save that fired
        // afterwards would resolve its chapter from the new state and credit the wrong row.
        saveJob?.cancel()
        saveCurrentProgress()
        _state.update {
            it.copy(
                episodeIndex = index,
                currentEpisode = chapter,
                pages = emptyList(),
                page = 0,
                loading = true,
                error = null
            )
        }
        viewModelScope.launch {
            // Opening a chapter is what marks it read, like Komikku's chapter list.
            container.library.setEpisodeRead(mediaId, chapter.id, true)
            try {
                // Downloads are keyed by the local episode row, which is stable even when
                // the provider changes its own chapter URL.
                val local = container.downloads.localPages(mediaId, chapter.id)
                if (local.isNotEmpty()) {
                    val page = markOr(startPage, local.size)
                    if (!isCurrent(chapter)) return@launch
                    _state.update { it.copy(pages = local, page = page, loading = false) }
                    persist(chapter, page, local.size)
                    return@launch
                }
                // The cached path, not `source.pages` directly: reopening a chapter, or
                // opening one a download already fetched, reuses the page list instead of
                // asking the provider again.
                val pages = container.sourceHub.chapterPages(
                    item.sourceId,
                    item.sourceKey,
                    chapter.sourceUnitId ?: chapter.id
                ) ?: error("That source is no longer available")
                if (!isCurrent(chapter)) return@launch
                if (pages.isEmpty()) error("This source returned no pages for that chapter")
                val page = markOr(startPage, pages.size)
                _state.update { it.copy(pages = pages, page = page, loading = false) }
                persist(chapter, page, pages.size)
                prefetchNext(index)
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                if (!isCurrent(chapter)) return@launch
                _state.update {
                    it.copy(loading = false, error = t.toUserError("this chapter"))
                }
            }
        }
    }

    /**
     * Warms the next chapter's page list while this one is still being read.
     *
     * The wait before a chapter appears is almost all provider round-trip. Komikku
     * preloads the adjacent chapter for exactly that reason; here the list is put into
     * the shared cache, so "Next chapter" finds it already resolved. Only the list is
     * fetched - the images still load from Coil when the pages are actually shown.
     *
     * Failures are ignored: a prefetch is a guess, and the real open reports its own
     * error. Downloaded chapters are skipped because they never touch the network.
     */
    private fun prefetchNext(index: Int) {
        val item = media ?: return
        val next = _state.value.episodes.getOrNull(index + 1) ?: return
        if (!prefetched.add(next.id)) return
        viewModelScope.launch {
            if (!container.settings.current().readerPreloadNextChapter) return@launch
            runCatching {
                val local = container.downloads.localPages(mediaId, next.id)
                if (local.isNotEmpty()) return@runCatching
                container.sourceHub.chapterPages(
                    item.sourceId,
                    item.sourceKey,
                    next.sourceUnitId ?: next.id
                )
            }
        }
    }

    /**
     * Reads happen in one direction, so arriving near the end of a chapter is the moment
     * the next one is likely to be opened. The prefetch is guarded by [prefetched], so
     * this can fire on every page without repeating work.
     */
    private fun prefetchIfNearEnd(page: Int, total: Int) {
        if (!ChapterPreload.shouldPrefetch(page, total)) return
        prefetchNext(_state.value.episodeIndex)
    }

    /**
     * A fetch for a chapter the reader has already left must not overwrite the current
     * chapter; fast page-throughs leave several requests in flight.
     */
    private fun isCurrent(chapter: EpisodeEntity): Boolean =
        _state.value.currentEpisode?.id == chapter.id

    /**
     * A bookmark wins over the chapter's start page, because it is the more specific thing
     * the user asked for. The pending position is cleared on first use, so turning pages
     * afterwards moves normally instead of snapping back.
     */
    private fun markOr(startPage: Int, pageCount: Int): Int {
        val marked = pendingMark
        pendingMark = null
        val target = if (marked != null && pageCount > 0) {
            ((marked / 1000f) * pageCount).toInt()
        } else {
            startPage
        }
        return target.coerceIn(0, (pageCount - 1).coerceAtLeast(0))
    }

    fun onPageChanged(page: Int) {
        val current = _state.value
        if (current.pages.isEmpty()) return
        val target = page.coerceIn(0, current.pages.lastIndex)
        if (target == current.page) return
        _state.update { it.copy(page = target) }
        saveJob?.cancel()
        // The chapter is captured now rather than read when the debounce fires. Turning the
        // page that reaches the chapter-end card is followed almost immediately by the next
        // chapter opening, and a save that resolved its chapter then would write the old
        // page number onto the new chapter's progress row.
        val chapter = current.currentEpisode
        val total = current.pages.size
        if (chapter != null) {
            saveJob = viewModelScope.launch {
                delay(350)
                container.progress.save(mediaId, chapter.id, target.toLong(), total.toLong())
            }
        }
        prefetchIfNearEnd(target, total)
    }

    fun nextChapter() {
        val index = _state.value.episodeIndex
        if (index + 1 < _state.value.episodes.size) openChapter(index + 1)
    }

    fun previousChapter() {
        val index = _state.value.episodeIndex
        if (index > 0) openChapter(index - 1)
    }

    fun flush() {
        saveJob?.cancel()
        saveCurrentProgress()
    }

    /**
     * Writes the chapter on screen, at the page on screen, now.
     *
     * Called when the chapter is about to change and when the screen closes, so a position
     * inside the debounce is not lost on the way out.
     */
    private fun saveCurrentProgress() {
        val current = _state.value
        val chapter = current.currentEpisode ?: return
        if (current.pages.isEmpty()) return
        val page = current.page
        val total = current.pages.size
        container.appScope.launch { persist(chapter, page, total) }
    }

    /**
     * Writes a chapter's position. The chapter is a parameter rather than read from the
     * state on purpose: the callers either run after a debounce or on the app scope, and by
     * then the reader may already be in the next chapter.
     */
    private suspend fun persist(chapter: EpisodeEntity, page: Int, total: Int) {
        container.progress.save(mediaId, chapter.id, page.toLong(), total.toLong())
    }

    /**
     * Saves the current page. The position is a permille of the chapter, matching what a
     * novel mark stores, so one column can hold both kinds and a re-published chapter that
     * gains a page still lands near the same place.
     */
    fun saveMark(note: String, quote: String? = null) {
        val current = _state.value
        val chapter = current.currentEpisode ?: return
        if (current.pages.isEmpty()) return
        val position = ((current.page.toFloat() / current.pages.size) * 1000)
            .toInt()
            .coerceIn(0, 1000)
        viewModelScope.launch {
            container.database.readingMarkDao().upsert(
                ReadingMarkEntity(
                    id = java.util.UUID.randomUUID().toString(),
                    mediaId = mediaId,
                    episodeId = chapter.id,
                    position = position,
                    quote = quote?.trim()?.takeIf(String::isNotEmpty),
                    note = note.trim().takeIf(String::isNotEmpty)
                )
            )
        }
    }

    fun deleteMark(id: String) {
        viewModelScope.launch { container.database.readingMarkDao().delete(id) }
    }

    /** Reopens the chapter a mark was made in and restores its page. */
    fun openMark(mark: ReadingMarkEntity) {
        val index = _state.value.episodes.indexOfFirst { it.id == mark.episodeId }
        if (index < 0) return
        // The page count is not known until the chapter resolves, so the fraction is stored
        // before the fetch starts and applied when the pages arrive.
        pendingMark = mark.position
        openChapter(index)
    }

    /** Permille position requested by a bookmark, consumed when the chapter's pages load. */
    private var pendingMark: Int? = null

    override fun onCleared() {
        flush()
        super.onCleared()
    }
}
