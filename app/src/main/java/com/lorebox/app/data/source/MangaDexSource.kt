package com.lorebox.app.data.source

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
import com.lorebox.app.data.net.Http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/**
 * MangaDex's public JSON API (https://api.mangadex.org). Lists only the "safe" and
 * "suggestive" content ratings and English chapters.
 */
class MangaDexSource : Source {
    override val info = SourceInfo(
        id = ID,
        name = "MangaDex",
        kind = SourceKind.COMIC,
        description = "The official MangaDex catalog — manga, manhwa and manhua uploaded by scanlation groups.",
        version = "1.0",
        origin = SourceOrigin.BUILTIN,
        homepage = "https://mangadex.org",
    )

    override val sections = listOf(
        SectionInfo("popular", "Popular"),
        SectionInfo("latest", "Latest"),
        SectionInfo("new", "New"),
    )

    override fun webUrl(seriesId: String): String = "https://mangadex.org/title/$seriesId"

    override suspend fun browse(section: String, page: Int): Paged<SeriesSummary> = withContext(Dispatchers.IO) {
        val order = when (section) {
            "latest" -> "order[latestUploadedChapter]=desc"
            "new" -> "order[createdAt]=desc"
            else -> "order[followedCount]=desc"
        }
        list("$API/manga?limit=$PAGE&offset=${(page - 1) * PAGE}&$order&$RATINGS&hasAvailableChapters=true&includes[]=cover_art&includes[]=author", page)
    }

    override suspend fun search(query: String, page: Int): Paged<SeriesSummary> = withContext(Dispatchers.IO) {
        val q = query.trim()
        if (q.isEmpty()) return@withContext Paged(emptyList(), false, page)
        val url = "$API/manga?limit=$PAGE&offset=${(page - 1) * PAGE}&title=${Http.encode(q)}&order[relevance]=desc" +
            "&$RATINGS&hasAvailableChapters=true&includes[]=cover_art&includes[]=author"
        list(url, page)
    }

    override suspend fun detail(seriesId: String): SeriesDetail = withContext(Dispatchers.IO) {
        val root = Http.get("$API/manga/$seriesId?includes[]=cover_art&includes[]=author&includes[]=artist").json()
        if (root.text("result") != "ok") throw SourceException("MangaDex couldn't load this title.")
        val data = root.optJSONObject("data") ?: throw SourceException("This title is no longer on MangaDex.")
        val attrs = data.optJSONObject("attributes") ?: JSONObject()
        val summary = toSummary(data)
        val genres = buildList {
            val tags = attrs.optJSONArray("tags") ?: JSONArray()
            for (i in 0 until tags.length()) {
                val tag = tags.optJSONObject(i) ?: continue
                val name = localized(tag.optJSONObject("attributes")?.optJSONObject("name"))
                if (name.isNotBlank()) add(name)
            }
        }
        val authors = relationships(data, "author")
        val artists = relationships(data, "artist")
        val status = when (attrs.text("status")) {
            "ongoing" -> "Ongoing"
            "completed" -> "Completed"
            "hiatus" -> "On hiatus"
            "cancelled" -> "Cancelled"
            else -> ""
        }
        val year = attrs.optInt("year", 0).takeIf { it > 0 }?.toString().orEmpty()
        val chapters = loadChapters(seriesId)
        SeriesDetail(
            summary = summary,
            description = localized(attrs.optJSONObject("description")),
            author = authors.joinToString(", "),
            artist = artists.joinToString(", "),
            status = status,
            year = year,
            genres = genres,
            chapters = chapters,
        )
    }

    override suspend fun chapter(seriesId: String, chapterId: String): ChapterContent = withContext(Dispatchers.IO) {
        val root = Http.get("$API/at-home/server/$chapterId").json()
        if (root.text("result") != "ok") throw SourceException("This chapter isn't available on MangaDex right now.")
        val baseUrl = root.text("baseUrl").ifBlank { throw SourceException("MangaDex didn't return an image server.") }
        val chapter = root.optJSONObject("chapter") ?: throw SourceException("This chapter has no pages.")
        val hash = chapter.text("hash")
        val saver = chapter.optJSONArray("dataSaver")
        val data = chapter.optJSONArray("data")
        val pages: List<RemotePage> = when {
            saver != null && saver.length() > 0 -> buildList {
                for (i in 0 until saver.length()) add(RemotePage("$baseUrl/data-saver/$hash/${saver.optString(i)}"))
            }
            data != null && data.length() > 0 -> buildList {
                for (i in 0 until data.length()) add(RemotePage("$baseUrl/data/$hash/${data.optString(i)}"))
            }
            else -> throw SourceException("This chapter has no pages available. It may have been removed.")
        }
        ChapterContent.Comic(pages)
    }

    private fun list(url: String, page: Int): Paged<SeriesSummary> {
        val root = Http.get(url).json()
        if (root.text("result") != "ok") {
            throw SourceException("MangaDex returned an error: ${root.text("result").ifBlank { "unknown" }}")
        }
        val data = root.optJSONArray("data") ?: JSONArray()
        val items = buildList {
            for (i in 0 until data.length()) {
                val obj = data.optJSONObject(i) ?: continue
                add(toSummary(obj))
            }
        }
        val total = root.optLong("total", 0L).coerceAtMost(10_000L)
        val offset = root.optLong("offset", 0L)
        return Paged(items, hasMore = items.isNotEmpty() && offset + items.size < total, page = page)
    }

