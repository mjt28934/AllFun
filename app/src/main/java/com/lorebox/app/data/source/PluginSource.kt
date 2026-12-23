package com.lorebox.app.data.source

import com.lorebox.app.data.BookChapter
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
import com.lorebox.app.data.StreamOption
import com.lorebox.app.data.cleanText
import com.lorebox.app.data.net.Http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * A user-installed "Lorebox plugin": any HTTP server that speaks the small JSON protocol
 * documented in docs/PLUGINS.md. Lorebox never ships scrapers for third-party sites;
 * a plugin is something the user chooses to run and point the app at.
 */
class PluginSource(
    baseUrl: String,
    val manifest: PluginManifest,
) : Source {
    val base: String = normalizeBase(baseUrl)

    override val info = SourceInfo(
        id = "plugin:${manifest.id}",
        name = manifest.name,
        kind = manifest.kind,
        description = manifest.description,
        version = manifest.version,
        origin = SourceOrigin.PLUGIN,
        homepage = base,
    )

    override val sections: List<SectionInfo> = manifest.sections.ifEmpty {
        listOf(SectionInfo("popular", "Popular"), SectionInfo("latest", "Latest"))
    }

    override suspend fun browse(section: String, page: Int): Paged<SeriesSummary> = withContext(Dispatchers.IO) {
        val root = getJson("$base/browse?section=${Http.encode(section)}&page=$page")
        parseList(root, page)
    }

    override suspend fun search(query: String, page: Int): Paged<SeriesSummary> = withContext(Dispatchers.IO) {
        val q = query.trim()
        if (q.isEmpty()) return@withContext Paged(emptyList(), false, page)
        val root = getJson("$base/search?q=${Http.encode(q)}&page=$page")
        parseList(root, page)
    }

    override suspend fun detail(seriesId: String): SeriesDetail = withContext(Dispatchers.IO) {
        val root = getJson("$base/series/${Http.encode(seriesId)}")
        val series = root.optJSONObject("series") ?: root
        val summary = parseSummary(series, fallbackId = seriesId)
        val chapters = buildList {
            val array = root.optJSONArray("chapters") ?: series.optJSONArray("chapters") ?: JSONArray()
            for (i in 0 until array.length()) {
                val ch = array.optJSONObject(i) ?: continue
                val id = ch.optString("id", "").takeIf { it.isNotBlank() } ?: continue
                add(
                    ChapterSummary(
                        id = id,
                        title = ch.optString("title", "").ifBlank { "Chapter ${i + 1}" },
                        number = ch.optString("number", ""),
                        group = ch.optString("group", ""),
                        pages = ch.optInt("pages", 0),
                        publishedAt = ch.optLong("publishedAt", 0L),
                        durationSec = ch.optLong("durationSec", 0L),
                    ),
                )
            }
        }
        val rootDescription = root.optString("description", "").ifBlank { series.optString("description", "") }
        SeriesDetail(
            summary = summary.copy(description = cleanText(rootDescription, 400).ifBlank { summary.description }),
            description = cleanText(root.optString("description", "").ifBlank { series.optString("description", "") }, 1400),
            author = root.optString("author", "").ifBlank { series.optString("author", "") },
            artist = root.optString("artist", series.optString("artist", "")),
            status = root.optString("status", series.optString("status", "")),
            year = root.optString("year", series.optString("year", "")),
            genres = stringList(root.opt("genres") ?: series.opt("genres")),
            chapters = chapters,
        )
    }

    override suspend fun chapter(seriesId: String, chapterId: String): ChapterContent = withContext(Dispatchers.IO) {
        val root = getJson("$base/chapter?series=${Http.encode(seriesId)}&chapter=${Http.encode(chapterId)}")
        when (val type = root.optString("type", "").lowercase()) {
            "comic" -> {
                val array = root.optJSONArray("pages") ?: JSONArray()
                val pages = buildList {
                    for (i in 0 until array.length()) {
                        when (val page = array.opt(i)) {
                            is String -> if (page.isNotBlank()) add(RemotePage(Http.resolve(base, page)))
                            is JSONObject -> {
                                val url = page.optString("url", "")
                                if (url.isNotBlank()) add(RemotePage(Http.resolve(base, url), headersOf(page.optJSONObject("headers"))))
                            }
                        }
                    }
                }
                if (pages.isEmpty()) throw SourceException("This chapter has no pages.")
                ChapterContent.Comic(pages)
            }
            "novel" -> {
                val chapters = buildList {
                    val array = root.optJSONArray("chapters")
                    if (array != null && array.length() > 0) {
                        for (i in 0 until array.length()) {
                            val ch = array.optJSONObject(i) ?: continue
                            val text = normalizeText(ch.optString("text", ""))
                            if (text.isNotBlank()) add(BookChapter(ch.optString("title", "").ifBlank { "Chapter ${i + 1}" }, text))
                        }
                    } else {
                        val text = normalizeText(root.optString("text", ""))
                        if (text.isNotBlank()) add(BookChapter(root.optString("title", "").ifBlank { "Chapter" }, text))
                    }
                }
                if (chapters.isEmpty()) throw SourceException("This chapter has no readable text.")
                ChapterContent.Novel(chapters)
            }
            "stream", "film", "video" -> {
                val options = buildList {
                    val array = root.optJSONArray("streams")
                    if (array != null && array.length() > 0) {
                        for (i in 0 until array.length()) array.optJSONObject(i)?.let { add(parseStream(it)) }
                    } else if (root.optString("url", "").isNotBlank()) {
                        add(parseStream(root))
                    }
                }
                if (options.isEmpty()) throw SourceException("This source returned no stream for that video.")
                ChapterContent.Film(options)
            }
            else -> throw SourceException("The plugin sent an unknown chapter type: \"$type\".")
        }
    }

    private fun parseStream(obj: JSONObject): StreamOption {
        val url = obj.optString("url", "")
        val external = obj.optString("externalUrl", "").takeIf { it.startsWith("http://", true) || it.startsWith("https://", true) }
        val reason = obj.optString("unsupportedReason", "").takeIf { it.isNotBlank() }
            ?: if (url.isBlank()) (if (external != null) "Opens in your browser" else "This stream has no link") else null
        return StreamOption(
            url = if (url.startsWith("http://", true) || url.startsWith("https://", true)) url else if (url.isNotBlank()) Http.resolve(base, url) else "",
            label = obj.optString("label", "Stream"),
            detail = obj.optString("detail", ""),
            headers = headersOf(obj.optJSONObject("headers")),
            unsupportedReason = reason,
            externalUrl = external,
        )
    }

    private fun parseList(root: JSONObject, page: Int): Paged<SeriesSummary> {
        val array = root.optJSONArray("items") ?: root.optJSONArray("results") ?: JSONArray()
        val items = buildList {
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                if (obj.optString("id", "").isBlank()) continue
                add(parseSummary(obj, fallbackId = ""))
            }
        }
        return Paged(items, hasMore = root.optBoolean("hasMore", false) && items.isNotEmpty(), page = page)
    }

    private fun parseSummary(obj: JSONObject, fallbackId: String): SeriesSummary {
        val cover = obj.optString("cover", "").ifBlank { obj.optString("coverUrl", "") }
        return SeriesSummary(
            sourceId = info.id,
            id = obj.optString("id", "").ifBlank { fallbackId },
            title = obj.optString("title", "Untitled"),
            coverUrl = cover.takeIf { it.isNotBlank() }?.let { if (it.startsWith("data:")) it else Http.resolve(base, it) },
            author = obj.optString("author", ""),
            subtitle = cleanText(obj.optString("subtitle", ""), 120),
            description = cleanText(obj.optString("description", ""), 400),
            kind = manifest.kind,
        )
    }

    private fun getJson(url: String): JSONObject = try {
        Http.get(url).json()
    } catch (e: SourceException) {
        throw e
    } catch (e: Exception) {
        throw SourceException("The plugin at ${Http.host(base)} sent a response Lorebox couldn't read.")
    }

    private fun headersOf(obj: JSONObject?): Map<String, String> {
        if (obj == null) return emptyMap()
        return buildMap {
            val keys = obj.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val value = obj.optString(key, "")
                if (key.isNotBlank() && value.isNotBlank()) put(key, value)
            }
        }
    }

    private fun stringList(value: Any?): List<String> = when (value) {
        is JSONArray -> (0 until value.length()).mapNotNull { value.optString(it, "").trim().takeIf(String::isNotBlank) }
        is String -> value.split(",").map { it.trim() }.filter { it.isNotBlank() }
        else -> emptyList()
    }

    /** Paragraphs are separated by blank lines for the reader; accept single-newline text too. */
    private fun normalizeText(raw: String): String {
        val text = raw.replace("\r\n", "\n").replace('\r', '\n').trim()
        if (text.isEmpty()) return ""
        if (Regex("\n\\s*\n").containsMatchIn(text)) return text
        return text.split('\n').map { it.trim() }.filter { it.isNotEmpty() }.joinToString("\n\n")
    }

    companion object {
        fun normalizeBase(url: String): String {
            val trimmed = url.trim().trimEnd('/')
            val noManifest = if (trimmed.endsWith("/manifest.json")) trimmed.removeSuffix("/manifest.json") else trimmed
            if (!noManifest.startsWith("http://", true) && !noManifest.startsWith("https://", true)) {
                throw SourceException("A plugin address must start with http:// or https://")
            }
            return noManifest.trimEnd('/')
        }

        /** Fetches and validates `{base}/manifest.json`. Blocking: call from a background thread. */
        fun fetchManifest(manifestUrlOrBase: String): PluginManifest {
            val base = normalizeBase(manifestUrlOrBase)
            val root = Http.get("$base/manifest.json").json()
            return PluginManifest.parse(root)
        }
    }
}

