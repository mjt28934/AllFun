package app.allfun.data.net

import okhttp3.Headers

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
}
