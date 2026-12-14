package app.allfun.ui.reader

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.allfun.data.AppContainer
import app.allfun.data.db.EpisodeEntity
import app.allfun.data.db.ReadingMarkEntity
import app.allfun.data.model.MediaKind
import app.allfun.data.source.SourceIds
import app.allfun.data.net.UserError
import app.allfun.data.net.toUserError
import app.allfun.data.reading.TextAnchor
import app.allfun.data.settings.NovelFont
import app.allfun.data.settings.NovelTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class NovelReaderViewModel(
    private val container: AppContainer,
    private val mediaId: String,
    private val startEpisodeId: String?
) : ViewModel() {

    data class State(
        val title: String = "",
        val chapters: List<EpisodeEntity> = emptyList(),
        val index: Int = 0,
        val chapter: EpisodeEntity? = null,
        /** File URL for a chapter from a locally imported EPUB. */
        val chapterUri: String? = null,
        /** Set for network sources; rendered directly instead of a file URL. */
        val chapterHtml: String? = null,
        val fontSize: Int = 100,
        val lineSpacing: Float = 1.72f,
        val theme: NovelTheme = NovelTheme.DARK,
        val font: NovelFont = NovelFont.SERIF,
        val paged: Boolean = false,
        val marks: List<ReadingMarkEntity> = emptyList(),
        /** Scroll position within the chapter, 0..1, for the reader's progress bar. */
        val fraction: Float = 0f,
        /** Page position in paged mode, reported by the WebView. */
        val page: Int = 1,
        val pageCount: Int = 1,
        val loading: Boolean = true,
        val error: UserError? = null,
        /**
         * The reader has reached the last of the current chapter. Set from the page once
         * every image below the fold has had a chance to decode, so the end-of-chapter card
         * does not appear halfway down a strip that was still loading.
         */
        val atChapterEnd: Boolean = false
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    /** Consumed by the WebView when a chapter document has been laid out. */
    private val restore = NovelRestore()

    private var saveJob: Job? = null
    private var loadJob: Job? = null
    private var lastFraction: Float = 0f

    init {
        viewModelScope.launch {
            container.settings.settings.collect { settings ->
                _state.update {
                    it.copy(
                        fontSize = settings.novelFontSize,
                        lineSpacing = settings.novelLineSpacing,
                        theme = settings.novelTheme,
                        font = settings.novelFont,
                        paged = settings.novelPaged
                    )
                }
            }
        }
        viewModelScope.launch {
            container.database.readingMarkDao().observeForMedia(mediaId).collect { marks ->
                _state.update { it.copy(marks = marks) }
            }
        }
        load()
    }

    private fun load() {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            try {
                val item = container.library.media(mediaId)
                    ?: error("That book is no longer in your library")
                if (item.kind != MediaKind.NOVEL) error("That title is not a book")
                container.library.touchOpened(mediaId)
                val chapters = container.library.episodes(mediaId)
                if (chapters.isEmpty()) error("This book has no readable chapters")
                val saved = container.progress.get(mediaId)
                val wantedId = startEpisodeId ?: saved?.episodeId
                val index = chapters.indexOfFirst { it.id == wantedId }.coerceAtLeast(0)
                _state.update { it.copy(title = item.title, chapters = chapters) }
                val savedFraction = if (saved?.episodeId == chapters[index].id) {
                    (saved.position.toFloat() / saved.total.coerceAtLeast(1L)).coerceIn(0f, 1f)
                } else 0f
                openChapter(index, savedFraction)
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                _state.update { it.copy(loading = false, error = t.toUserError("this book")) }
            }
        }
    }

    fun openChapter(index: Int, restore: Float = 0f, restoreQuote: String? = null) {
        val chapter = _state.value.chapters.getOrNull(index) ?: return
        this.restore.begin(restore, restoreQuote)
        // A save still waiting out its debounce belongs to the chapter being left. It is
        // written now, under that chapter's id, and then cancelled: leaving it pending would
        // let it fire after [lastFraction] was reset to the new chapter's start and record
        // 0% for a chapter the reader actually finished.
        saveJob?.cancel()
        savePendingProgress()
        lastFraction = restore
        // A chapter the reader has flipped past must stop fetching: with the result already
        // discarded by [isCurrent], the only thing an orphaned request still does is spend
        // the provider's time and the user's data.
        loadJob?.cancel()
        _state.update {
            it.copy(
                index = index,
                chapter = chapter,
                chapterUri = null,
                chapterHtml = null,
                loading = true,
                error = null,
                fraction = restore,
                page = 1,
                pageCount = 1,
                // The card belongs to the chapter that just ended; a new chapter starts
                // without one until its own page reports that it has been read to the end.
                atChapterEnd = false
            )
        }
        // Only scroll updates and the final flush write progress. Writing here would
        // reset the chapter we just left to 0% for anyone who pages through the book.
        container.appScope.launch {
            container.library.setEpisodeRead(mediaId, chapter.id, true)
        }

        loadJob = viewModelScope.launch {
            try {
                val item = container.library.media(mediaId)
                    ?: error("That book is no longer in your library")
                // Downloads are keyed by the local episode row.
                val downloaded = container.downloads.localChapter(mediaId, chapter.id)
                if (!downloaded.isNullOrBlank()) {
                    val looksLikeMarkup = downloaded.trimStart().startsWith("<")
                    if (!isCurrent(chapter)) return@launch
                    refineRestoreFromQuote(downloaded)
                    _state.update {
                        it.copy(
                            chapterHtml = htmlDocument(chapter.title, downloaded, looksLikeMarkup),
                            loading = false
                        )
                    }
                    return@launch
                }
                if (item.sourceId == SourceIds.LOCAL_NOVEL) {
                    val href = chapter.url ?: chapter.sourceUnitId
                        ?: error("This EPUB chapter has no file location")
                    val uri = container.bookImporter.chapterUri(mediaId, href)
                    val html = container.bookImporter.chapterHtml(mediaId, href)
                    if (!isCurrent(chapter)) return@launch
                    refineRestoreFromQuote(html ?: "")
                    _state.update {
                        it.copy(chapterUri = uri, chapterHtml = html, loading = false)
                    }
                    return@launch
                }
                val source = container.sourceHub.sourceFor(item.sourceId)
                if (source != null && source.chaptersAreRemote) {
                    val unitId = chapter.sourceUnitId ?: chapter.id
                    val body = source.chapterBody(item.sourceKey, unitId)
                    val text = body ?: source.chapterText(item.sourceKey, unitId)
                    if (!isCurrent(chapter)) return@launch
                    if (text.isNullOrBlank()) {
                        error("This chapter returned no text. The site may need a browser.")
                    }
                    refineRestoreFromQuote(text.orEmpty())
                    _state.update {
                        it.copy(
                            chapterHtml = htmlDocument(chapter.title, text.orEmpty(), body != null),
                            loading = false
                        )
                    }
                } else {
                    error(
                        "This book's provider is not installed. Reinstall the extension " +
                            "to read this title again."
                    )
                }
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
     * A fetch for a chapter the reader has already left must not overwrite the current
     * chapter; fast page-throughs leave several requests in flight.
     */
    private fun isCurrent(chapter: EpisodeEntity): Boolean =
        _state.value.chapter?.id == chapter.id

    /**
     * Where the chapter document should scroll to on this layout: the saved position on the
     * opening layout, and the reader's current place on any reload (rotation, recreation).
     */
    fun consumeRestore(): Float = restore.position(_state.value.fraction)

    /** The passage to search for on the opening layout, or null on a reload. */
    fun consumeRestoreQuote(): String? = restore.quote()

    /**
     * A saved quote is the stable anchor: when the provider has re-published the chapter
     * with extra text, the stored permille points at the wrong paragraph. Locate the
     * quote in the text we actually loaded and fall back to the stored position when it
     * is gone.
     */
    private fun refineRestoreFromQuote(chapterText: String) {
        val quote = restore.pendingQuote() ?: return
        if (chapterText.isBlank()) return
        val stored = (lastFraction * 1000f).toInt().coerceIn(0, 1000)
        restore.refine(
            TextAnchor.resolve(quote, TextAnchor.plainText(chapterText), stored) / 1000f
        )
    }

    fun setPaged(enabled: Boolean) {
        viewModelScope.launch { container.settings.setNovelPaged(enabled) }
    }

    fun saveMark(note: String, quote: String? = null) {
        val chapter = _state.value.chapter ?: return
        viewModelScope.launch {
            container.database.readingMarkDao().upsert(
                ReadingMarkEntity(
                    id = java.util.UUID.randomUUID().toString(),
                    mediaId = mediaId,
                    episodeId = chapter.id,
                    position = (lastFraction.coerceIn(0f, 1f) * 1000).toInt(),
                    quote = quote?.trim()?.takeIf(String::isNotEmpty),
                    note = note.trim().takeIf(String::isNotEmpty)
                )
            )
        }
    }

    fun deleteMark(id: String) {
        viewModelScope.launch { container.database.readingMarkDao().delete(id) }
    }

    /**
     * Retries opening the current chapter from scratch.
     *
     * The error screen's Retry used to call [openChapter], which returns immediately when
     * there are no chapters loaded - so a failure of the very first load left the reader
     * stuck on the error with a button that did nothing.
     */
    fun retry() {
        if (_state.value.chapters.isEmpty()) {
            _state.update { it.copy(loading = true, error = null) }
            load()
        } else {
            openChapter(_state.value.index, _state.value.fraction)
        }
    }

    fun openMark(mark: ReadingMarkEntity) {
        val index = _state.value.chapters.indexOfFirst { it.id == mark.episodeId }
        if (index >= 0) openChapter(index, mark.position / 1000f, mark.quote)
    }

    /**
     * Paged mode reports whole pages so the footer can read like a printed book.
     *
     * [chapterId] is the chapter the reporting document was loaded for. A document that is
     * being replaced can still deliver one last report, and counting it against the new
     * chapter would show the end-of-chapter card over a chapter just opened.
     */
    fun onPage(page: Int, total: Int, chapterId: String? = null) {
        if (chapterId != null && chapterId != _state.value.chapter?.id) return
        val safeTotal = total.coerceAtLeast(1)
        val safePage = page.coerceIn(1, safeTotal)
        if (_state.value.page == safePage && _state.value.pageCount == safeTotal) return
        _state.update { it.copy(page = safePage, pageCount = safeTotal) }
        // Turning to the last page is the paged reader's equivalent of scrolling to the
        // bottom. Only a chapter with more than one page is decided here: the page's own
        // report can arrive before the document has laid out, and a single page at that
        // moment would show the card over a chapter that is just opening. The script
        // reports a genuine one-page chapter itself, once it has settled.
        if (safeTotal > 1 && ChapterEnd.reachedLastPage(safePage, safeTotal)) onReachedEnd(chapterId)
    }

    /**
     * The page reports that the reader has reached the last of the chapter, so the card
     * ending it is shown.
     *
     * Only the card is set here. The chapter is not marked read: the reader may have
     * scrolled to the bottom without finishing, and the mark is the Library's "read" state,
     * which [openChapter] already sets on arrival. Writing 1000/1000 here would claim a
     * chapter was completed just because the last screenful was on display.
     */
    fun onReachedEnd(chapterId: String? = null) {
        if (chapterId != null && chapterId != _state.value.chapter?.id) return
        if (_state.value.atChapterEnd) return
        _state.update { it.copy(atChapterEnd = true) }
    }

    fun onScroll(fraction: Float) {
        val chapter = _state.value.chapter ?: return
        val clamped = fraction.coerceIn(0f, 1f)
        lastFraction = clamped
        _state.update { it.copy(fraction = clamped) }
        saveJob?.cancel()
        // The chapter and position are captured now, not read when the debounce fires: the
        // reader can turn to the next chapter within the 600 ms, and a save that fired then
        // would either be dropped with the job or credit the new chapter with nothing.
        val saving = chapter
        val position = clamped
        saveJob = viewModelScope.launch {
            delay(600)
            container.progress.save(
                mediaId,
                saving.id,
                (position * 1000f).toLong(),
                1000L
            )
        }
    }

    fun nextChapter() {
        val index = _state.value.index
        if (index + 1 < _state.value.chapters.size) goToChapter(index + 1)
    }

    fun previousChapter() {
        val index = _state.value.index
        if (index > 0) goToChapter(index - 1)
    }

    /**
     * Opens a chapter from the picker or the chapter arrows. Progress is stored once per
     * title, so a chapter whose saved position is still current resumes where it left off
     * instead of jumping to the top.
     */
    fun goToChapter(index: Int) {
        val chapter = _state.value.chapters.getOrNull(index) ?: return
        viewModelScope.launch {
            val saved = runCatching { container.progress.get(mediaId) }.getOrNull()
            val fraction = if (saved?.episodeId == chapter.id) {
                (saved.position.toFloat() / saved.total.coerceAtLeast(1L)).coerceIn(0f, 1f)
            } else 0f
            openChapter(index, fraction)
        }
    }

    fun flush() {
        saveJob?.cancel()
        savePendingProgress()
    }

    /**
     * Writes the reader's current place for the chapter on screen, now.
     *
     * Called when the chapter is about to change and when the screen closes. The chapter is
     * taken from the state rather than passed in because this always means "the one being
     * read right now"; a caller that has already switched would pass nothing useful.
     */
    private fun savePendingProgress() {
        val chapter = _state.value.chapter ?: return
        val fraction = lastFraction
        container.appScope.launch {
            container.progress.save(mediaId, chapter.id, (fraction * 1000f).toLong(), 1000L)
        }
    }

    override fun onCleared() {
        flush()
        super.onCleared()
    }

    /** Wraps a chapter body in a minimal document the reader's CSS can style. */
    private fun htmlDocument(title: String, body: String, isHtml: Boolean): String {
        val content = if (isHtml) {
            body
        } else {
            body
                .split(Regex("\n\\s*\n"))
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .joinToString("\n") { paragraph ->
                    "<p>" + escape(paragraph).replace("\n", "<br/>") + "</p>"
                }
        }
        // Remote chapter HTML usually carries its own title element and the reader's
        // top bar already shows the chapter name, so injecting a heading would print it
        // twice. Plain-text bodies have no markup of their own, so they get one.
        val heading = if (isHtml || title.isBlank()) "" else "<h2>" + escape(title) + "</h2>"
        return """
            <!doctype html>
            <html><head><meta charset="utf-8">
            <meta name="viewport" content="width=device-width, initial-scale=1">
            </head><body>$heading$content</body></html>
        """.trimIndent()
    }

    private fun escape(value: String): String = value
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
}
