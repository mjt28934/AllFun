package app.allfun.data.source

/**
 * Remembers a chapter's page URLs for a short while.
 *
 * Asking a provider for a chapter's page list is a full site request plus a scrape, and
 * it is the slowest part of opening a chapter. Komikku keeps that list in a cache
 * (`ChapterCache`) so going back to a chapter, or coming back from the next one, skips
 * the provider entirely. Before this, AllFun fetched the list again every single time.
 *
 * The list is treated as stable for [ttlMs]. A provider that republishes a chapter is
 * usually discovered through the chapter list, which refreshes the rows; the page cache
 * only has to survive the moment-to-moment paging a reader does.
 *
 * Memory is bounded on purpose. A reader can touch a whole series, and an unbounded map
 * keyed by chapter would hold every list until the process died. The least recently used
 * entry is dropped once [maxEntries] is reached. Failures are never stored: an empty list
 * means the provider had nothing, and caching that would make the next attempt fail
 * without asking again.
 *
 * @param clock injected so expiry is testable without waiting.
 */
internal class PageListCache(
    private val ttlMs: Long = DEFAULT_TTL_MS,
    private val maxEntries: Int = DEFAULT_MAX_ENTRIES,
    private val clock: () -> Long = System::currentTimeMillis
) {

    private class Entry(val pages: List<String>, val at: Long)

    /**
     * Access-ordered so [entries] doubles as an LRU list: reading an entry moves it to the
     * end, which is why a chapter the reader keeps returning to is the last one dropped.
     * Guarded by its own lock; the cache is read from several coroutines at once.
     */
    private val entries = object : LinkedHashMap<String, Entry>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Entry>): Boolean =
            size > maxEntries
    }

    private val lock = Any()

    /** The cached page list, or null when absent or older than the TTL. */
    fun get(key: String): List<String>? = synchronized(lock) {
        val entry = entries[key] ?: return null
        if (clock() - entry.at > ttlMs) {
            entries.remove(key)
            return null
        }
        entry.pages
    }

    /** Drops one chapter's entry. */
    fun remove(key: String) {
        synchronized(lock) { entries.remove(key) }
    }

    /** Stores a non-empty list. An empty result is deliberately not cached. */
    fun put(key: String, pages: List<String>) {
        if (pages.isEmpty()) return
        synchronized(lock) { entries[key] = Entry(pages, clock()) }
    }

    /** Drops every chapter of one source, e.g. after the source itself is removed. */
    fun invalidateSource(sourceId: String) {
        synchronized(lock) {
            entries.keys.removeAll { it.startsWith("$sourceId|") }
        }
    }

    fun clear() {
        synchronized(lock) { entries.clear() }
    }

    /** Entry count, for the capacity test. */
    internal fun size(): Int = synchronized(lock) { entries.size }

    private companion object {
        /** Long enough to cover paging back and forth, short enough to notice a fix. */
        const val DEFAULT_TTL_MS = 15 * 60_000L

        /** Roughly a long volume; far past what a reading session needs. */
        const val DEFAULT_MAX_ENTRIES = 64
    }
}
