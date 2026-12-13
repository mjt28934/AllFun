package app.allfun.ui.category

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.allfun.data.AppContainer
import app.allfun.data.content.CategoryFeed
import app.allfun.data.content.ContentCategory
import app.allfun.data.content.ContentItem
import app.allfun.data.content.ContentSourceRef
import app.allfun.data.content.ProviderStatus
import app.allfun.data.content.format
import app.allfun.data.content.matchesFormat
import app.allfun.data.content.previewDetails
import app.allfun.data.content.refId
import app.allfun.data.content.titleKey
import app.allfun.data.db.DownloadStatus
import app.allfun.data.db.LibraryRow
import app.allfun.data.model.MediaDetails
import app.allfun.data.net.UserError
import app.allfun.data.net.toUserError
import app.allfun.data.net.userMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Sort orders offered on every category screen. [POPULAR] and [LATEST] use the shelves
 * the providers themselves returned (popular/top catalogues, latest/updated catalogues);
 * a title that appeared in both keeps its strongest shelf. Nothing is re-ranked by a
 * hidden heuristic, and titles missing from those shelves simply follow in source order.
 */
enum class CategorySort(val label: String, val shortLabel: String) {
    POPULAR("Popular", "Popular"),
    LATEST("Latest", "Latest"),
    TITLE_ASC("Title A–Z", "A–Z"),
    SOURCE("By source", "Source");

    val quick: Boolean get() = this == POPULAR || this == LATEST
}

/** Four-digit year in a provider's card subtitle, e.g. Cinemeta's "2010–2015". */
private val CARD_YEAR = Regex("""\b(19|20)\d{2}\b""")

/**
 * Hard ceiling on accumulated "Load more" results. Every page is a real provider round
 * trip, so without a limit a long session could hold tens of thousands of cards and
 * eventually run the app out of memory.
 */
private const val MAX_EXTRA_ITEMS = 3_000

/**
 * One ViewModel drives all three category screens. The only differences between them
 * are the category passed in and the filters the UI offers; aggregation, deduping,
 * pagination and error isolation are shared.
 */
