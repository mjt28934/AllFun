package app.allfun.data.content

import app.allfun.data.TimedLruCache
import app.allfun.data.db.SourceDao
import app.allfun.data.db.SourceEntity
import app.allfun.data.model.Catalog
import app.allfun.data.model.MediaDetails
import app.allfun.data.model.MediaStub
import app.allfun.data.model.SourceType
import app.allfun.data.net.userMessage
import app.allfun.data.settings.SettingsStore
import app.allfun.data.source.MediaSource
import app.allfun.data.source.SourceHub
import app.allfun.data.source.StremioSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Aggregates every enabled source into the three entertainment categories.
 *
 * Design rules:
 *  - A provider is never a destination. Results are always merged into a category.
 *  - Only responses a provider actually returned become content; there is no fallback
 *    catalogue and no placeholder data.
 *  - One source failing cannot blank a category: every request has its own timeout and
 *    its failure is recorded as a [ProviderStatus] while other sources keep rendering.
 *  - Requests are cached in memory with a short TTL so switching tabs does not re-hit
 *    every provider, and pagination fetches more from the same providers.
 */
class ContentRepository(
    private val sourceHub: SourceHub,
    private val sourceDao: SourceDao,
    private val settings: SettingsStore
) {

    private val feedCache = TimedLruCache<ContentCategory, CategoryFeed>(FEED_TTL_MS, MAX_FEED_ENTRIES)
    private val searchCache = TimedLruCache<String, SearchResponse>(SEARCH_TTL_MS, MAX_SEARCH_ENTRIES)
    private val detailsCache = TimedLruCache<String, MediaDetails>(DETAILS_TTL_MS, MAX_DETAILS_ENTRIES)

    private val partialFeeds = MutableStateFlow<Map<ContentCategory, CategoryFeed>>(emptyMap())

    /** One build per category at a time, so an older feed cannot overwrite a newer one. */
    private val feedLocks = ConcurrentHashMap<ContentCategory, Mutex>()

    /** One search per query at a time, so two screens do not fetch every provider twice. */
    private val searchLocks = ConcurrentHashMap<String, Mutex>()

    /**
     * A category feed that is still being assembled. Installing one extension can expose
     * dozens of Tachiyomi sources, so a feed must render as responses arrive instead of
     * waiting for the slowest provider. Each emission contains only real results already
     * returned by a provider.
     */
    val feedProgress: StateFlow<Map<ContentCategory, CategoryFeed>> = partialFeeds.asStateFlow()

    private data class SourceResult(
        val status: ProviderStatus,
        val lanes: Map<ContentLane, List<ContentItem>>,
        /** True when this provider says its first catalogue has another page. */
        val hasMore: Boolean = false
    )

    private enum class ContentLane { POPULAR, TRENDING, LATEST, RECENT, OTHER }

    suspend fun enabledSources(category: ContentCategory): List<SourceEntity> =
        sourceDao.all().filter {
            it.enabled &&
                it.type == category.sourceType &&
                !sourceHub.isStreamProviderOnly(it)
        }

    /** Every enabled source, for screens that need a count before a search has run. */
    suspend fun enabledSources(): List<SourceEntity> =
        sourceDao.all().filter { it.enabled && !sourceHub.isStreamProviderOnly(it) }

    /**
     * Builds the category feed from every enabled source. [force] bypasses the cache and
     * is used by the explicit refresh control.
     */
    suspend fun categoryFeed(
        category: ContentCategory,
        force: Boolean = false
    ): CategoryFeed {
        val lock = feedLocks.computeIfAbsent(category) { Mutex() }
        return lock.withLock {
            val cached = feedCache.get(category)
            if (!force && cached != null) return@withLock cached
            val feed = buildFeed(category)
            feedCache.put(category, feed)
            feed
        }
    }

    /** Drops cached feeds and searches after a source is installed, removed or toggled. */
    fun invalidateSourceCaches() {
        feedCache.clear()
        searchCache.clear()
    }

    private suspend fun buildFeed(category: ContentCategory): CategoryFeed {
        val entities = enabledSources(category)
        val infos = entities.map { ContentSourceInfo(it.id, it.name, it.type) }
        if (entities.isEmpty()) {
            return CategoryFeed(category, emptyList(), emptyList(), emptyList(), infos, false)
        }

        partialFeeds.update { it - category }

        val limiter = Semaphore(MAX_PARALLEL_SOURCES)
        val results = CopyOnWriteArrayList<SourceResult>()
        // Each arriving source is merged into one growing structure instead of re-merging
        // every earlier result again. With one pinned-source extension exposing dozens of
        // sources, the old code rebuilt the whole lane map once per answer.
        val accumulator = FeedAccumulator()
        // An unreachable provider must not hold the category hostage. Whatever answered
        // inside the budget is shown; the rest is reported as a timed-out provider.
        withTimeoutOrNull(FEED_BUDGET_MS) {
            withContext(Dispatchers.IO) {
                coroutineScope {
                    balancedOrder(entities).map { entity ->
                        async {
                            val result = limiter.withPermit { fetchSource(entity, category) }
                            results += result
                            // Publishing under the same lock the merge takes keeps partial
                            // feeds in arrival order: an earlier snapshot can never be
                            // written over a later one and briefly hide items.
                            synchronized(accumulator) {
                                accumulator.add(result)
                                val partial = accumulator.snapshot(category, infos)
                                partialFeeds.update { current -> current + (category to partial) }
                            }
                        }
                    }.awaitAll()
                }
            }
        }

        val missing = entities
            .filter { entity -> results.none { it.status.sourceId == entity.id } }
            .map { entity ->
                SourceResult(
                    ProviderStatus(
                        sourceId = entity.id,
                        sourceName = entity.name,
                        type = entity.type,
                        available = false,
                        message = "No answer within ${FEED_BUDGET_MS / 1000} seconds."
                    ),
                    emptyMap()
                )
            }
        val feed = synchronized(accumulator) {
            missing.forEach { accumulator.add(it) }
            accumulator.snapshot(category, infos)
        }
        partialFeeds.update { it + (category to feed) }
        return feed
    }

    /**
     * Merges source answers into lanes as they arrive.
     *
     * Providers are shown round-robin, so one extension's catalogue cannot fill the top of
     * a shelf; each arriving source is threaded into every lane at a round-robin position.
     * That keeps the visible order stable while a feed fills in, and the final feed is the
     * last snapshot plus the timed-out placeholders, so rows do not reshuffle when loading
     * ends. The position is exact until more sources join, which is why an item that is
     * already placed is merged in place rather than moved.
     *
     * Building a feed for the screen still costs one pass over the merged items; what this
     * saves is the old per-answer re-merge, which re-sorted every provider so far and
     * re-ran `distinctBy` over every title's sources each time an answer landed. With one
     * pinned-source extension exposing dozens of sources, that repeated work grew with the
     * square of the answer count.
     */
    private inner class FeedAccumulator {
        private val order = ArrayList<SourceResult>()
        private val keys = LinkedHashMap<ContentLane, ArrayList<String>>()
        private val merged = LinkedHashMap<ContentLane, LinkedHashMap<String, ContentItem>>()

        init {
            ContentLane.entries.forEach { lane ->
                keys[lane] = ArrayList()
                merged[lane] = LinkedHashMap()
            }
        }

        fun add(result: SourceResult) {
            // Available providers first, then by name: the same order the shelves settled
            // on before, so a provider that timed out does not float above a working one.
            val slot = order.indexOfFirst {
                when {
                    it.status.available != result.status.available -> !it.status.available
                    else -> it.status.sourceName.lowercase() > result.status.sourceName.lowercase()
                }
            }.let { if (it < 0) order.size else it }
            order.add(slot, result)
            val providers = order.size

            ContentLane.entries.forEach { lane ->
                val laneKeys = keys.getValue(lane)
                val laneItems = merged.getValue(lane)
                result.lanes[lane]?.forEachIndexed { index, item ->
                    val key = itemKey(item)
                    val existing = laneItems[key]
                    if (existing != null) {
                        // A title another provider already showed: merge both providers
                        // into it in place, never moving it.
                        laneItems[key] = existing.copy(sources = mergeSources(existing, item))
                    } else {
                        val position = (providers * index + slot).coerceAtMost(laneKeys.size)
                        laneKeys.add(position, key)
                        laneItems[key] = item
                    }
                }
            }
        }

        fun snapshot(category: ContentCategory, infos: List<ContentSourceInfo>): CategoryFeed {
            val shelves = ContentLane.entries.mapNotNull { lane ->
                val laneKeys = keys.getValue(lane)
                val laneItems = merged.getValue(lane)
                val items = laneKeys.mapNotNull { laneItems[it] }
                if (items.isEmpty()) null
                else ContentShelf(
                    id = "${category.name}:${lane.name}",
                    title = shelfTitle(category, lane),
                    items = items
                )
            }

            val all = LinkedHashMap<String, ContentItem>()
            shelves.forEach { shelf -> shelf.items.forEach { mergeInto(all, it) } }

            val fetched = order.toList()
            // The button follows the providers that actually page, so a single-page
            // catalogue no longer offers a "load more" that can only repeat itself. A
            // source that has not been taught to page reports `hasMore` for any non-empty
            // page, which is exactly the old behaviour, so nothing loses the button.
            val canPage = fetched.any { it.hasMore }
            return CategoryFeed(
                category = category,
                shelves = shelves,
                items = all.values.toList(),
                statuses = fetched.map { it.status },
                sources = infos,
                canLoadMore = canPage
            )
        }
    }

    private suspend fun fetchSource(
        entity: SourceEntity,
        category: ContentCategory
    ): SourceResult {
        if (!sourceHub.isAvailable(entity)) {
            return SourceResult(
                ProviderStatus(
                    sourceId = entity.id,
                    sourceName = entity.name,
                    type = entity.type,
                    available = false,
                    message = "Extension files are missing. Reinstall it in Settings → Extensions."
                ),
                emptyMap()
            )
        }
        val source = runCatching { sourceHub.instance(entity) }.getOrNull()
            ?: return SourceResult(
                ProviderStatus(
                    sourceId = entity.id,
                    sourceName = entity.name,
                    type = entity.type,
                    available = false,
                    message = "This source could not be loaded."
                ),
                emptyMap()
            )

        val catalogs = if (source.supportsCatalogs) {
            runCatching { source.catalogs() }.getOrDefault(emptyList())
        } else {
            emptyList()
        }

        // Imported books/videos have no catalogue: their local rows are the catalogue.
        if (catalogs.isEmpty()) {
            val localPage = runCatching {
                timed { source.browsePage(null, 0) }
            }.getOrElse { error ->
                return SourceResult(
                    ProviderStatus(
                        sourceId = entity.id,
                        sourceName = entity.name,
                        type = entity.type,
                        available = false,
                        message = error.userMessage("this source"),
                        diagnostics = error.toString()
                    ),
                    emptyMap()
                )
            }
            val items = localPage.items
            val laneItems = items.map { stub -> stubToItem(entity, category, null, stub) }
            val lanes = if (laneItems.isEmpty()) emptyMap() else mapOf(ContentLane.OTHER to laneItems)
            return SourceResult(
                ProviderStatus(
                    sourceId = entity.id,
                    sourceName = entity.name,
                    type = entity.type,
                    available = true,
                    itemCount = laneItems.size,
                    // A source with no catalogue (imported books, local video) has nothing
                    // until the user imports something. That is an empty shelf, not a fault.
                    message = null
                ),
                lanes,
                hasMore = localPage.hasMore
            )
        }

        val selected = catalogs.sortedBy(::catalogPriority).take(MAX_CATALOGS_PER_SOURCE)
        var successes = 0
        var lastError: String? = null
        val lanes = LinkedHashMap<ContentLane, MutableList<ContentItem>>()
        var count = 0
        // Only the catalogue load-more actually asks for is worth reporting: loadMore
        // requests the same one this picks, so another lane's answer would be wrong.
        var hasMore = false
        for ((index, catalog) in selected.withIndex()) {
            val result = runCatching {
                timed { source.browsePage(catalog.id, 0) }
            }
            result.onSuccess { page ->
                successes++
                val lane = laneFor(category, catalog)
                val bucket = lanes.getOrPut(lane) { mutableListOf() }
                page.items.forEach { stub ->
                    bucket += stubToItem(entity, category, catalog, stub)
                }
                if (index == 0) hasMore = page.hasMore
                count += page.items.size
            }.onFailure { error ->
                if (error is kotlinx.coroutines.CancellationException) throw error
                lastError = error.userMessage("this catalogue")
            }
            // A provider whose first catalogue is empty for this category rarely has
            // anything in its secondary feeds, and those feeds are the expensive ones
            // (MangaDex's latest feed pages through 100 chapters). Skip the remaining
            // catalogues instead of spending the whole feed budget on empty languages.
            if (count == 0 && selected.size > 1) break
        }

        return SourceResult(
            ProviderStatus(
                sourceId = entity.id,
                sourceName = entity.name,
                type = entity.type,
                available = successes > 0,
                itemCount = count,
                message = when {
                    successes == 0 && lastError != null -> lastError
                    count == 0 -> "Its catalogues are empty right now."
                    else -> null
                }
            ),
            lanes.mapValues { (_, value) -> value.toList() },
            hasMore = hasMore
        )
    }

    /**
     * Fetches one more page from each provider's primary catalogue. Returns only real
     * responses; providers that fail are reported and do not stop the others.
     */
    suspend fun loadMore(category: ContentCategory, page: Int): ContentPage {
        if (page <= 0) return ContentPage(emptyList(), emptyList(), false)
        val entities = enabledSources(category)
        val statuses = java.util.Collections.synchronizedList(mutableListOf<ProviderStatus>())
        val items = LinkedHashMap<String, ContentItem>()
        // A provider's own answer for this page, so the button is not kept alive by a
        // provider that ignores the page number and repeats rows forever.
        val morePerProvider = java.util.Collections.synchronizedMap(mutableMapOf<String, Boolean>())

        withContext(Dispatchers.IO) {
            coroutineScope {
                entities.map { entity ->
                    async {
                        if (!sourceHub.isAvailable(entity)) {
                            statuses += ProviderStatus(
                                entity.id, entity.name, entity.type, false,
                                message = "Extension files are missing."
                            )
                            return@async
                        }
                        val source = runCatching { sourceHub.instance(entity) }.getOrNull()
                            ?: return@async
                        if (!source.supportsCatalogs) return@async
                        val catalog = runCatching { timed { source.catalogs() } }
                            .getOrElse { error ->
                                if (error is kotlinx.coroutines.CancellationException) throw error
                                statuses += ProviderStatus(
                                    entity.id, entity.name, entity.type, false,
                                    message = error.userMessage("this source"),
                                    diagnostics = error.toString()
                                )
                                return@async
                            }
                            .sortedBy(::catalogPriority)
                            .firstOrNull() ?: return@async
                        val result = runCatching {
                            timed { source.browsePage(catalog.id, page) }
                        }
                        result.onSuccess { catalogPage ->
                            catalogPage.items.forEach { stub ->
                                mergeInto(
                                    items,
                                    stubToItem(entity, category, catalog, stub)
                                )
                            }
                            morePerProvider[entity.id] = catalogPage.hasMore
                            statuses += ProviderStatus(
                                entity.id, entity.name, entity.type, true, catalogPage.items.size
                            )
                        }.onFailure { error ->
                            if (error is kotlinx.coroutines.CancellationException) throw error
                            statuses += ProviderStatus(
                                entity.id, entity.name, entity.type, false,
                                message = error.userMessage("more results"),
                                diagnostics = error.toString()
                            )
                        }
                    }
                }.awaitAll()
            }
        }

        return ContentPage(
            items = items.values.toList(),
            statuses = statuses,
            // "More" is the providers' answer, not "any row arrived": a provider that
            // ignores the page number returns the same full page forever, and the old
            // rule kept the button live while re-fetching rows the list already had. A
            // provider that failed simply does not vote; the screen hides the button once
            // a page adds nothing, so a whole page of failures is an honest stop rather
            // than an endless retry.
            hasMore = morePerProvider.values.any { it }        )
    }

    /**
     * Unified search. When [category] is null every compatible installed source is
     * searched and results are grouped by category. Each group is deduplicated and
     * keeps every provider that returned the title.
     */
    suspend fun search(query: String, category: ContentCategory? = null): SearchResponse {
        val trimmed = query.trim()
        if (trimmed.isBlank()) return SearchResponse(trimmed, emptyMap(), emptyList())

        val cacheKey = "${category?.name ?: "ALL"}|${titleKey(trimmed)}"
        val lock = searchLocks.computeIfAbsent(cacheKey) { Mutex() }
        return lock.withLock {
            val cached = searchCache.get(cacheKey)
            if (cached != null) return@withLock cached

            val categories = category?.let { listOf(it) } ?: ContentCategory.entries

            // Categories used to be searched one after another, each with its own budget, so a
            // dead provider in Movies could hold Books back for the whole 30 s and a global
            // search could take ninety. They now run together; the slowest sets the deadline.
            val perCategory = coroutineScope {
                categories.map { target ->
                    async(Dispatchers.IO) { searchCategory(target, trimmed) }
                }.awaitAll()
            }

            val grouped = LinkedHashMap<ContentCategory, List<ContentItem>>()
            perCategory.forEach { result -> grouped[result.category] = result.items }

            val response = SearchResponse(trimmed, grouped, perCategory.flatMap { it.statuses })
            searchCache.put(cacheKey, response)
            response
        }
    }

    /** One category's search: every compatible source, merged and deduplicated. */
    private suspend fun searchCategory(
        category: ContentCategory,
        query: String
    ): CategorySearch {
        val entities = enabledSources(category)
        if (entities.isEmpty()) return CategorySearch(category, emptyList(), emptyList())
        val limiter = Semaphore(MAX_PARALLEL_SOURCES)
        val perSource = java.util.Collections.synchronizedList(
            mutableListOf<Pair<ProviderStatus, List<ContentItem>>>()
        )
        withTimeoutOrNull(SEARCH_BUDGET_MS) {
            withContext(Dispatchers.IO) {
                coroutineScope {
                    balancedOrder(entities).map { entity ->
                        async {
                            val result = limiter.withPermit {
                                searchSource(entity, category, query)
                            }
                            perSource += result
                        }
                    }.awaitAll()
                }
            }
        }
        perSource += entities
            .filter { entity -> perSource.none { it.first.sourceId == entity.id } }
            .map { entity ->
                ProviderStatus(
                    entity.id, entity.name, entity.type, false,
                    message = "No answer within ${SEARCH_BUDGET_MS / 1000} seconds."
                ) to emptyList()
            }
        val results = perSource.toList()
        val merged = LinkedHashMap<String, ContentItem>()
        val max = results.maxOfOrNull { it.second.size } ?: 0
        for (index in 0 until max) {
            for ((_, items) in results) {
                items.getOrNull(index)?.let { mergeInto(merged, it) }
            }
        }
        return CategorySearch(category, merged.values.toList(), results.map { it.first })
    }

    private data class CategorySearch(
        val category: ContentCategory,
        val items: List<ContentItem>,
        val statuses: List<ProviderStatus>
    )

    private suspend fun searchSource(
        entity: SourceEntity,
        category: ContentCategory,
        query: String
    ): Pair<ProviderStatus, List<ContentItem>> {
        if (!sourceHub.isAvailable(entity)) {
            return ProviderStatus(
                entity.id, entity.name, entity.type, false,
                message = "Extension files are missing."
            ) to emptyList()
        }
        val source = runCatching { sourceHub.instance(entity) }.getOrNull()
            ?: return ProviderStatus(
                entity.id, entity.name, entity.type, false,
                message = "This source could not be loaded."
            ) to emptyList()
        if (!source.supportsSearch) {
            return ProviderStatus(
                entity.id, entity.name, entity.type, true,
                message = "Does not support search."
            ) to emptyList()
        }
        return runCatching {
            timed { source.search(query, 0) }
        }.fold(
            onSuccess = { stubs ->
                ProviderStatus(
                    entity.id, entity.name, entity.type, true, stubs.size
                ) to stubs.map { stub -> stubToItem(entity, category, null, stub) }
            },
            onFailure = { error ->
                if (error is kotlinx.coroutines.CancellationException) throw error
                ProviderStatus(
                    entity.id, entity.name, entity.type, false,
                    message = error.userMessage("search"),
                    diagnostics = error.toString()
                ) to emptyList()
            }
        )
    }

    /**
     * Loads details for filters. Only called when the user opens the filter sheet, so a
     * category never pays this network cost just to render.
     */
    suspend fun enrich(items: List<ContentItem>, limit: Int = ENRICH_LIMIT): Map<String, MediaDetails?> {
        val limiter = Semaphore(MAX_PARALLEL_DETAILS)
        val targets = items.take(limit)
        return withContext(Dispatchers.IO) {
            coroutineScope {
                targets.map { item ->
                    async {
                        val ref = item.primary
                        val details = limiter.withPermit {
                            detailsFor(ref).getOrNull()
                        }
                        refId(ref) to details
                    }
                }.awaitAll().toMap()
            }
        }
    }

    /**
     * Real chapter/episode counts for [refs], keyed by [refId]. A provider that fails or
     * reports no count is left out, so callers can tell "fewer chapters" apart from "did
     * not answer" instead of treating silence as zero.
     */
    suspend fun unitCounts(refs: List<ContentSourceRef>): Map<String, Int> {
        val unique = refs.distinctBy { refId(it) }
        if (unique.isEmpty()) return emptyMap()
        val limiter = Semaphore(MAX_PARALLEL_DETAILS)
        val counts = withContext(Dispatchers.IO) {
            coroutineScope {
                unique.map { ref ->
                    async {
                        val bundle = limiter.withPermit { detailsWithUnits(ref).getOrNull() }
                        val count = bundle?.let { entry ->
                            entry.details.totalUnits ?: entry.units.size.takeIf { it > 0 }
                        }
                        refId(ref) to count
                    }
                }.awaitAll()
            }
        }
        return counts.mapNotNull { (id, count) -> count?.let { id to it } }.toMap()
    }

    /**
     * Promotes the provider holding the most units for titles offered by more than one
     * source. Only duplicate groups are looked up, up to [limit] groups and
     * [MAX_RANK_LOOKUPS] distinct providers, so a browse grid does not turn into one
     * chapter request per card. Each lookup goes through the same bounded details cache
     * the detail screen uses, so opening the winning title afterwards is free.
     */
    suspend fun rankByUnits(
        items: List<ContentItem>,
        limit: Int = RANK_LIMIT
    ): List<ContentItem> {
        if (items.isEmpty()) return items
        val refs = LinkedHashMap<String, ContentSourceRef>()
        val selected = ArrayList<Int>()
        items.forEachIndexed { index, item ->
            if (selected.size >= limit) return@forEachIndexed
            if (item.sources.size < 2) return@forEachIndexed
            val fresh = item.sources.count { refId(it) !in refs }
            if (refs.size + fresh > MAX_RANK_LOOKUPS) return@forEachIndexed
            item.sources.forEach { ref -> refs.putIfAbsent(refId(ref), ref) }
            selected += index
        }
        if (selected.isEmpty()) return items
        val counts = unitCounts(refs.values.toList())
        if (counts.isEmpty()) return items
        return items.mapIndexed { index, item ->
            if (index in selected) item.withMostUnits(counts) else item
        }
    }

    /** Details for one provider key, cached briefly so filters/selectors can reuse them. */
    suspend fun detailsFor(ref: ContentSourceRef): Result<MediaDetails> {
        val cacheKey = refId(ref)
        val cached = detailsCache.get(cacheKey)
        if (cached != null) return Result.success(cached)
        return runCatchingCancellable {
            sourceHub.detailsWithUnits(ref.sourceId, ref.key)?.details
                ?: error("No installed add-on provides details for this title.")
        }.onSuccess { details ->
            detailsCache.put(cacheKey, details)
        }
    }

    /**
     * Details plus the chapter/episode list. Opening a title uses this so the metadata
     * fan-out runs once instead of fetching the same `meta` response twice.
     */
    suspend fun detailsWithUnits(
        ref: ContentSourceRef,
        force: Boolean = false
    ): Result<SourceHub.DetailsBundle> =
        runCatchingCancellable {
            sourceHub.detailsWithUnits(ref.sourceId, ref.key, force)
                ?: error("No installed add-on provides details for this title.")
        }.onSuccess { bundle ->
            detailsCache.put(refId(ref), bundle.details)
        }

    /**
     * Confirms which other installed sources can serve [title]. A source is only marked
     * available after its own search returned an exact title match, so the UI never
     * auto-selects an unconfirmed provider.
     */
    suspend fun alternateSources(
        title: String,
        category: ContentCategory,
        primary: ContentSourceRef,
        primaryStatus: String?
    ): List<SourceOption> {
        val preferred = settings.current().preferredSources[preferenceKey(category, title)]
        val entities = enabledSources(category)
        val limiter = Semaphore(MAX_PARALLEL_DETAILS)
        val options = CopyOnWriteArrayList<SourceOption>()
        options += SourceOption(
            sourceId = primary.sourceId,
            sourceName = primary.sourceName,
            key = primary.key,
            category = category,
            isPrimary = true,
            isPreferred = preferred == primary.sourceId,
            available = true,
            statusLabel = primaryStatus
        )
        // Confirmation searches every other source, so it needs the same deadline as
        // unified search: a source that never answers is reported, not awaited forever.
        withTimeoutOrNull(SEARCH_BUDGET_MS) {
            withContext(Dispatchers.IO) {
                coroutineScope {
                    entities.filter { it.id != primary.sourceId }.map { entity ->
                        async {
                            options += limiter.withPermit {
                                confirmSource(entity, category, title, preferred)
                            }
                        }
                    }.awaitAll()
                }
            }
        }
        entities
            .filter { entity -> options.none { it.sourceId == entity.id } }
            .forEach { entity ->
                options += SourceOption(
                    sourceId = entity.id,
                    sourceName = entity.name,
                    key = null,
                    category = category,
                    isPrimary = false,
                    isPreferred = preferred == entity.id,
                    available = false,
                    statusLabel = null,
                    message = "No answer within ${SEARCH_BUDGET_MS / 1000} seconds."
                )
            }
        return options.sortedWith(
            compareByDescending<SourceOption> { it.isPrimary }
                .thenByDescending { it.isPreferred }
                .thenByDescending { it.available }
                .thenBy { it.sourceName.lowercase() }
        )
    }

    /**
     * Movie and show detail pages list stream providers, not catalogues. A Stremio
     * catalogue addon only supplied the cover; the playable providers are the addons that
     * declare `stream` for this id. Catalogue-only addons are therefore excluded instead
     * of being offered as if they could play anything.
     *
     * Options carry no key: selecting one records a playback preference and never
     * replaces the title's metadata source.
     */
    suspend fun streamSources(
        key: String,
        category: ContentCategory,
        title: String
    ): List<SourceOption> {
        val preferred = settings.current().preferredSources[preferenceKey(category, title)]
        val type = key.substringBefore('|', "movie")
        val streamId = key.substringAfter('|', key)
        return sourceDao.all()
            .filter { it.enabled && it.type == SourceType.VIDEO }
            .mapNotNull { entity ->
                val source = runCatching { sourceHub.instance(entity) }.getOrNull()
                    ?: return@mapNotNull null
                if (source !is StremioSource) return@mapNotNull null
                if (!source.supportsStreams || !source.acceptsStream(type, streamId)) {
                    return@mapNotNull null
                }
                SourceOption(
                    sourceId = entity.id,
                    sourceName = entity.name,
                    key = null,
                    category = category,
                    isPrimary = false,
                    isPreferred = preferred == entity.id,
                    available = true,
                    statusLabel = "Streams this title"
                )
            }
            .sortedWith(
                compareByDescending<SourceOption> { it.isPreferred }
                    .thenBy { it.sourceName.lowercase() }
            )
    }

    /** The addon the viewer chose for this title's playback, if any. */
    suspend fun preferredSourceId(title: String, category: ContentCategory): String? =
        settings.current().preferredSources[preferenceKey(category, title)]

    private suspend fun confirmSource(
        entity: SourceEntity,
        category: ContentCategory,
        title: String,
        preferred: String?
    ): SourceOption {
        fun unavailable(message: String) = SourceOption(
            sourceId = entity.id,
            sourceName = entity.name,
            key = null,
            category = category,
            isPrimary = false,
            isPreferred = preferred == entity.id,
            available = false,
            statusLabel = null,
            message = message
        )

        if (!sourceHub.isAvailable(entity)) {
            return unavailable("Extension files are missing. Reinstall it in Settings → Extensions.")
        }
        val source = runCatching { sourceHub.instance(entity) }.getOrNull()
            ?: return unavailable("This source could not be loaded.")
        if (!source.supportsSearch) {
            return unavailable("Search is not supported by this source.")
        }
        val stubs = runCatching {
            timed { source.search(title, 0) }
        }.getOrElse { error ->
            if (error is kotlinx.coroutines.CancellationException) throw error
            return unavailable(error.userMessage("this source"))
        }
        val wanted = titleKey(title)
        val match = stubs.firstOrNull { titleKey(it.title) == wanted }
            ?: return unavailable("No matching title found.")
        val ref = ContentSourceRef(
            sourceId = entity.id,
            sourceName = entity.name,
            key = match.key,
            type = entity.type
        )
        val details = detailsFor(ref).getOrNull()
        return SourceOption(
            sourceId = entity.id,
            sourceName = entity.name,
            key = match.key,
            category = category,
            isPrimary = false,
            isPreferred = preferred == entity.id,
            available = true,
            statusLabel = statusLabel(category, details) ?: "Matching title",
            message = null
        )
    }

    private fun statusLabel(category: ContentCategory, details: MediaDetails?): String? {
        if (details == null) return null
        val parts = buildList {
            if (category == ContentCategory.MOVIES) {
                details.kind?.label?.let(::add)
            }
            details.year?.let { add(it.toString()) }
            details.status?.takeIf { it.isNotBlank() }?.let(::add)
            details.author?.takeIf { it.isNotBlank() }?.let(::add)
            details.genres.take(2).joinToString(", ").takeIf { it.isNotBlank() }?.let(::add)
            details.totalUnits?.takeIf { it > 0 }?.let { add("$it ${details.unitLabel?.lowercase() ?: "items"}") }
        }
        return parts.joinToString(" · ").takeIf { it.isNotBlank() }
    }

    suspend fun rememberPreferredSource(
        title: String,
        category: ContentCategory,
        sourceId: String
    ) {
        settings.setPreferredSource(preferenceKey(category, title), sourceId)
    }

    private fun preferenceKey(category: ContentCategory, title: String): String =
        "${category.name}|${titleKey(title)}"

    private fun stubToItem(
        entity: SourceEntity,
        category: ContentCategory,
        catalog: Catalog?,
        stub: MediaStub
    ): ContentItem = ContentItem(
        title = stub.title,
        stub = stub,
        category = category,
        sources = listOf(
            ContentSourceRef(
                sourceId = entity.id,
                sourceName = entity.name,
                key = stub.key,
                type = entity.type,
                format = catalogFormat(category, catalog)
            )
        )
    )

    private fun catalogFormat(category: ContentCategory, catalog: Catalog?): String? {
        if (category != ContentCategory.MOVIES || catalog == null) return null
        val token = (catalog.id + " " + catalog.name).lowercase()
        return when {
            token.contains("series") || token.contains("show") || token.contains("tv") -> "Series"
            token.contains("movie") || token.contains("film") -> "Movie"
            else -> null
        }
    }

    private fun laneFor(category: ContentCategory, catalog: Catalog): ContentLane {
        val token = (catalog.id + " " + catalog.name).lowercase()
        return when {
            token.contains("trend") || token.contains("hot") -> ContentLane.TRENDING
            token.contains("latest") || token.contains("update") ||
                token.contains("recent") || token.contains("new") -> ContentLane.LATEST
            token.contains("popular") || token.contains("top") ||
                token.contains("best") -> ContentLane.POPULAR
            else -> ContentLane.OTHER
        }
    }

    private fun catalogPriority(catalog: Catalog): Int {
        val token = (catalog.id + " " + catalog.name).lowercase()
        return when {
            token.contains("popular") || token.contains("top") -> 0
            token.contains("trend") || token.contains("hot") -> 1
            token.contains("latest") || token.contains("update") -> 2
            token.contains("recent") || token.contains("new") -> 3
            else -> 4
        }
    }

    private fun shelfTitle(category: ContentCategory, lane: ContentLane): String =
        when (category) {
            ContentCategory.MOVIES -> when (lane) {
                ContentLane.POPULAR -> "Popular now"
                ContentLane.TRENDING -> "Trending now"
                ContentLane.LATEST -> "Latest releases"
                ContentLane.RECENT -> "Recently updated"
                ContentLane.OTHER -> "More to watch"
            }
            ContentCategory.BOOKS -> when (lane) {
                ContentLane.POPULAR -> "Popular novels"
                ContentLane.TRENDING -> "Trending now"
                ContentLane.LATEST -> "Latest updates"
                ContentLane.RECENT -> "Recently updated"
                ContentLane.OTHER -> "More to read"
            }
            ContentCategory.MANGA -> when (lane) {
                ContentLane.POPULAR -> "Popular"
                ContentLane.TRENDING -> "Trending now"
                ContentLane.LATEST -> "Latest updates"
                ContentLane.RECENT -> "Recently updated"
                ContentLane.OTHER -> "More to discover"
            }
        }

    private fun mergeInto(target: LinkedHashMap<String, ContentItem>, item: ContentItem) {
        val key = itemKey(item)
        val existing = target[key]
        if (existing == null) {
            target[key] = item
            return
        }
        target[key] = existing.copy(sources = mergeSources(existing, item))
    }

    /** The identity a title is merged by: its normalised name, or its provider handle. */
    private fun itemKey(item: ContentItem): String = item.identityKey

    /** Every provider that returned this title, in first-seen order. */
    private fun mergeSources(existing: ContentItem, item: ContentItem): List<ContentSourceRef> =
        (existing.sources + item.sources).distinctBy { ref -> ref.sourceId to ref.key }

    /**
     * Interleaves sources by provider name so one extension exposing dozens of variants
     * (MangaDex ships one source per language) cannot crowd every other provider out of
     * the parallel window or the feed budget.
     */
    private fun balancedOrder(entities: List<SourceEntity>): List<SourceEntity> {
        val groups = LinkedHashMap<String, java.util.ArrayDeque<SourceEntity>>()
        entities.forEach { entity ->
            groups.getOrPut(entity.name.lowercase()) { java.util.ArrayDeque() }.add(entity)
        }
        val ordered = ArrayList<SourceEntity>(entities.size)
        while (groups.values.any { it.isNotEmpty() }) {
            groups.values.forEach { queue -> queue.poll()?.let(ordered::add) }
        }
        return ordered
    }

    /**
     * Runs one provider request with a deadline. The deadline is per request and must not
     * cancel the caller: [kotlinx.coroutines.withTimeout] throws a [kotlinx.coroutines.CancellationException]
     * subclass, which callers correctly rethrow as "the whole feed was cancelled". Using
     * [withTimeoutOrNull] keeps a slow provider a normal, reportable failure instead.
     */
    private suspend fun <T> timed(block: suspend () -> T): T =
        withTimeoutOrNull(REQUEST_TIMEOUT_MS) { block() }
            ?: throw SourceTimeoutException()

    /** Like [runCatching], but a cancelled caller stays cancelled. */
    private inline fun <T> runCatchingCancellable(block: () -> T): Result<T> =
        try {
            Result.success(block())
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (t: Throwable) {
            Result.failure(t)
        }

    private class SourceTimeoutException : Exception(
        "The source took longer than ${REQUEST_TIMEOUT_MS / 1000} seconds to answer."
    )

    private companion object {
        const val FEED_TTL_MS = 3 * 60_000L
        const val SEARCH_TTL_MS = 2 * 60_000L
        const val DETAILS_TTL_MS = 5 * 60_000L
        const val REQUEST_TIMEOUT_MS = 15_000L
        const val FEED_BUDGET_MS = 45_000L
        const val SEARCH_BUDGET_MS = 30_000L
        const val MAX_PARALLEL_SOURCES = 6
        const val MAX_PARALLEL_DETAILS = 4
        const val MAX_CATALOGS_PER_SOURCE = 4
        const val ENRICH_LIMIT = 80

        /** Duplicate groups compared when a grid appears; enough for the first screenful. */
        const val RANK_LIMIT = 12

        /** Chapter-list requests one ranking pass may spend, across all groups. */
        const val MAX_RANK_LOOKUPS = 32

        /** One entry per destination; three here is already more than can be shown. */
        val MAX_FEED_ENTRIES = ContentCategory.entries.size

        /** Distinct queries remembered across a session. Each is a small result list. */
        const val MAX_SEARCH_ENTRIES = 24

        /**
         * Full chapter lists. Bounded well below the search cache because each entry is a
         * whole title's units; this is what used to grow without limit.
         */
        const val MAX_DETAILS_ENTRIES = 32
    }
}
