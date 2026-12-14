package app.allfun.data.source

/**
 * One page image and the headers the source wants sent with it.
 *
 * Tachiyomi extensions do not just hand out URLs: `HttpSource.imageRequest(Page)` may add a
 * Referer, a signed query or a site-specific User-Agent, and the request has to go out with
 * the same cookies and client the extension itself uses. Carrying the headers next to the
 * URL lets the reader and the downloader send the request the extension asked for instead
 * of rebuilding an approximation from the host.
 */
data class PageImage(
    val url: String,
    val headers: Map<String, String> = emptyMap()
)