class CategoryViewModel(
    val category: ContentCategory,
    private val container: AppContainer
) : ViewModel() {

    data class UiState(
        val loading: Boolean = true,
        val refreshing: Boolean = false,
        val feed: CategoryFeed? = null,
        val error: UserError? = null,
        val query: String = "",
        val searching: Boolean = false,
        val searchResults: List<ContentItem> = emptyList(),
        val searchStatuses: List<ProviderStatus> = emptyList(),
        val searchError: UserError? = null,
        val sourceFilter: String? = null,
        val formatFilter: String? = null,
        val genreFilter: String? = null,
        val yearFilter: Int? = null,
        val authorFilter: String? = null,
        val sort: CategorySort = CategorySort.POPULAR,
        val enrichment: Map<String, MediaDetails?> = emptyMap(),
        /**
         * Winning provider per title key: the source that reported the most chapters or
         * episodes. Empty until the first comparison answers; the grid shows the
         * first-seen provider meanwhile.
         */
        val bestSource: Map<String, String> = emptyMap(),
        val enriching: Boolean = false,
        val filtersOpen: Boolean = false,
        val extraItems: List<ContentItem> = emptyList(),
        val loadingMore: Boolean = false,
        val canLoadMore: Boolean = false,
        val page: Int = 0,
        val loadMoreError: String? = null
    ) {
        val allItems: List<ContentItem>
            get() = (feed?.items.orEmpty() + extraItems).map(::withBestSource)

        /** Search results with the same most-chapters promotion applied. */
        val rankedSearchResults: List<ContentItem>
            get() = searchResults.map(::withBestSource)

        /**
         * Promotes the provider chosen by [bestSource] without dropping the others: the
         * list is only reordered, so the "+N" count and the detail screen's source
         * selector stay truthful. A winner that is not one of this item's providers (for
         * example a search result whose key differs) leaves the item untouched.
         */
        private fun withBestSource(item: ContentItem): ContentItem {
            val winner = bestSource[item.identityKey] ?: return item
            if (refId(item.primary) == winner) return item
            val index = item.sources.indexOfFirst { refId(it) == winner }
            if (index <= 0) return item
            val reordered = ArrayList<ContentSourceRef>(item.sources.size)
            reordered += item.sources[index]
            item.sources.forEachIndexed { position, ref ->
                if (position != index) reordered += ref
            }
            return item.copy(sources = reordered)
        }

        fun detailsFor(item: ContentItem): MediaDetails? = enrichment[refId(item.primary)]

        /** Applies filters, then the user's sort order, keeping provider order otherwise. */
        fun sorted(items: List<ContentItem>): List<ContentItem> = when (sort) {
            CategorySort.POPULAR -> orderedByLane(
                items,
                listOf("POPULAR", "TRENDING", "RECENT", "LATEST", "OTHER")
            )
            CategorySort.LATEST -> latestOrder(items)
            CategorySort.TITLE_ASC -> items.sortedWith(
                compareBy(String.CASE_INSENSITIVE_ORDER) { it.title }
            )
            CategorySort.SOURCE -> items.sortedWith(
                compareBy<ContentItem, String>(String.CASE_INSENSITIVE_ORDER) { it.sourceLabel }
                    .thenBy(String.CASE_INSENSITIVE_ORDER) { it.title }
            )
        }

        /**
         * Orders real provider results by the lane they came from. The rank is built once
         * per call from the feed's shelves, so ten titles that were on the "Popular" shelf
         * stay ahead of the ones only found on "Latest".
         */
        private fun orderedByLane(
            items: List<ContentItem>,
            priority: List<String>
        ): List<ContentItem> {
            val shelves = feed?.shelves.orEmpty()
            val rank = HashMap<String, Int>(shelves.size * 8)
            var index = 0
            priority.forEach { lane ->
                shelves.firstOrNull { it.id.endsWith(":$lane") }?.items?.forEach { item ->
                    rank.putIfAbsent(titleKey(item.title), index++)
                }
            }
            if (rank.isEmpty()) return items
            return items.sortedBy { rank[titleKey(it.title)] ?: Int.MAX_VALUE }
        }

        /**
         * Latest uses the provider's own latest/updated shelf when there is one. Many
         * addons publish a single catalogue, so every title landed in the same lane and
         * Popular and Latest looked identical. In that case order by the release year the
         * provider printed on the card (Cinemeta includes it), so the newest titles lead.
         */
        private fun latestOrder(items: List<ContentItem>): List<ContentItem> {
            val hasLatestShelf = feed?.shelves.orEmpty().any { shelf ->
                shelf.id.endsWith(":LATEST") || shelf.id.endsWith(":RECENT")
            }
            val byLane = orderedByLane(
                items,
                listOf("LATEST", "RECENT", "TRENDING", "POPULAR", "OTHER")
            )
            if (hasLatestShelf) return byLane
            return byLane.sortedWith(
                compareByDescending<ContentItem> { releaseYear(it) ?: Int.MIN_VALUE }
                    .thenBy(String.CASE_INSENSITIVE_ORDER) { it.title }
            )
        }

        private fun releaseYear(item: ContentItem): Int? =
            detailsFor(item)?.year
                ?: CARD_YEAR.find(item.stub.subtitle.orEmpty())?.value?.toIntOrNull()

        fun filtered(items: List<ContentItem>): List<ContentItem> = items.mapNotNull { item ->
            val details = detailsFor(item)
            if (sourceFilter != null && item.sources.none { it.sourceId == sourceFilter }) {
                return@mapNotNull null
            }
            if (!item.matchesFormat(formatFilter, details)) return@mapNotNull null
            if (genreFilter != null && details?.genres?.none {
                    it.equals(genreFilter, ignoreCase = true)
                } != false
            ) {
                return@mapNotNull null
            }
            if (yearFilter != null && details?.year != yearFilter) return@mapNotNull null
            if (authorFilter != null) {
                val author = details?.author.orEmpty()
                val artist = details?.artist.orEmpty()
                if (!author.contains(authorFilter, true) && !artist.contains(authorFilter, true)) {
                    return@mapNotNull null
                }
            }
            val preferred = sourceFilter ?: return@mapNotNull item
            item.copy(
                sources = item.sources.sortedByDescending { it.sourceId == preferred }
            )
        }

        val formatOptions: List<String>
            get() = allItems.mapNotNull { item ->
                item.format(detailsFor(item))
            }.distinct().sorted()

        val genreOptions: List<String>
            get() = allItems.flatMap { detailsFor(it)?.genres.orEmpty() }
                .filter { it.isNotBlank() }
                .distinct()
                .sorted()

        val yearOptions: List<Int>
            get() = allItems.mapNotNull { detailsFor(it)?.year }
                .distinct()
                .sortedDescending()

        val authorOptions: List<String>
            get() = allItems.flatMap { item ->
                listOfNotNull(detailsFor(item)?.author, detailsFor(item)?.artist)
            }.filter { it.isNotBlank() }
                .distinct()
                .sorted()

        val hasActiveFilters: Boolean
            get() = sourceFilter != null || formatFilter != null || genreFilter != null ||
                yearFilter != null || authorFilter != null
    }

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    val libraryRows: StateFlow<List<LibraryRow>> = container.library.observeLibraryWithProgress()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /**
     * Media ids with at least one finished download. Catalogue cards use this to say
     * "Offline" without a per-card database query; a failed or running download does not
     * claim to be available offline.
     */
    val downloadedMedia: StateFlow<Set<String>> = container.downloads.downloads
        .map { rows ->
            rows.filter { it.status == DownloadStatus.COMPLETED }
                .mapTo(HashSet()) { it.mediaId }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    val openMediaId = MutableStateFlow<String?>(null)

    private val _messages = Channel<String>(Channel.BUFFERED)
    val messages = _messages.receiveAsFlow()

    private var feedJob: Job? = null
    private var searchJob: Job? = null
    private var enrichJob: Job? = null
    private var feedRankJob: Job? = null
    private var searchRankJob: Job? = null
    private var searchGeneration = 0

    private var adoptPartials = true

    init {
        viewModelScope.launch {
            container.content.feedProgress.collect { feeds ->
                if (!adoptPartials) return@collect
                val partial = feeds[category] ?: return@collect
                if (partial.items.isEmpty() && partial.statuses.isEmpty()) return@collect
                _state.update { state ->
                    state.copy(
                        feed = partial,
                        loading = false,
                        canLoadMore = partial.canLoadMore
                    )
                }
            }
        }
        loadFeed(force = false)
    }

    /**
     * Called when the screen comes back to the foreground. Returning from Settings after
     * installing a source must not leave the category on its old, empty provider list, so
     * the enabled source ids are compared and a real refresh only happens when they differ.
     */
    fun onResume() {
        viewModelScope.launch {
            val ids = runCatching { container.content.enabledSources(category) }
                .getOrDefault(emptyList())
                .map { it.id }
                .sorted()
            // The initial load is already running; only a changed provider set triggers work.
            val known = _state.value.feed?.sources?.map { it.id }?.sorted() ?: return@launch
            if (known != ids) refresh()
        }
    }

    /** Explicit refresh: re-asks every provider instead of using the short feed cache. */
    fun refresh() = loadFeed(force = true)

    /**
     * [force] is false only for a screen's first load, which may reuse the feed another
     * screen fetched moments ago; the refresh control and a changed provider set always
     * go back to the sources.
     */
    private fun loadFeed(force: Boolean) {
        feedJob?.cancel()
        feedJob = viewModelScope.launch {
            val current = _state.value
            _state.update {
                it.copy(
                    loading = current.feed == null,
                    refreshing = current.feed != null,
                    error = null,
                    loadMoreError = null
                )
            }
            try {
                val feed = container.content.categoryFeed(category, force = force)
                adoptPartials = false
                _state.update {
                    it.copy(
                        feed = feed,
                        loading = false,
                        refreshing = false,
                        page = 0,
                        extraItems = emptyList(),
                        bestSource = emptyMap(),
                        canLoadMore = feed.canLoadMore,
                        error = when {
                            feed.sources.isEmpty() -> null
                            feed.items.isNotEmpty() -> null
                            feed.statuses.isNotEmpty() &&
                                feed.statuses.all { !it.available } -> UserError(
                                "None of your ${category.shortLabel.lowercase()} sources could be reached.",
                                feed.statuses.joinToString("\n") { status ->
                                    "${status.sourceName}: ${status.message.orEmpty()}"
                                }
                            )
                            else -> null
                        }
                    )
                }
                rankDuplicates(feed.items)
            } catch (t: Throwable) {
                if (t is CancellationException) {
                    // A cancelled load must never leave the screen on its spinner.
                    _state.update { it.copy(loading = false, refreshing = false) }
                    throw t
                }
                adoptPartials = false
                _state.update {
                    it.copy(
                        loading = false,
                        refreshing = false,
                        error = t.toUserError(category.label.lowercase())
                    )
                }
            }
        }
    }

    fun setQuery(query: String) {
        _state.update { it.copy(query = query) }
        searchJob?.cancel()
        searchRankJob?.cancel()
        if (query.isBlank()) {
            _state.update {
                it.copy(
                    searching = false,
                    searchResults = emptyList(),
                    searchStatuses = emptyList(),
                    searchError = null
                )
            }
            return
        }
        val generation = ++searchGeneration
        searchJob = viewModelScope.launch {
            delay(450)
            if (generation != searchGeneration) return@launch
            _state.update { it.copy(searching = true, searchError = null) }
            try {
                val response = container.content.search(query, category)
                if (generation != searchGeneration) return@launch
                _state.update {
                    it.copy(
                        searching = false,
                        searchResults = response.results[category].orEmpty(),
                        searchStatuses = response.statuses,
                        searchError = null
                    )
                }
                rankDuplicates(response.results[category].orEmpty(), search = true)
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                if (generation != searchGeneration) return@launch
                _state.update {
                    it.copy(
                        searching = false,
                        searchError = t.toUserError("search")
                    )
                }
            }
        }
    }

    fun clearSearch() = setQuery("")

    fun loadMore() {
        val current = _state.value
        if (current.loadingMore || !current.canLoadMore) return
        val nextPage = current.page + 1
        _state.update { it.copy(loadingMore = true, loadMoreError = null) }
        viewModelScope.launch {
            try {
                val page = container.content.loadMore(category, nextPage)
                _state.update { state ->
                    val merged = mergeMore(state, page.items)
                    // A provider that ignores the requested page (or repeats page 1) returns
                    // rows the merge already had. Counting those as "more" left the button
                    // permanently enabled but doing nothing, so the page only advances the
                    // queue when it actually added something.
                    val added = merged.size - state.extraItems.size
                    state.copy(
                        loadingMore = false,
                        page = nextPage,
                        extraItems = merged,
                        // Stop asking for pages once the ceiling is reached; otherwise the
                        // button would fetch rows that can no longer be shown.
                        canLoadMore = page.hasMore &&
                            added > 0 &&
                            merged.size < MAX_EXTRA_ITEMS,
                        loadMoreError = page.statuses
                            .firstOrNull { !it.available }
                            ?.let { status -> "${status.sourceName}: ${status.message.orEmpty()}" }
                    )
                }
                rankDuplicates(_state.value.extraItems)
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                _state.update {
                    it.copy(loadingMore = false, loadMoreError = t.userMessage("more results"))
                }
            }
        }
    }

    /**
     * Merges one page into the accumulated results. The grid keys every card by source
     * and provider key, so dedupe on exactly that: a title that came back from a second
     * lane under a different display name used to keep both cards, and LazyVerticalGrid
     * throws when two items share a key. Titles already in the first feed page are
     * skipped so the two lists cannot collide either.
     */
    private fun mergeMore(state: UiState, incoming: List<ContentItem>): List<ContentItem> {
        val feedItems = state.feed?.items.orEmpty()
        val feedRefs = feedItems.mapTo(HashSet(feedItems.size)) { refKey(it) }
        val feedTitles = feedItems.mapTo(HashSet(feedItems.size)) { titleKey(it.title) }
        val merged = LinkedHashMap<String, ContentItem>()
        val refOwner = HashMap<String, String>()

        fun add(item: ContentItem) {
            val ref = refKey(item)
            val title = titleKey(item.title).ifBlank { item.primary.key }
            val key = refOwner[ref] ?: title
            val existing = merged[key]
            if (existing == null) {
                if (merged.size >= MAX_EXTRA_ITEMS) return
                merged[key] = item
            } else {
                merged[key] = existing.copy(
                    sources = (existing.sources + item.sources)
                        .distinctBy { it.sourceId to it.key }
                )
            }
            refOwner[ref] = key
        }

        state.extraItems.forEach(::add)
        incoming.forEach { item ->
            if (refKey(item) in feedRefs) return@forEach
            if (titleKey(item.title) in feedTitles) return@forEach
            add(item)
        }
        return merged.values.toList()
    }

    private fun refKey(item: ContentItem): String =
        item.primary.sourceId + "|" + item.primary.key

    /**
     * Opens a category result the same way Library opens a saved title: the local row is
     * written first, so navigation starts immediately, and the provider's metadata and
     * episode list fill in behind the detail screen. Provider failures are therefore
     * invisible to navigation: even a catalogue addon with no `meta` resource opens.
     */
    fun open(item: ContentItem) {
        viewModelScope.launch {
            val ref = item.primary
            val source = container.sourceHub.sourceFor(ref.sourceId)
            if (source == null) {
                _messages.send("That source is no longer installed.")
                return@launch
            }
            val mediaId = try {
                container.library.savePreview(
                    sourceId = ref.sourceId,
                    sourceType = source.type,
                    details = item.previewDetails(),
                    units = emptyList()
                )
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                _messages.send(t.userMessage("that title"))
                return@launch
            }
            openMediaId.value = mediaId

            // The screen is already animating in; enrich it from whatever addon can answer.
            // The detail screen refreshes the same title on open, and both go through one
            // shared lookup, so neither pays for the other's request.
            val bundle = runCatching { container.content.detailsWithUnits(ref).getOrThrow() }
                .getOrNull() ?: return@launch
            runCatching {
                container.library.savePreview(
                    sourceId = ref.sourceId,
                    sourceType = source.type,
                    details = bundle.details,
                    units = bundle.units
                )
            }
        }
    }

    fun clearOpen() {
        openMediaId.value = null
    }

    fun selectSource(sourceId: String?) {
        _state.update { it.copy(sourceFilter = sourceId) }
    }

    fun selectFormat(format: String?) {
        _state.update { it.copy(formatFilter = format) }
    }

    fun selectGenre(genre: String?) {
        _state.update { it.copy(genreFilter = genre) }
    }

    fun selectYear(year: Int?) {
        _state.update { it.copy(yearFilter = year) }
    }

    fun selectAuthor(author: String?) {
        _state.update { it.copy(authorFilter = author) }
    }

    fun selectSort(sort: CategorySort) {
        _state.update { it.copy(sort = sort) }
    }

    fun clearFilters() {
        _state.update {
            it.copy(
                sourceFilter = null,
                formatFilter = null,
                genreFilter = null,
                yearFilter = null,
                authorFilter = null
            )
        }
    }

    fun openFilters() {
        _state.update { it.copy(filtersOpen = true) }
        prepareFilters()
    }

    fun closeFilters() {
        _state.update { it.copy(filtersOpen = false) }
    }

    /**
     * Compares the providers that offer the same title and promotes the one holding the
     * most chapters or episodes. The grid's own order does not change: only the leading
     * provider, and therefore the card's source label, moves once a real count arrives.
     * Groups are looked up in small batches and bounded in number, because each group
     * costs one chapter-list request per provider.
     */
    private fun rankDuplicates(items: List<ContentItem>, search: Boolean = false) {
        val targets = items.filter { it.sources.size > 1 }.take(MAX_RANKED_TITLES)
        if (search) searchRankJob?.cancel() else feedRankJob?.cancel()
        if (targets.isEmpty()) return
        val job = viewModelScope.launch {
            targets.chunked(RANK_BATCH).forEach { chunk ->
                val ranked = try {
                    container.content.rankByUnits(chunk, limit = chunk.size)
                } catch (t: Throwable) {
                    if (t is CancellationException) throw t
                    return@forEach
                }
                val winners = chunk.mapIndexedNotNull { index, item ->
                    val best = ranked.getOrNull(index)?.sources?.firstOrNull()
                        ?: return@mapIndexedNotNull null
                    item.identityKey to refId(best)
                }.toMap()
                if (winners.isEmpty()) return@forEach
                _state.update { state ->
                    state.copy(bestSource = state.bestSource + winners)
                }
            }
        }
        if (search) searchRankJob = job else feedRankJob = job
    }

    /**
     * Details are only fetched when the user actually opens the filters, so simply
     * browsing a category never turns into one metadata request per card. Results are
     * published batch by batch: the sheet fills in as real metadata arrives instead of
     * showing one spinner until the slowest provider answers.
     */
    private fun prepareFilters() {
        val current = _state.value
        if (current.feed == null) return
        val missing = current.allItems.filter { refId(it.primary) !in current.enrichment }
        if (missing.isEmpty()) return
        if (enrichJob?.isActive == true) return
        _state.update { it.copy(enriching = true) }
        enrichJob = viewModelScope.launch {
            try {
                missing.chunked(ENRICH_BATCH).forEach { chunk ->
                    val values = container.content.enrich(chunk, limit = chunk.size)
                    _state.update { state ->
                        state.copy(enrichment = state.enrichment + values)
                    }
                }
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                _messages.send(t.userMessage("filter metadata"))
            } finally {
                _state.update { it.copy(enriching = false) }
            }
        }
    }

    private companion object {
        /** Small enough that the first facets appear in about a second. */
        const val ENRICH_BATCH = 8

        /** Duplicate groups compared per pass, so the first screenful is covered. */
        const val MAX_RANKED_TITLES = 16

        /** One batch per publish, so the card labels update as answers land. */
        const val RANK_BATCH = 8
    }
}
