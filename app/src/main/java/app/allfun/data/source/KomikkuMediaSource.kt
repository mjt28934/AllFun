package app.allfun.data.source

import app.allfun.data.Ids
import app.allfun.data.db.EpisodeDao
import app.allfun.data.db.MediaDao
import app.allfun.data.db.SourceEntity
import app.allfun.data.model.Catalog
import app.allfun.data.model.CatalogPage
import app.allfun.data.model.MediaDetails
import app.allfun.data.model.MediaKind
import app.allfun.data.model.MediaStub
import app.allfun.data.model.SourceType
import app.allfun.data.model.UnitStub
import app.allfun.data.net.ImageHeaders
import app.allfun.data.net.PageHeaders
import app.allfun.data.repo.ChapterNumbers
import eu.kanade.tachiyomi.source.CatalogueSource
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.source.online.HttpSource
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Adapts a loaded Tachiyomi/Komikku extension source to AllFun's [MediaSource] contract.
 *
 * Extensions are stateful (cookies, memo fields), so the instance is kept alive by
 * [app.allfun.data.extension.ExtensionManager] for the life of the process.
 */
class KomikkuMediaSource(
    private val entity: SourceEntity,
    private val source: CatalogueSource,
    private val mediaDao: MediaDao,
    private val episodeDao: EpisodeDao
) : MediaSource() {

    override val id: String = entity.id
    override val name: String = entity.name
    override val type: SourceType = SourceType.MANGA

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    override fun catalogs(): List<Catalog> {
        val catalogs = mutableListOf(Catalog("popular", "Popular"))
        if (source.supportsLatest) catalogs += Catalog("latest", "Latest")
        return catalogs
    }

    override suspend fun browse(catalog: String?, page: Int): List<MediaStub> =
        browsePage(catalog, page).items

    /**
     * Tachiyomi extensions already decide whether another page exists, and the plain
     * [browse] call used to throw that answer away: the catalogue then had to guess "more"
     * from the row count, which is wrong for every extension whose last page is also full.
     */
    override suspend fun browsePage(catalog: String?, page: Int): CatalogPage {
        val result = if (catalog == "latest") {
            source.getLatestUpdates(tachiyomiPage(page))
        } else {
            source.getPopularManga(tachiyomiPage(page))
        }
        return CatalogPage(result.mangas.map { it.toStub() }, result.hasNextPage)
    }

    override suspend fun search(query: String, page: Int): List<MediaStub> {
        val result = source.getSearchManga(tachiyomiPage(page), query, source.getFilterList())
        return result.mangas.map { it.toStub() }
    }

    override suspend fun details(key: String): MediaDetails {
        val update = source.getMangaUpdate(
            manga = mangaFor(key),
            chapters = emptyList(),
            fetchDetails = true,
            fetchChapters = false
        )
        return detailsOf(key, update.manga)
    }

    override suspend fun units(key: String): List<UnitStub> {
        val update = source.getMangaUpdate(
            manga = mangaFor(key),
            chapters = emptyList(),
            fetchDetails = false,
            fetchChapters = true
        )
        return orderChapters(update.chapters)
    }

    /**
     * The saved row carries the extension's own memo (scanlator, language, ...).
     * [details], [units] and [bundle] all send it back so the extension resolves the
     * same entry it showed in the catalogue.
     */
    private suspend fun mangaFor(key: String): SManga {
        val row = mediaDao.byId(Ids.media(id, key))
        return SManga.create().apply {
            url = key
            memo = parseMemo(row?.memo)
        }
    }

    /**
     * Metadata and the chapter list come from the same page, so ask for both in one
     * request. Calling [details] then [units] issued the identical GET twice, which is
     * most of the wait before a title's chapters appear.
     */
    override suspend fun bundle(key: String): SourceHub.DetailsBundle {
        val update = source.getMangaUpdate(
            manga = mangaFor(key),
            chapters = emptyList(),
            fetchDetails = true,
            fetchChapters = true
        )
        val chapters = orderChapters(update.chapters)
        return SourceHub.DetailsBundle(
            detailsOf(key, update.manga, totalUnits = chapters.size),
            chapters
        )
    }

    /**
     * The extension's metadata for one title, in AllFun's shape. [totalUnits] is the
     * chapter count when the caller already has the list; [details] alone does not fetch
     * chapters, so it passes null rather than inventing a zero.
     */
    private fun detailsOf(key: String, detail: SManga, totalUnits: Int? = null): MediaDetails {
        val cover = absolute(detail.thumbnail_url)
        registerHeaders(cover)
        return MediaDetails(
            key = key,
            title = detail.title.ifBlank { key },
            kind = MediaKind.MANGA,
            author = detail.author?.takeIf { it.isNotBlank() },
            artist = detail.artist?.takeIf { it.isNotBlank() },
            description = detail.description?.takeIf { it.isNotBlank() },
            coverUrl = cover,
            status = statusLabel(detail.status),
            genres = Genres.merge(detail.genres, detail.genre),
            totalUnits = totalUnits,
            unitLabel = "Chapter",
            sourceMemo = detail.memo.takeIf { it.isNotEmpty() }?.toString()
        )
    }

    /**
     * Chapters in reading order.
     *
     * Some extensions report chapter_number = -1 and only put the real number in the
     * title. Sorting those by name alone gives "1009, 101, 1010". [ChapterNumbers] reads
     * the number out of the title so chapters stay in reading order, and the stored
     * `number` is the same recognised value, so skip rules and sorting agree.
     */
    private fun orderChapters(chapters: List<SChapter>): List<UnitStub> {
        fun sortNumber(chapter: SChapter): Double = ChapterNumbers.of(
            number = chapter.chapter_number.toDouble(),
            title = chapter.name
        )
        val ordered = chapters.sortedWith(
            compareBy<SChapter>({ sortNumber(it) }, { it.name.lowercase() })
        )
        return ordered.mapIndexed { index, chapter ->
            UnitStub(
                id = chapter.url,
                index = index,
                title = chapter.name.ifBlank { "Chapter ${chapter.chapter_number}" },
                number = sortNumber(chapter),
                url = chapter.url,
                memo = chapter.memo.takeIf { it.isNotEmpty() }?.toString()
            )
        }
    }

    /**
     * The extension API is blocking, so it runs on IO and never on the caller's thread.
     * The reader calls this from `viewModelScope`, which is the main dispatcher: without
     * this hop, opening a chapter did the site request and the scraping on the UI thread
     * and froze the screen until the provider answered.
     */
    override suspend fun pages(key: String, unitId: String): List<String> =
        pageImages(key, unitId).map { it.url }

    /**
     * The chapter's pages as the extension would request them.
     *
     * `Page.imageUrl` is not always the whole story: some extensions leave it null and
     * answer through `getImageUrl`, and most override `imageRequest` to add the Referer or
     * signature the image host checks. The request built here is kept with its headers and
     * its address, so the reader and the downloader send what the extension asked for.
     */
    override suspend fun pageImages(key: String, unitId: String): List<PageImage> =
        withContext(Dispatchers.IO) {
            val mediaId = Ids.media(id, key)
            val episode = episodeDao.bySourceUnit(mediaId, unitId)
            val chapter = SChapter.create().apply {
                url = unitId
                name = episode?.title.orEmpty()
                memo = parseMemo(episode?.memo)
            }
            val http = source as? HttpSource
            source.getPageList(chapter).mapNotNull { page -> pageImage(page, http) }
        }

    /** One page's address and the headers its own request asks for, or null if unusable. */
    private suspend fun pageImage(page: Page, http: HttpSource?): PageImage? {
        if (page.imageUrl.isNullOrBlank() && http != null) {
            page.imageUrl = http.getImageUrl(page)
        }
        // A request is allowed to fail for a page it cannot build; the address alone is
        // still worth showing, and the fallback is what the reader used before requests
        // were honoured at all.
        val request = http?.let { runCatching { it.imageRequestFor(page) }.getOrNull() }
        val url = absolute(request?.url?.toString() ?: page.imageUrl) ?: return null
        val headers = request?.headers
        if (headers != null) {
            ImageHeaders.register(url, headers)
        } else {
            registerHeaders(url)
        }
        return PageImage(url, headers?.let { PageHeaders.of(it) } ?: emptyMap())
    }

    private fun SManga.toStub(): MediaStub {
        val cover = absolute(thumbnail_url)
        registerHeaders(cover)
        return MediaStub(
            key = url,
            title = title.ifBlank { url },
            coverUrl = cover,
            subtitle = author?.takeIf { it.isNotBlank() }
        )
    }

    private fun parseMemo(raw: String?): JsonObject {
        if (raw.isNullOrBlank()) return buildJsonObject { }
        return runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull()
            ?: buildJsonObject { }
    }

    private fun registerHeaders(url: String?) {
        val http = source as? HttpSource ?: return
        ImageHeaders.register(url, http.headers)
    }

    /**
     * Extensions fetch their own traffic through [HttpSource.client]: the cookie jar that
     * holds the site's session, and the Cloudflare handler that turns a challenge into a
     * real page. A page download through another client loses both and gets refused.
     */
    override fun imageClient(): OkHttpClient? = (source as? HttpSource)?.client

    private fun absolute(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        if (raw.startsWith("http://") || raw.startsWith("https://") ||
            raw.startsWith("file:") || raw.startsWith("data:")
        ) {
            return raw
        }
        if (raw.startsWith("//")) return "https:$raw"
        val base = (source as? HttpSource)?.baseUrl ?: return raw
        return base.toHttpUrlOrNull()?.resolve(raw)?.toString() ?: raw
    }

    private fun statusLabel(status: Int): String? = when (status) {
        SManga.ONGOING -> "Ongoing"
        SManga.COMPLETED -> "Completed"
        SManga.LICENSED -> "Licensed"
        SManga.PUBLISHING_FINISHED -> "Publishing finished"
        SManga.CANCELLED -> "Cancelled"
        SManga.ON_HIATUS -> "On hiatus"
        else -> null
    }
}

/**
 * AllFun pages start at 0; Tachiyomi's source API starts at 1. Feeding 0 straight through
 * made extensions compute offsets like `(0 - 1) * limit` and get an HTTP 400 from the site,
 * so the conversion belongs here rather than in the aggregator.
 */
internal fun tachiyomiPage(page: Int): Int = page.coerceAtLeast(0) + 1