    private fun loadChapters(seriesId: String): List<ChapterSummary> {
        val chapters = mutableListOf<ChapterSummary>()
        var offset = 0
        var guard = 0
        while (guard < 15) {
            guard++
            val url = "$API/manga/$seriesId/feed?limit=100&offset=$offset&translatedLanguage[]=en" +
                "&order[volume]=asc&order[chapter]=asc&includes[]=scanlation_group&contentRating[]=safe&contentRating[]=suggestive&includeFutureUpdates=1"
            val root = Http.get(url).json()
            if (root.text("result") != "ok") throw SourceException("MangaDex couldn't load the chapter list.")
            val data = root.optJSONArray("data") ?: JSONArray()
            for (i in 0 until data.length()) {
                val obj = data.optJSONObject(i) ?: continue
                val attrs = obj.optJSONObject("attributes") ?: continue
                val pages = attrs.optInt("pages", 0)
                val external = attrs.textOrNull("externalUrl")
                if (pages <= 0 || external != null) continue
                val number = attrs.text("chapter")
                val volume = attrs.text("volume")
                val chapterTitle = attrs.text("title")
                val group = relationships(obj, "scanlation_group").joinToString(" & ")
                chapters += ChapterSummary(
                    id = obj.text("id"),
                    title = chapterTitle.ifBlank { if (number.isNotBlank()) "Chapter $number" else "Oneshot" },
                    number = number,
                    group = listOfNotNull(
                        volume.takeIf { it.isNotBlank() }?.let { "Vol. $it" },
                        group.takeIf { it.isNotBlank() },
                    ).joinToString(" · "),
                    pages = pages,
                    publishedAt = parseTime(attrs.text("publishAt")),
                )
            }
            val total = root.optInt("total", 0)
            offset += data.length()
            if (data.length() < 100 || offset >= total) break
        }
        return chapters
    }

    private fun toSummary(obj: JSONObject): SeriesSummary {
        val id = obj.text("id")
        val attrs = obj.optJSONObject("attributes") ?: JSONObject()
        var title = localized(attrs.optJSONObject("title"))
        if (title.isBlank()) {
            val alt = attrs.optJSONArray("altTitles")
            if (alt != null) {
                var i = 0
                while (i < alt.length() && title.isBlank()) {
                    title = localized(alt.optJSONObject(i))
                    i++
                }
            }
        }
        val status = when (attrs.text("status")) {
            "ongoing" -> "Ongoing"
            "completed" -> "Completed"
            "hiatus" -> "On hiatus"
            "cancelled" -> "Cancelled"
            else -> ""
        }
        val year = attrs.optInt("year", 0).takeIf { it > 0 }?.toString().orEmpty()
        return SeriesSummary(
            sourceId = info.id,
            id = id,
            title = title.ifBlank { "Untitled" },
            coverUrl = coverUrl(obj, id),
            author = relationships(obj, "author").joinToString(", "),
            subtitle = listOf(status, year).filter { it.isNotBlank() }.joinToString(" · "),
            description = localized(attrs.optJSONObject("description")),
            kind = SourceKind.COMIC,
        )
    }

    private fun coverUrl(obj: JSONObject, mangaId: String): String? {
        val rels = obj.optJSONArray("relationships") ?: return null
        for (i in 0 until rels.length()) {
            val rel = rels.optJSONObject(i) ?: continue
            if (rel.text("type") == "cover_art") {
                val fileName = rel.optJSONObject("attributes")?.textOrNull("fileName") ?: continue
                return "$COVERS/$mangaId/$fileName.512.jpg"
            }
        }
        return null
    }

    private fun relationships(obj: JSONObject, type: String): List<String> = buildList {
        val rels = obj.optJSONArray("relationships") ?: return@buildList
        for (i in 0 until rels.length()) {
            val rel = rels.optJSONObject(i) ?: continue
            if (rel.text("type") == type) {
                val name = rel.optJSONObject("attributes")?.text("name").orEmpty()
                if (name.isNotBlank() && name !in this) add(name)
            }
        }
    }

    private fun localized(obj: JSONObject?): String {
        if (obj == null) return ""
        val en = obj.textOrNull("en")
        if (en != null) return en
        val keys = obj.keys()
        while (keys.hasNext()) {
            val value = obj.optString(keys.next(), "")
            if (value.isNotBlank() && value != "null") return value
        }
        return ""
    }

    private fun parseTime(iso: String): Long {
        if (iso.isBlank()) return 0L
        return runCatching {
            val format = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
            format.parse(iso.take(19))?.time ?: 0L
        }.getOrDefault(0L)
    }

    private fun JSONObject.text(key: String): String = if (isNull(key)) "" else optString(key, "")

    private fun JSONObject.textOrNull(key: String): String? = if (isNull(key)) null else optString(key, "").takeIf { it.isNotBlank() }

    companion object {
        const val ID = "mangadex"
        private const val API = "https://api.mangadex.org"
        private const val COVERS = "https://uploads.mangadex.org/covers"
        private const val PAGE = 24
        private const val RATINGS = "contentRating[]=safe&contentRating[]=suggestive"
    }
}
