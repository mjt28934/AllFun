package app.allfun.data.source

import app.allfun.data.model.Catalog
import app.allfun.data.model.CatalogPage
import app.allfun.data.model.MediaDetails
import app.allfun.data.model.MediaStub
import app.allfun.data.model.SourceType
import app.allfun.data.model.StreamInfo
import app.allfun.data.model.UnitStub
import okhttp3.OkHttpClient

/**
 * The extension contract. A manga source, an EPUB library and a video addon all look the
 * same to the rest of the app; the optional hooks below are simply ignored by kinds that
 * do not implement them.
 *
 * Capability flags are part of the contract on purpose. The UI asks the source what it can
 * actually do instead of assuming every source has search, catalogs or streams; a missing
 * capability hides the control rather than producing a request the source cannot answer.
 */
abstract class MediaSource {
    abstract val id: String
    abstract val name: String
    abstract val type: SourceType

    /** True only when [search] returns real results for this source. */
    open val supportsSearch: Boolean get() = true

    /** True when the source has discoverable catalogs. */
    open val supportsCatalogs: Boolean get() = true

    open fun catalogs(): List<Catalog> = listOf(Catalog("popular", "Popular"))

    open suspend fun browse(catalog: String?, page: Int): List<MediaStub> = emptyList()

    /**
     * One catalogue page and whether another follows.
     *
     * [browse] is the contract everything already implements; this adds only the one fact
     * it cannot carry. The default asks [browse] and reports "more" for any non-empty
     * page, so a source that has not been taught to page keeps working exactly as before.
     * Providers that know better override this instead.
     */
    open suspend fun browsePage(catalog: String?, page: Int): CatalogPage {
        val items = browse(catalog, page)
        return CatalogPage(items, hasMore = items.isNotEmpty())
    }

    open suspend fun search(query: String, page: Int): List<MediaStub> = emptyList()

    abstract suspend fun details(key: String): MediaDetails

    abstract suspend fun units(key: String): List<UnitStub>

    /**
     * Details plus units in one lookup.
     *
     * A website-backed source can answer both from a single page request, which halves
     * the wait before a title shows its chapter list (the page itself is one round trip).
     * The default keeps the two-call shape for sources whose metadata and list come from
     * different places, so overriding is always optional.
     *
     * Returns null when no metadata could be read, matching [details] failing.
     */
    open suspend fun bundle(key: String): SourceHub.DetailsBundle? {
        val details = details(key)
        return SourceHub.DetailsBundle(details, units(key))
    }

    /** Image URLs for one manga chapter. */
    open suspend fun pages(key: String, unitId: String): List<String> = emptyList()

    /**
     * Chapter images together with the headers their source needs for each request.
     *
     * A manga site can reject an image request that lacks its Referer or a cookie, and an
     * extension may also rewrite a page address (a size selector, a signed parameter).
     * [pages] only carries the address, so the downloader asks for this instead. Sources
     * without per-page needs keep working through the default, which has no headers.
     */
    open suspend fun pageImages(key: String, unitId: String): List<PageImage> =
        pages(key, unitId).map { PageImage(it) }

    /**
     * The HTTP client this source makes its own requests with, if it has one.
     *
     * Extension sources carry a cookie jar and Cloudflare handling on their client; a page
     * request through a different client arrives without the cookie the site handed out
     * for the page list. Null means the app's shared client is right.
     */
    open fun imageClient(): OkHttpClient? = null

    /** Raw chapter text for text-first sources. */
    open suspend fun chapterText(key: String, unitId: String): String? = null

    /**
     * Chapter body as HTML for sources that produce markup. When non-null this takes
     * precedence over [chapterText] and is rendered in the reader's WebView.
     */
    open suspend fun chapterBody(key: String, unitId: String): String? = null

    /**
     * True when chapters are fetched over the network through [chapterText] instead of
     * being read from a local file. The reader uses this to decide between loading a
     * `file://` URL and rendering fetched HTML.
     */
    open val chaptersAreRemote: Boolean get() = false

    /** Playable stream for one movie/episode. */
    open suspend fun stream(key: String, unitId: String, payload: String?): StreamInfo? = null

    /**
     * Every way this source can play one unit, in the order AllFun should try them.
     *
     * Most sources have exactly one answer, so [stream] stays the single entry point. A
     * server that can also re-encode (Jellyfin) returns the untouched file first and a
     * transcoded variant second, which gives the player a real fallback when the device
     * cannot decode the original codec or audio.
     */
    open suspend fun streams(
        key: String,
        unitId: String,
        payload: String?
    ): List<StreamInfo> = listOfNotNull(stream(key, unitId, payload))

    /**
     * True when AllFun can really save this source's content to disk: manga pages, remote
     * novel chapters, or direct HTTP video files. A source that only exposes browser pages
     * or torrents leaves this false, and the UI hides Download instead of failing later.
     */
    open val supportsDownloads: Boolean get() = when (type) {
        SourceType.MANGA -> true
        SourceType.NOVEL -> chaptersAreRemote
        SourceType.VIDEO -> true
    }

    /** Human-readable list of what this source can do, used by source management UI. */
    fun capabilityLabels(): List<String> = buildList {
        if (supportsCatalogs && catalogs().isNotEmpty()) add("Browse")
        if (supportsSearch) add("Search")
        when (type) {
            SourceType.MANGA -> add("Chapter pages")
            SourceType.NOVEL -> add("Chapter text")
            SourceType.VIDEO -> add("Streams")
        }
        if (supportsDownloads) add("Offline")
    }
}

object SourceIds {
    const val LOCAL_NOVEL = "local-novel"
    const val LOCAL_VIDEO = "local-video"
    const val LOCAL_MANGA = "local-manga"
}
