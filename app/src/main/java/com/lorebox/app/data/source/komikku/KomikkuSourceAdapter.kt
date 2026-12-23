package com.lorebox.app.data.source.komikku

import com.lorebox.app.data.ChapterContent
import com.lorebox.app.data.ChapterSummary
import com.lorebox.app.data.Paged
import com.lorebox.app.data.RemotePage
import com.lorebox.app.data.SectionInfo
import com.lorebox.app.data.SeriesDetail
import com.lorebox.app.data.SeriesSummary
import com.lorebox.app.data.SourceException
import com.lorebox.app.data.SourceInfo
import com.lorebox.app.data.SourceKind
import com.lorebox.app.data.SourceOrigin
import com.lorebox.app.data.cleanText
import com.lorebox.app.data.source.Source
import eu.kanade.tachiyomi.network.HttpException
import eu.kanade.tachiyomi.source.model.FilterList
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.source.online.HttpSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Presents one source from a loaded Komikku/Tachiyomi extension as a Lorebox [Source].
 *
 * Series ids are the extension's own manga URLs (relative to the source site) and chapter ids
 * are its chapter URLs, so anything the library saved can be resolved again after a restart.
 */
class KomikkuSourceAdapter(
    val packageName: String,
    private val ext: KomikkuRuntime.LoadedExtension,
    private val delegate: eu.kanade.tachiyomi.source.Source,
) : Source {

    private val http: HttpSource? = delegate as? HttpSource
    private val tachiId: String = safe("${delegate.hashCode()}") { delegate.id.toString() }
    private val displayName: String = safe(packageName) { delegate.name }
    private val languageTag: String = safe("und") { delegate.language }
    private val supportsLatest: Boolean = safe(false) { delegate.supportsLatest }

    /**
     * "Series url → chapter url" → the exact SChapter the extension returned from `getMangaUpdate`.
     * `getPageList` is given this same object back: extension-lib 1.6 sources stash data in
     * `SChapter.memo` (e.g. the manga slug) and throw "Refresh Chapter List" when it is missing.
     */
    private val chapterCache = ConcurrentHashMap<String, SChapter>()

    override val info: SourceInfo = SourceInfo(
        id = "$ID_PREFIX$packageName:$tachiId",
        name = displayName,
        kind = SourceKind.COMIC,
        description = "${languageName(languageTag)} · ${ext.name} extension ${ext.versionName} (Komikku/Tachiyomi format)",
        version = ext.versionName,
        origin = SourceOrigin.KOMIKKU,
        homepage = safe("") { http?.getHomeUrl().orEmpty() },
    )

    override val sections: List<SectionInfo> = buildList {
        add(SectionInfo(SECTION_POPULAR, "Popular"))
        if (supportsLatest) add(SectionInfo(SECTION_LATEST, "Latest"))
    }

    override suspend fun browse(section: String, page: Int): Paged<SeriesSummary> = run("load this catalog") {
        val result = if (section == SECTION_LATEST && supportsLatest) {
            delegate.getLatestUpdates(page)
        } else {
            delegate.getPopularManga(page)
        }
        Paged(result.mangas.map { toSummary(it) }, hasMore = result.hasNextPage, page = page)
    }

    override suspend fun search(query: String, page: Int): Paged<SeriesSummary> = run("search") {
        val filters: FilterList = safe(FilterList()) { delegate.getFilterList() }
        val result = delegate.getSearchManga(page, query.trim(), filters)
        Paged(result.mangas.map { toSummary(it) }, hasMore = result.hasNextPage, page = page)
    }

    override suspend fun detail(seriesId: String): SeriesDetail = run("load this title") {
        val probe = SManga.create().apply {
            url = seriesId
            title = ""
        }
        val update = delegate.getMangaUpdate(probe, emptyList(), fetchDetails = true, fetchChapters = true)
        val manga = update.manga()
        val chapters = update.chapters()

        val summary = toSummary(manga).let { if (it.id.isBlank()) it.copy(id = seriesId) else it }
        val genres = buildList {
            for (genre in manga.genres) {
                val cleaned = genre.trim()
                if (cleaned.isNotEmpty() && cleaned !in this) add(cleaned)
            }
            @Suppress("DEPRECATION")
            val legacy = manga.genre.orEmpty().split(',').map { it.trim() }
            for (genre in legacy) {
                if (genre.isNotEmpty() && genre !in this) add(genre)
            }
        }
        SeriesDetail(
            summary = summary,
            description = cleanText(manga.description, 4000),
            author = manga.author.orEmpty().trim(),
            artist = manga.artist.orEmpty().trim(),
            status = statusLabel(manga.status),
            year = "",
            genres = genres,
            chapters = toChapters(seriesId, chapters),
        )
    }

    override suspend fun chapter(seriesId: String, chapterId: String): ChapterContent = run("load this chapter") {
        if (chapterCache.size > 3000) chapterCache.clear()
        val chapter = chapterCache[chapterKey(seriesId, chapterId)]
            ?: run {
                // The detail screen isn't in memory (e.g. the app was reopened on the reader), so
                // ask the source for the chapter list again to get the SChapter with its memo.
                android.util.Log.i(TAG, "$displayName: refreshing the chapter list to read ${chapterId.take(80)}")
                runCatching {
                    val probe = SManga.create().apply {
                        url = seriesId
                        title = ""
                    }
                    val update = delegate.getMangaUpdate(probe, emptyList(), fetchDetails = false, fetchChapters = true)
                    val fresh = update.chapters()
                    for (item in fresh) chapterCache[chapterKey(seriesId, item.url)] = item
                }.onFailure { t ->
                    if (t is CancellationException) throw t
                    android.util.Log.w(TAG, "$displayName chapter list refresh failed", t)
                }
                chapterCache[chapterKey(seriesId, chapterId)]
            }
            ?: SChapter.create().apply {
                url = chapterId
                name = ""
            }
        val pages = delegate.getPageList(chapter)
        if (pages.isEmpty()) throw SourceException("This chapter has no pages on $displayName.")

        val out = ArrayList<RemotePage>(pages.size)
        for (page in pages) {
            // 1. Some sources leave imageUrl null and resolve the address themselves.
            if (page.imageUrl.isNullOrBlank() && http != null) {
                val resolved = try {
                    http.getImageUrl(page).trim().takeIf { it.isNotEmpty() }
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    android.util.Log.w(TAG, "$displayName getImageUrl failed", t)
                    null
                }
                if (resolved != null) page.imageUrl = resolved
            }

            // 2. Ask the source how the page image has to be fetched. Besides headers, this often
            //    rewrites page.imageUrl into the real address (MangaDex pages carry a relative path
            //    that only becomes a full MD@Home URL inside the source's image request).
            val request = if (http != null) http.hostImageRequest(page) else null
            val requestUrl = request?.url?.toString()?.takeIf { it.isHttpUrl() }

            val imageUrl = requestUrl
                ?: page.imageUrl?.trim()?.takeIf { it.isHttpUrl() }
                ?: page.url.trim().takeIf { it.isHttpUrl() }
                ?: throw SourceException("$displayName didn't give an image address for one of the pages.")

            val headers: Map<String, String> = if (request != null) {
                buildMap {
                    for (name in request.headers.names()) put(name, request.headers[name] ?: continue)
                }
            } else {
                emptyMap()
            }
            out += RemotePage(url = imageUrl, headers = headers)
        }
        ChapterContent.Comic(out)
    }

    override fun webUrl(seriesId: String): String? = http?.let { source ->
        runCatching {
            source.getMangaUrl(SManga.create().apply { url = seriesId })
        }.getOrNull()?.takeIf { it.startsWith("http", ignoreCase = true) }
    }

    private fun String.isHttpUrl(): Boolean =
        startsWith("http://", ignoreCase = true) || startsWith("https://", ignoreCase = true)

    // ---- mapping ----------------------------------------------------------------

    private fun toSummary(manga: SManga): SeriesSummary = SeriesSummary(
        sourceId = info.id,
        id = manga.url,
        title = manga.title.trim().ifBlank { "Untitled" },
        coverUrl = manga.thumbnail_url?.trim()?.takeIf { it.isNotEmpty() },
        author = manga.author.orEmpty().trim(),
        subtitle = statusLabel(manga.status),
        description = cleanText(manga.description),
        kind = SourceKind.COMIC,
    )

    private fun chapterKey(seriesId: String, chapterUrl: String): String = "$seriesId\u0000$chapterUrl"

    private fun toChapters(seriesId: String, raw: List<SChapter>): List<ChapterSummary> {
        data class Entry(val summary: ChapterSummary, val number: Double?, val date: Long, val index: Int)

        val entries = raw.mapIndexed { index, chapter ->
            val number = numberText(chapter)
            chapterCache[chapterKey(seriesId, chapter.url)] = chapter
            val group = buildList {
                chapter.volume?.trim()?.takeIf { it.isNotEmpty() }?.let { add("Vol. $it") }
                val scanlators = chapter.scanlators.map { it.trim() }.filter { it.isNotEmpty() }
                if (scanlators.isNotEmpty()) {
                    add(scanlators.distinct().joinToString(" & "))
                } else {
                    @Suppress("DEPRECATION")
                    chapter.scanlator?.trim()?.takeIf { it.isNotEmpty() }?.let { add(it) }
                }
            }.joinToString(" · ")
            val summary = ChapterSummary(
                id = chapter.url,
                title = chapter.name.trim().ifBlank { number?.let { "Chapter $it" } ?: "Chapter" },
                number = number.orEmpty(),
                group = group,
                pages = 0,
                publishedAt = chapter.date_upload,
            )
            Entry(summary, parseNumber(chapter), chapter.date_upload, index)
        }
        return entries.sortedWith(
            compareBy<Entry> { it.number == null }
                .thenBy { it.number ?: 0.0 }
                .thenBy { it.date }
                .thenBy { it.index },
        ).map { it.summary }
    }

    private fun numberText(chapter: SChapter): String? {
        chapter.number?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
        @Suppress("DEPRECATION")
        val legacy = chapter.chapter_number
        if (!legacy.isNaN() && legacy >= 0f) {
            return if (legacy % 1f == 0f) legacy.toInt().toString() else legacy.toString()
        }
        return null
    }

    private fun parseNumber(chapter: SChapter): Double? {
        val text = chapter.number?.trim().orEmpty()
        if (text.isNotEmpty()) {
            Regex("\\d+(?:[.,]\\d+)?").find(text)?.value?.replace(',', '.')?.toDoubleOrNull()?.let { return it }
        }
        @Suppress("DEPRECATION")
        val legacy = chapter.chapter_number
        if (!legacy.isNaN() && legacy >= 0f) return legacy.toDouble()
        return null
    }

    private fun statusLabel(status: Int): String = when (status) {
        SManga.ONGOING -> "Ongoing"
        SManga.COMPLETED, SManga.PUBLISHING_FINISHED -> "Completed"
        SManga.LICENSED -> "Licensed"
        SManga.CANCELLED -> "Cancelled"
        SManga.ON_HIATUS -> "On hiatus"
        SManga.DROPPED -> "Discontinued"
        SManga.UPCOMING -> "Upcoming"
        else -> ""
    }

    // ---- error handling ---------------------------------------------------------

    /**
     * Runs extension code off the main thread and turns whatever it throws into a readable
     * [SourceException]. Coroutine cancellation is always passed through untouched.
     */
    private suspend fun <T> run(action: String, block: suspend () -> T): T = withContext(Dispatchers.IO) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: SourceException) {
            throw e
        } catch (e: HttpException) {
            android.util.Log.w(TAG, "$displayName failed to $action (HTTP ${e.code})", e)
            throw SourceException(
                "$displayName answered with HTTP ${e.code} while trying to $action. The site may be down, moved, or asking for a captcha.",
                e.code,
            )
        } catch (e: UnknownHostException) {
            android.util.Log.w(TAG, "$displayName failed to $action", e)
            throw SourceException("Couldn't reach $displayName. Check your internet connection and try again.")
        } catch (e: SocketTimeoutException) {
            android.util.Log.w(TAG, "$displayName failed to $action", e)
            throw SourceException("$displayName took too long to answer. Try again in a moment.")
        } catch (e: IOException) {
            android.util.Log.w(TAG, "$displayName failed to $action", e)
            throw SourceException("Couldn't reach $displayName. Check your internet connection and try again.")
        } catch (e: AbstractMethodError) {
            android.util.Log.w(TAG, "$displayName failed to $action", e)
            throw SourceException("$displayName needs a newer Komikku extension API than Lorebox runs. Try updating the extension or Lorebox.")
        } catch (e: LinkageError) {
            android.util.Log.w(TAG, "$displayName failed to $action", e)
            throw SourceException("$displayName needs a piece of the Komikku runtime that Lorebox doesn't provide yet.")
        } catch (e: Throwable) {
            android.util.Log.w(TAG, "$displayName failed to $action", e)
            throw SourceException("$displayName couldn't $action. The site's layout may have changed, so the extension may need an update.")
        }
    }

    companion object {
        private const val TAG = "KomikkuSource"
        const val ID_PREFIX = "komikku:"
        const val SECTION_POPULAR = "popular"
        const val SECTION_LATEST = "latest"

        /** Human-readable language name for an extension's language tag. */
        fun languageName(tag: String?): String {
            val clean = tag?.trim().orEmpty()
            if (clean.isEmpty() || clean.equals("all", true) || clean.equals("mul", true)) return "Multiple languages"
            if (clean.equals("other", true) || clean.equals("und", true)) return "Other"
            val locale = Locale.forLanguageTag(clean)
            val name = runCatching { locale.getDisplayName(Locale.ENGLISH) }.getOrDefault("")
            return if (name.isNotBlank() && !name.equals(clean, true)) {
                name.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.ENGLISH) else it.toString() }
            } else {
                clean
            }
        }
    }
}

private inline fun <T> safe(fallback: T, block: () -> T): T = try {
    block()
} catch (t: Throwable) {
    fallback
}
