package app.allfun.data.net

import okhttp3.Headers
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * The header set for one page image request.
 *
 * An extension's page request can carry a Referer, a signature or its own User-Agent.
 * AllFun also remembers headers per image host for the image loader, which is what made
 * an extension with one site-wide Referer work at all. When both exist the page's own
 * headers win: they are the request the site actually expects.
 *
 * Kept pure so the precedence is testable without a device or a network.
 */
object PageHeaders {

    /** Non-empty headers from an extension request. The first value of each name wins. */
    fun of(headers: Headers): Map<String, String> {
        val result = LinkedHashMap<String, String>(headers.size)
        for (index in 0 until headers.size) {
            val name = headers.name(index)
            if (name.isBlank()) continue
            if (result.keys.any { it.equals(name, ignoreCase = true) }) continue
            val value = headers.value(index)
            if (value.isNotBlank()) result[name] = value
        }
        return result
    }

    /**
     * Host headers with the page's own on top. HTTP header names are case-insensitive, so
     * a page header replaces any casing of the same name rather than being sent twice.
     */
    fun merge(host: Map<String, String>, page: Map<String, String>): Map<String, String> {
        if (page.isEmpty()) return host
        val result = LinkedHashMap<String, String>(host.size + page.size)
        host.forEach { (name, value) -> if (value.isNotBlank()) result[name] = value }
        page.forEach { (name, value) ->
            if (name.isBlank() || value.isBlank()) return@forEach
            val existing = result.keys.firstOrNull { it.equals(name, ignoreCase = true) }
            if (existing != null) result.remove(existing)
            result[name] = value
        }
        return result
    }

    /**
     * Adds the two headers the image loader always sends, so a saved page and a shown page
     * are the same request.
     *
     * The reader loads every image through a client that supplies a browser User-Agent and,
     * when nothing set one, a Referer of the image's own origin. A download that skipped
     * those defaults was refused by hosts that check the Referer at all, while the same
     * image displayed fine on screen - reading worked and saving did not.
     */
    fun complete(url: String, headers: Map<String, String>, userAgent: String): Map<String, String> {
        val result = LinkedHashMap<String, String>(headers.size + 2)
        headers.forEach { (name, value) ->
            if (name.isNotBlank() && value.isNotBlank()) result[name] = value
        }
        fun has(name: String): Boolean = result.keys.any { it.equals(name, ignoreCase = true) }

        if (!has("User-Agent") && userAgent.isNotBlank()) result["User-Agent"] = userAgent
        if (!has("Referer")) {
            val httpUrl = url.toHttpUrlOrNull()
            if (httpUrl != null) result["Referer"] = "${httpUrl.scheme}://${httpUrl.host}/"
        }
        return result
    }
}
