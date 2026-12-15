package app.allfun.data.net

import okhttp3.Headers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A page image request is the extension's request plus what the image loader remembers
 * for the host. These cover the parts that decide whether a manga site answers at all:
 * the page's Referer must win, and an empty value must not blank out a real header.
 */
class PageHeadersTest {

    @Test
    fun `extension headers are kept as a map`() {
        val headers = Headers.Builder()
            .add("Referer", "https://site.test/")
            .add("User-Agent", "SiteBrowser/1")
            .build()

        val result = PageHeaders.of(headers)

        assertEquals("https://site.test/", result["Referer"])
        assertEquals("SiteBrowser/1", result["User-Agent"])
    }

    @Test
    fun `blank header values are dropped`() {
        val headers = Headers.Builder()
            .add("Referer", "")
            .add("User-Agent", "SiteBrowser/1")
            .build()

        val result = PageHeaders.of(headers)

        assertEquals(1, result.size)
        assertEquals("SiteBrowser/1", result["User-Agent"])
    }

    @Test
    fun `a page header replaces the host header whatever its casing`() {
        val host = mapOf("Referer" to "https://site.test/", "User-Agent" to "AllFun")
        val page = mapOf("referer" to "https://site.test/chapter/1", "X-Token" to "abc")

        val result = PageHeaders.merge(host, page)

        assertEquals(3, result.size)
        assertEquals("https://site.test/chapter/1", result["referer"])
        assertEquals("AllFun", result["User-Agent"])
        assertEquals("abc", result["X-Token"])
    }

    @Test
    fun `an empty page header does not erase the host header`() {
        val host = mapOf("Referer" to "https://site.test/")
        val page = mapOf("Referer" to "")

        val result = PageHeaders.merge(host, page)

        assertEquals("https://site.test/", result["Referer"])
    }

    @Test
    fun `host headers are reused as-is when the page has none`() {
        val host = mapOf("Referer" to "https://site.test/")

        assertEquals(host, PageHeaders.merge(host, emptyMap()))
    }

    @Test
    fun `a request with no headers still gets a user agent and a referer of its own origin`() {
        val result = PageHeaders.complete(
            "https://cdn.site.test/chapters/1/001.jpg",
            emptyMap(),
            "AllFun/0.21.7"
        )

        assertEquals("AllFun/0.21.7", result["User-Agent"])
        assertEquals("https://cdn.site.test/", result["Referer"])
    }

    @Test
    fun `a referer the extension declared is kept`() {
        val declared = mapOf("Referer" to "https://site.test/chapter/1")

        val result = PageHeaders.complete(
            "https://cdn.site.test/001.jpg",
            declared,
            "AllFun/0.21.7"
        )

        assertEquals("https://site.test/chapter/1", result["Referer"])
        assertEquals(2, result.size)
    }

    @Test
    fun `a user agent the extension declared is kept and not sent twice`() {
        val declared = mapOf("user-agent" to "SiteBrowser/1")

        val result = PageHeaders.complete(
            "https://cdn.site.test/001.jpg",
            declared,
            "AllFun/0.21.7"
        )

        val agents = result.entries.filter { it.key.equals("User-Agent", ignoreCase = true) }
        assertEquals(1, agents.size)
        assertEquals("SiteBrowser/1", agents.single().value)
    }

    @Test
    fun `an empty referer is replaced by the default instead of being sent blank`() {
        val result = PageHeaders.complete(
            "https://cdn.site.test/001.jpg",
            mapOf("Referer" to "", "X-Token" to "abc"),
            "AllFun/0.21.7"
        )

        assertEquals("https://cdn.site.test/", result["Referer"])
        assertEquals("abc", result["X-Token"])
    }

    @Test
    fun `a local page address gets no referer`() {
        val result = PageHeaders.complete(
            "file:///sdcard/Download/chapter/001.jpg",
            emptyMap(),
            "AllFun/0.21.7"
        )

        assertFalse(result.keys.any { it.equals("Referer", ignoreCase = true) })
        assertEquals("AllFun/0.21.7", result["User-Agent"])
    }

    @Test
    fun `a blank user agent adds nothing`() {
        val result = PageHeaders.complete("https://cdn.site.test/001.jpg", emptyMap(), " ")

        assertFalse(result.keys.any { it.equals("User-Agent", ignoreCase = true) })
        assertTrue(result.keys.any { it.equals("Referer", ignoreCase = true) })
    }
}
