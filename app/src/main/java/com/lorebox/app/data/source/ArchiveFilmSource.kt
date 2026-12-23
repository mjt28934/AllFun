package com.lorebox.app.data.source

import com.lorebox.app.data.ChapterContent
import com.lorebox.app.data.ChapterSummary
import com.lorebox.app.data.Paged
import com.lorebox.app.data.SectionInfo
import com.lorebox.app.data.SeriesDetail
import com.lorebox.app.data.SeriesSummary
import com.lorebox.app.data.SourceException
import com.lorebox.app.data.SourceInfo
import com.lorebox.app.data.SourceKind
import com.lorebox.app.data.SourceOrigin
import com.lorebox.app.data.StreamOption
import com.lorebox.app.data.cleanText
import com.lorebox.app.data.formatDuration
import com.lorebox.app.data.net.Http
import com.lorebox.app.ui.components.formatBytes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

/**
 * Public-domain feature films and classic TV from the Internet Archive.
 * Uses the public advancedsearch + metadata endpoints and streams the archive's
 * own MP4/MKV/WebM files directly.
 */
class ArchiveFilmSource : Source {
    override val info = SourceInfo(
        id = ID,
        name = "Internet Archive Films",
        kind = SourceKind.FILM,
        description = "Public-domain feature films and classic television from the Internet Archive's moving image collections.",
        version = "1.0",
        origin = SourceOrigin.BUILTIN,
        homepage = "https://archive.org/details/movies",
    )

    override val sections = listOf(
        SectionInfo("feature_films", "Feature films"),
        SectionInfo("classic_tv", "Classic TV"),
    )

    override fun webUrl(seriesId: String): String = "$BASE/details/$seriesId"

    private val metaCache = ConcurrentHashMap<String, JSONObject>()

    override suspend fun browse(section: String, page: Int): Paged<SeriesSummary> = withContext(Dispatchers.IO) {
        val collection = if (section == "classic_tv") "classic_tv" else "feature_films"
        query("collection:$collection AND mediatype:movies AND $VIDEO_FILTER", page)
    }

    override suspend fun search(query: String, page: Int): Paged<SeriesSummary> = withContext(Dispatchers.IO) {
        val cleaned = query.trim().replace("\"", " ").replace(Regex("\\s+"), " ")
        if (cleaned.isEmpty()) return@withContext Paged(emptyList(), false, page)
        query("mediatype:movies AND collection:(feature_films OR classic_tv) AND $VIDEO_FILTER AND (title:(${cleaned}) OR description:(${cleaned}))", page)
    }

    override suspend fun detail(seriesId: String): SeriesDetail = withContext(Dispatchers.IO) {
        val meta = metadata(seriesId)
        val md = meta.optJSONObject("metadata") ?: JSONObject()
        val description = cleanText(firstString(md.opt("description")), 1400)
        val creator = firstString(md.opt("creator"))
        val year = firstString(md.opt("year")).ifBlank { firstString(md.opt("date")).take(4).takeIf { it.all(Char::isDigit) }.orEmpty() }
        val subjects = stringList(md.opt("subject")).take(6)
        val title = firstString(md.opt("title")).ifBlank { seriesId }
        val videos = playableFiles(meta).sortedWith(compareBy({ rank(it) }, { -it.size }))
        val chapters = videos.map { file ->
            ChapterSummary(
                id = file.name,
                title = prettyEpisodeTitle(file.title.ifBlank { file.name.substringBeforeLast('.').replace('_', ' ') }),
                group = "${file.format} · ${formatBytes(file.size)}",
                durationSec = file.lengthSec,
            )
        }
        SeriesDetail(
            summary = SeriesSummary(
                sourceId = info.id,
                id = seriesId,
                title = title,
                coverUrl = "$BASE/services/img/$seriesId",
                author = creator,
                subtitle = listOf(year, creator).filter { it.isNotBlank() }.joinToString(" · ").ifBlank { "Internet Archive" },
                description = description.take(400),
                kind = SourceKind.FILM,
            ),
            description = description,
            author = creator,
            year = year,
            genres = subjects,
            chapters = chapters,
        )
    }

    override suspend fun chapter(seriesId: String, chapterId: String): ChapterContent = withContext(Dispatchers.IO) {
        val meta = metadata(seriesId)
        val file = playableFiles(meta).firstOrNull { it.name == chapterId }
            ?: throw SourceException("This video file is no longer available on archive.org.")
        val url = "$BASE/download/$seriesId/${encodePath(file.name)}"
        var detail = file.format
        if (file.size > 0L) detail += " · ${formatBytes(file.size)}"
        if (file.lengthSec > 0L) formatDuration(file.lengthSec * 1000L)?.let { detail += " · $it" }
        ChapterContent.Film(
            listOf(
                StreamOption(
                    url = url,
                    label = "Internet Archive video",
                    detail = detail,
                ),
            ),
        )
    }

