package app.allfun.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The content and source request caches. Two things matter: a stale answer must not be
 * served after the TTL, and memory must not grow with how much the reader browses — the
 * detail cache used to hold a whole chapter list per title for the process lifetime.
 */
class TimedLruCacheTest {

    private var now = 1_000L
    private fun cache(ttl: Long = 60_000L, max: Int = 3) =
        TimedLruCache<String, String>(ttlMs = ttl, maxEntries = max, clock = { now })

    @Test
    fun `a stored value is returned`() {
        val cache = cache()

        cache.put("k", "v")

        assertEquals("v", cache.get("k"))
    }

    @Test
    fun `an unknown key has no value`() {
        assertNull(cache().get("nope"))
    }

    @Test
    fun `a value expires after the ttl and is dropped`() {
        val cache = cache(ttl = 1_000L)
        cache.put("k", "v")

        now += 1_001L

        assertNull(cache.get("k"))
        assertEquals(0, cache.size())
    }

    @Test
    fun `a value is still served exactly at the ttl`() {
        val cache = cache(ttl = 1_000L)
        cache.put("k", "v")

        now += 1_000L

        assertEquals("v", cache.get("k"))
    }

    @Test
    fun `memory stays bounded and drops the least recently used entry`() {
        val cache = cache(max = 2)
        cache.put("a", "1")
        cache.put("b", "2")
        // Reading "a" makes "b" the least recently used entry.
        assertEquals("1", cache.get("a"))

        cache.put("c", "3")

        assertEquals(2, cache.size())
        assertEquals("1", cache.get("a"))
        assertNull(cache.get("b"))
        assertEquals("3", cache.get("c"))
    }

    @Test
    fun `storing the same key again replaces the value`() {
        val cache = cache()

        cache.put("k", "old")
        cache.put("k", "new")

        assertEquals("new", cache.get("k"))
        assertEquals(1, cache.size())
    }

    @Test
    fun `removing one key leaves the rest alone`() {
        val cache = cache()
        cache.put("a", "1")
        cache.put("b", "2")

        cache.remove("a")

        assertNull(cache.get("a"))
        assertEquals("2", cache.get("b"))
    }

    @Test
    fun `removing by predicate clears only matching keys`() {
        val cache = cache(max = 10)
        cache.put("src|a", "1")
        cache.put("src|b", "2")
        cache.put("other|a", "3")

        cache.removeIf { it.startsWith("src|") }

        assertNull(cache.get("src|a"))
        assertNull(cache.get("src|b"))
        assertEquals("3", cache.get("other|a"))
    }

    @Test
    fun `clearing empties the cache`() {
        val cache = cache()
        cache.put("a", "1")
        cache.put("b", "2")

        cache.clear()

        assertEquals(0, cache.size())
    }
}
