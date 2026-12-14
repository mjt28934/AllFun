package app.allfun.data.source

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The page list is the slow half of opening a chapter, so it is cached. These cover the
 * parts that are easy to get wrong: expiry, bounding memory, and never remembering an
 * empty answer (which would make a broken chapter stay broken without asking again).
 */
class PageListCacheTest {

    private var now = 1_000L
    private fun cache(ttl: Long = 60_000L, max: Int = 4) =
        PageListCache<String>(ttlMs = ttl, maxEntries = max, clock = { now })

    @Test
    fun `a stored list is returned unchanged`() {
        val cache = cache()
        val pages = listOf("https://img.test/1.jpg", "https://img.test/2.jpg")

        cache.put("src|title|ch1", pages)

        assertEquals(pages, cache.get("src|title|ch1"))
    }

    @Test
    fun `an unknown chapter has no list`() {
        assertNull(cache().get("src|title|ch1"))
    }

    @Test
    fun `a list expires after the ttl`() {
        val cache = cache(ttl = 1_000L)
        cache.put("src|title|ch1", listOf("a"))

        now += 1_001L

        assertNull(cache.get("src|title|ch1"))
        assertEquals(0, cache.size())
    }

    @Test
    fun `a list is still served exactly at the ttl`() {
        val cache = cache(ttl = 1_000L)
        cache.put("src|title|ch1", listOf("a"))

        now += 1_000L

        assertEquals(listOf("a"), cache.get("src|title|ch1"))
    }

    @Test
    fun `an empty answer is never cached`() {
        val cache = cache()

        cache.put("src|title|ch1", emptyList())

        assertNull(cache.get("src|title|ch1"))
        assertEquals(0, cache.size())
    }

    @Test
    fun `memory stays bounded and drops the least recently used chapter`() {
        val cache = cache(max = 2)
        cache.put("a", listOf("1"))
        cache.put("b", listOf("2"))
        // Reading "a" makes "b" the least recently used entry.
        assertEquals(listOf("1"), cache.get("a"))

        cache.put("c", listOf("3"))

        assertEquals(2, cache.size())
        assertEquals(listOf("1"), cache.get("a"))
        assertNull(cache.get("b"))
        assertEquals(listOf("3"), cache.get("c"))
    }

    @Test
    fun `removing a source forgets only that source's chapters`() {
        val cache = cache(max = 10)
        cache.put("src1|title|ch1", listOf("a"))
        cache.put("src1|title|ch2", listOf("b"))
        cache.put("src2|title|ch1", listOf("c"))

        cache.invalidateSource("src1")

        assertNull(cache.get("src1|title|ch1"))
        assertNull(cache.get("src1|title|ch2"))
        assertEquals(listOf("c"), cache.get("src2|title|ch1"))
    }

    @Test
    fun `a source id that prefixes another does not leak into the removal`() {
        val cache = cache(max = 10)
        cache.put("src|title|ch1", listOf("a"))
        cache.put("src-extra|title|ch1", listOf("b"))

        cache.invalidateSource("src")

        assertNull(cache.get("src|title|ch1"))
        assertEquals(listOf("b"), cache.get("src-extra|title|ch1"))
    }

    @Test
    fun `clearing empties the cache`() {
        val cache = cache()
        cache.put("a", listOf("1"))

        cache.clear()

        assertTrue(cache.size() == 0)
    }

    @Test
    fun `removing one chapter leaves the rest alone`() {
        val cache = cache(max = 10)
        cache.put("src|title|ch1", listOf("a"))
        cache.put("src|title|ch2", listOf("b"))

        cache.remove("src|title|ch1")

        assertNull(cache.get("src|title|ch1"))
        assertEquals(listOf("b"), cache.get("src|title|ch2"))
    }
}