    private fun query(q: String, page: Int): Paged<SeriesSummary> {
        val url = "$BASE/advancedsearch.php?q=${Http.encode(q)}" +
            "&fl[]=identifier&fl[]=title&fl[]=year&fl[]=description&fl[]=creator" +
            "&sort[]=${Http.encode("downloads desc")}&rows=$PAGE&page=$page&output=json"
        val root = Http.get(url).json()
        val response = root.optJSONObject("response") ?: throw SourceException("Internet Archive returned an unexpected answer.")
        val docs = response.optJSONArray("docs") ?: JSONArray()
        val total = response.optLong("numFound", 0L)
        val items = buildList {
            for (i in 0 until docs.length()) {
                val doc = docs.optJSONObject(i) ?: continue
                val identifier = doc.optString("identifier", "").takeIf { it.isNotBlank() } ?: continue
                val title = firstString(doc.opt("title")).ifBlank { identifier }
                val creator = firstString(doc.opt("creator"))
                val year = firstString(doc.opt("year"))
                add(
                    SeriesSummary(
                        sourceId = info.id,
                        id = identifier,
                        title = title,
                        coverUrl = "$BASE/services/img/$identifier",
                        author = creator,
                        subtitle = listOf(year, creator).filter { it.isNotBlank() }.joinToString(" · ").ifBlank { "Internet Archive" },
                        description = cleanText(firstString(doc.opt("description")), 400),
                        kind = SourceKind.FILM,
                    ),
                )
            }
        }
        return Paged(items, hasMore = items.isNotEmpty() && page.toLong() * PAGE < total, page = page)
    }

    private fun metadata(identifier: String): JSONObject {
        metaCache[identifier]?.let { return it }
        val root = Http.get("$BASE/metadata/${Http.encode(identifier)}").json()
        if (metaCache.size > 40) metaCache.clear()
        metaCache[identifier] = root
        return root
    }

    private data class VideoFile(
        val name: String,
        val format: String,
        val title: String,
        val size: Long,
        val lengthSec: Long,
    )

    private fun playableFiles(meta: JSONObject): List<VideoFile> {
        val files = meta.optJSONArray("files") ?: return emptyList()
        val result = mutableListOf<VideoFile>()
        for (i in 0 until files.length()) {
            val file = files.optJSONObject(i) ?: continue
            val name = file.optString("name", "")
            if (name.isBlank() || name.startsWith(".")) continue
            val ext = name.substringAfterLast('.', "").lowercase()
            val format = file.optString("format", "")
            if (ext !in PLAYABLE_EXT || !VIDEO_FORMAT.matches(format)) continue
            result += VideoFile(
                name = name,
                format = format,
                title = file.optString("title", ""),
                size = file.optString("size", "0").toLongOrNull() ?: 0L,
                lengthSec = parseLength(file.opt("length")),
            )
        }
        return result
    }

    private fun rank(file: VideoFile): Int = when {
        file.format.startsWith("h.264", true) -> 0
        file.format.equals("MPEG4", true) -> 1
        file.format.equals("512Kb MPEG4", true) -> 2
        file.format.equals("Matroska", true) -> 3
        file.format.startsWith("WebM", true) -> 4
        else -> 5
    }

    private fun parseLength(value: Any?): Long {
        val raw = when (value) {
            null -> return 0L
            is Number -> return value.toLong()
            else -> value.toString().trim()
        }
        if (raw.isBlank()) return 0L
        raw.toDoubleOrNull()?.let { return it.toLong() }
        val parts = raw.split(":").mapNotNull { it.trim().toDoubleOrNull() }
        return when (parts.size) {
            2 -> (parts[0] * 60 + parts[1]).toLong()
            3 -> (parts[0] * 3600 + parts[1] * 60 + parts[2]).toLong()
            else -> 0L
        }
    }

    private fun firstString(value: Any?): String = when (value) {
        null, JSONObject.NULL -> ""
        is JSONArray -> (0 until value.length()).asSequence().map { firstString(value.opt(it)) }.firstOrNull { it.isNotBlank() }.orEmpty()
        is JSONObject -> value.optString("name", "").ifBlank { value.optString("title", "") }
        else -> value.toString().trim()
    }

    private fun stringList(value: Any?): List<String> = when (value) {
        null, JSONObject.NULL -> emptyList()
        is JSONArray -> (0 until value.length()).mapNotNull { i -> firstString(value.opt(i)).takeIf { it.isNotBlank() } }
        else -> value.toString().split(";", ",").map { it.trim() }.filter { it.isNotBlank() }
    }

    private fun encodePath(name: String): String = name.split("/").joinToString("/") { Http.encode(it).replace("+", "%20") }

    companion object {
        const val ID = "archive_films"
        private const val BASE = "https://archive.org"
        private const val PAGE = 24
        private const val VIDEO_FILTER = "format:(MPEG4 OR \"512Kb MPEG4\" OR \"h.264\" OR Matroska OR WebM)"
        private val PLAYABLE_EXT = setOf("mp4", "m4v", "mkv", "webm", "mov")
        private val VIDEO_FORMAT = Regex("^(h\\.264.*|MPEG4|512Kb MPEG4|Matroska|WebM)$", RegexOption.IGNORE_CASE)
    }
}

/**
 * Internet Archive video files often carry titles such as "s01e01 EntertheLoneRanger".
 * Turns the season/episode code into "S01E01" and spaces out run-together words.
 */
internal fun prettyEpisodeTitle(raw: String): String {
    val trimmed = raw.trim().replace('_', ' ').replace(Regex("\\s+"), " ").trimEnd('.', ' ')
    if (trimmed.isEmpty()) return trimmed
    val match = Regex("^[Ss](\\d{1,2})[ ._-]?[Ee](\\d{1,3})[ ._-]*(.*)$").find(trimmed) ?: return trimmed
    val code = "S%sE%s".format(match.groupValues[1].padStart(2, '0'), match.groupValues[2].padStart(2, '0'))
    val rest = match.groupValues[3]
        .replace(Regex("(?<=[a-z0-9])(?=[A-Z])"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()
    return if (rest.isBlank()) code else "$code · $rest"
}