data class PluginManifest(
    val id: String,
    val name: String,
    val kind: SourceKind,
    val version: String,
    val description: String,
    val sections: List<SectionInfo>,
    val capabilities: List<String>,
) {
    companion object {
        fun parse(obj: JSONObject): PluginManifest {
            val id = obj.optString("id", "").trim()
            if (id.isEmpty()) throw SourceException("This plugin's manifest.json has no \"id\".")
            val kindRaw = obj.optString("kind", "").lowercase()
            if (kindRaw !in setOf("comic", "novel", "film")) {
                throw SourceException("Plugin \"$id\" has an unsupported kind. Use comic, novel or film.")
            }
            val sections = buildList {
                val array = obj.optJSONArray("sections") ?: JSONArray()
                for (i in 0 until array.length()) {
                    val s = array.optJSONObject(i) ?: continue
                    val sid = s.optString("id", "").takeIf { it.isNotBlank() } ?: continue
                    add(SectionInfo(sid, s.optString("label", "").ifBlank { sid }))
                }
            }
            val capabilities = obj.optJSONArray("capabilities")?.let { array ->
                (0 until array.length()).mapNotNull { array.optString(it, "").takeIf(String::isNotBlank) }
            }.orEmpty()
            return PluginManifest(
                id = id,
                name = obj.optString("name", "").trim().ifBlank { id },
                kind = SourceKind.fromKey(kindRaw),
                version = obj.optString("version", ""),
                description = cleanText(obj.optString("description", ""), 600),
                sections = sections,
                capabilities = capabilities,
            )
        }
    }
}
