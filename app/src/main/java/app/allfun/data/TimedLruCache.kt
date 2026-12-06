package app.allfun.data

/**
 * An in-memory cache that expires entries after [ttlMs] and holds at most [maxEntries].
 *
 * The app's request caches used to be plain `ConcurrentHashMap`s keyed by query or title.
 * A TTL was checked on read, but nothing ever swept it: an entry was only replaced when the
 * exact same key was asked for again. `detailsCache` holds a full chapter list per title,
 * so browsing a large catalogue pinned every one of them until the process died.
 *
 * This is the same shape as `PageListCache`, generalised so the content and source caches
 * share it instead of each growing its own copy: access-ordered `LinkedHashMap` (which
 * doubles as the LRU list), guarded by its own lock because callers are coroutines on
 * several threads.
 *
 * Expiry is lazy on purpose — a sweep would need its own clock tick, and the read path is
 * the only place a stale value could be observed.
 *
 * @param clock injected so expiry and ordering are testable without waiting.
 */
internal class TimedLruCache<K : Any, V : Any>(
    private val ttlMs: Long,
    private val maxEntries: Int,
    private val clock: () -> Long = System::currentTimeMillis
) {

    private class Entry<V>(val value: V, val at: Long)

    private val entries = object : LinkedHashMap<K, Entry<V>>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<K, Entry<V>>): Boolean =
            size > maxEntries
    }

    private val lock = Any()

    /** The cached value, or null when absent or older than the TTL. */
    fun get(key: K): V? = synchronized(lock) {
        val entry = entries[key] ?: return null
        if (clock() - entry.at > ttlMs) {
            entries.remove(key)
            return null
        }
        entry.value
    }

    fun put(key: K, value: V) {
        synchronized(lock) { entries[key] = Entry(value, clock()) }
    }

    fun remove(key: K) {
        synchronized(lock) { entries.remove(key) }
    }

    /** Drops every entry whose key matches [predicate]. */
    fun removeIf(predicate: (K) -> Boolean) {
        synchronized(lock) { entries.keys.removeAll(predicate) }
    }

    fun clear() {
        synchronized(lock) { entries.clear() }
    }

    /** Entry count, for the capacity test. */
    internal fun size(): Int = synchronized(lock) { entries.size }
}
