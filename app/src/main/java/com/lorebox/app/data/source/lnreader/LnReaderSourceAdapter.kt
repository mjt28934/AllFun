package com.lorebox.app.data.source.lnreader

import android.util.Log
import com.lorebox.app.data.BookChapter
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
import com.lorebox.app.data.cleanText
import com.lorebox.app.data.net.Http
import com.lorebox.app.data.source.Source
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode
import java.time.Instant
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneOffset

/**
 * Presents one installed LNReader-format novel plugin as a Lorebox [Source].
 *
 * Series ids are the plugin's own novel paths and chapter ids are its chapter paths, so anything
 * the library saved can be resolved again after a restart. The plugin does the scraping in
 * QuickJS (see [LnReaderRuntime]); this class only translates between its data and Lorebox's.
 */
class LnReaderSourceAdapter(
    val pluginId: String,
    displayName: String,
    site: String,
    version: String,
) : Source {

    private val displayName: String = displayName.trim().ifBlank { pluginId }
    private val site: String = site.trim()
    private val version: String = version.trim()

    override val info: SourceInfo = SourceInfo(
        id = ID_PREFIX + pluginId,
        name = this.displayName,
        kind = SourceKind.NOVEL,
        description = "Novel source from the LNReader plugin store" + if (version.isNotBlank()) " (v$version)" else "",
        version = version,
        origin = SourceOrigin.LNREADER,
        homepage = this.site,
    )

    override val sections: List<SectionInfo> = listOf(
        SectionInfo(SECTION_POPULAR, "Popular"),
        SectionInfo(SECTION_LATEST, "Latest"),
    )

    @Volatile
    private var cachedFilters: JSONObject? = null

    /** chapterKey → chapter title, so the reader can show the chapter's name above its text. */
    private val chapterTitles = object : LinkedHashMap<String, String>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean = size > 3000
    }

    override suspend fun browse(section: String, page: Int): Paged<SeriesSummary> = run("load this catalog") {
        val options = JSONObject()
            .put("showLatestNovels", section == SECTION_LATEST)
            .put("filters", filters())
        val items = invokeList("popularNovels", JSONArray().put(page).put(options))
        Paged(items, hasMore = items.isNotEmpty() && page < MAX_PAGE, page = page)
    }

    override suspend fun search(query: String, page: Int): Paged<SeriesSummary> = run("search") {
        val term = query.trim()
        if (term.isEmpty()) return@run Paged(emptyList(), false, page)
        val items = invokeList("searchNovels", JSONArray().put(term).put(page))
        Paged(items, hasMore = items.isNotEmpty() && page < MAX_PAGE, page = page)
    }

    override suspend fun detail(seriesId: String): SeriesDetail = run("load this title") {
        val obj = call("parseNovel", JSONArray().put(seriesId)) as? JSONObject
            ?: throw SourceException("$displayName didn't return any details for this title.")
        val summaryText = obj.text("summary").orEmpty()
        val genres = obj.text("genres").orEmpty()
            .split(',', ';')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
        val title = obj.text("name")
        val chapters = parseChapters(seriesId, obj.optJSONArray("chapters") ?: JSONArray())
        // Some plugins "succeed" without data when the site answers with something they can't read
        // (protobuf/gRPC APIs, moved pages, a browser check). Treat that as a clear failure instead
        // of opening an "Untitled" page with nothing on it.
        if (chapters.isEmpty()) {
            throw SourceException(
                "$displayName didn't list any chapters for this title. The site may have changed, be blocking apps, or use a data format Lorebox can't read yet (LNReader plugins that need protobuf/gRPC or an in-app browser aren't supported).",
            )
        }
        if (title == null) {
            throw SourceException("$displayName didn't return a title page the plugin could read.")
        }
        SeriesDetail(
            summary = SeriesSummary(
                sourceId = info.id,
                id = seriesId,
                title = title,
                coverUrl = obj.text("cover")?.let { absolute(it) },
                author = obj.text("author").orEmpty(),
                subtitle = obj.text("status").orEmpty(),
                description = cleanText(summaryText, 300),
                kind = SourceKind.NOVEL,
            ),
            description = cleanText(summaryText, 4000),
            author = obj.text("author").orEmpty(),
            artist = obj.text("artist").orEmpty(),
            status = obj.text("status").orEmpty(),
            year = "",
            genres = genres,
            chapters = chapters,
        )
    }

    override suspend fun chapter(seriesId: String, chapterId: String): ChapterContent = run("load this chapter") {
        val html = call("parseChapter", JSONArray().put(chapterId)) as? String
            ?: throw SourceException("$displayName didn't return any text for this chapter.")
        val text = NovelHtml.toText(html)
        if (text.isBlank()) {
            throw SourceException(
                "$displayName returned an empty chapter. The site may be showing a paywall or a browser check, or the plugin may need an update.",
            )
        }
        val title = synchronized(chapterTitles) { chapterTitles[chapterKey(seriesId, chapterId)] }.orEmpty()
        ChapterContent.Novel(listOf(BookChapter(title, text)))
    }

    override fun webUrl(seriesId: String): String? {
        // Many plugins expose resolveUrl(path); otherwise the novel path is relative to the site.
        val resolved = runCatching {
            val reply = LnReaderRuntime.invoke(pluginId, "resolveUrl", JSONArray().put(seriesId), timeoutMs = 15_000L)
            if (reply.optBoolean("ok")) reply.opt("value") as? String else null
        }.getOrNull()?.trim()?.takeIf { it.startsWith("http://", true) || it.startsWith("https://", true) }
        return resolved ?: absolute(seriesId)?.takeIf { it.startsWith("http", true) }
    }

    // ---- plugin calls ---------------------------------------------------------------------

    private fun filters(): JSONObject {
        cachedFilters?.let { return it }
        val reply = LnReaderRuntime.invoke(pluginId, "__filters", JSONArray(), timeoutMs = 30_000L)
        if (!reply.optBoolean("ok")) throw SourceException(failureMessage(reply))
        val value = reply.opt("value") as? JSONObject ?: JSONObject()
        cachedFilters = value
        return value
    }

    /** Calls a plugin method and returns its value, turning an error reply into a [SourceException]. */
    private fun call(method: String, args: JSONArray): Any? {
        val reply = LnReaderRuntime.invoke(pluginId, method, args)
        if (!reply.optBoolean("ok")) throw SourceException(failureMessage(reply))
        return reply.opt("value")
    }

    private fun failureMessage(reply: JSONObject): String {
        val raw = reply.optString("error").trim().takeIf { it.isNotEmpty() && it != "null" }
            ?: "The source didn't answer."
        return if (reply.optBoolean("challenge")) {
            "$displayName: $raw Lorebox can't pass captcha or browser checks for LNReader plugins yet, so try again later or pick another source."
        } else {
            raw
        }
    }

    private fun invokeList(method: String, args: JSONArray): List<SeriesSummary> {
        val value = call(method, args)
        val array = when (value) {
            is JSONArray -> value
            is JSONObject -> value.optJSONArray("data") ?: value.optJSONArray("items")
            else -> null
        } ?: return emptyList()
        val out = ArrayList<SeriesSummary>(array.length())
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val path = obj.text("path") ?: continue
            out += SeriesSummary(
                sourceId = info.id,
                id = path,
                title = obj.text("name") ?: "Untitled",
                coverUrl = obj.text("cover")?.let { absolute(it) },
                kind = SourceKind.NOVEL,
            )
        }
        return out
    }

    // ---- mapping --------------------------------------------------------------------------

    private fun parseChapters(seriesId: String, array: JSONArray): List<ChapterSummary> {
        class Entry(val summary: ChapterSummary, val number: Double?, val index: Int)

        val entries = ArrayList<Entry>(array.length())
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val path = obj.text("path") ?: continue
            val name = obj.text("name") ?: "Chapter ${i + 1}"
            val explicit = obj.number("chapterNumber")
            val summary = ChapterSummary(
                id = path,
                title = name,
                number = explicit?.let { formatNumber(it) }.orEmpty(),
                group = "",
                pages = 0,
                publishedAt = parseTime(obj.text("releaseTime")),
            )
            entries += Entry(summary, explicit, i)
            synchronized(chapterTitles) { chapterTitles[chapterKey(seriesId, path)] = name }
        }
        // Plugins return chapters in reading order. Only when every chapter carries an explicit
        // number is the list re-sorted, in case a site listed them newest first.
        val ordered = if (entries.isNotEmpty() && entries.all { it.number != null }) {
            entries.sortedWith(compareBy<Entry> { it.number ?: 0.0 }.thenBy { it.index })
        } else {
            entries
        }
        return ordered.map { it.summary }
    }

    private fun formatNumber(value: Double): String =
        if (value == Math.floor(value) && !value.isInfinite() && Math.abs(value) < 1e15) value.toLong().toString() else value.toString()

    private fun parseTime(raw: String?): Long {
        if (raw.isNullOrBlank()) return 0L
        val text = raw.trim()
        text.toLongOrNull()?.let { value -> return if (value > 100_000_000_000L) value else value * 1000L }
        return runCatching { OffsetDateTime.parse(text).toInstant().toEpochMilli() }
            .recoverCatching { Instant.parse(text).toEpochMilli() }
            .recoverCatching { LocalDateTime.parse(text).toInstant(ZoneOffset.UTC).toEpochMilli() }
            .getOrDefault(0L)
    }

    /** Makes a plugin-supplied link absolute (against the plugin's site when it is relative). */
    private fun absolute(link: String): String? {
        val value = link.trim()
        if (value.isEmpty()) return null
        if (value.startsWith("http://", true) || value.startsWith("https://", true)) return value
        if (value.startsWith("//")) return "https:$value"
        if (site.isEmpty()) return null
        return Http.resolve(site, value)
    }

    private fun chapterKey(seriesId: String, chapterId: String) = "$seriesId\u0000$chapterId"

    // ---- error handling -------------------------------------------------------------------

    /** Runs plugin work off the main thread and turns failures into readable [SourceException]s. */
    private suspend fun <T> run(action: String, block: suspend () -> T): T = withContext(Dispatchers.IO) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: SourceException) {
            throw e
        } catch (e: Throwable) {
            Log.w(TAG, "$displayName failed to $action", e)
            throw SourceException("$displayName couldn't $action. The site's layout may have changed, so the plugin may need an update.")
        }
    }

    companion object {
        private const val TAG = "LnReaderSource"
        const val ID_PREFIX = "lnreader:"
        const val SECTION_POPULAR = "popular"
        const val SECTION_LATEST = "latest"
        private const val MAX_PAGE = 200
    }
}

/** Turns a chapter's HTML (as plugins return it) into plain text with blank lines between paragraphs. */
object NovelHtml {
    private val BLOCK_TAGS = setOf(
        "p", "div", "h1", "h2", "h3", "h4", "h5", "h6", "li", "ul", "ol", "blockquote", "pre",
        "table", "tr", "section", "article", "header", "footer", "aside", "figure", "figcaption",
        "hr", "dl", "dt", "dd",
    )
    private val DROP_TAGS = "script, style, noscript, iframe, svg, button, form, nav, select, input"
    private val INLINE_SPACE = Regex("[ \\t\\u000B\\u000C]+")

    fun toText(html: String): String {
        if (html.isBlank()) return ""
        val doc = runCatching { Jsoup.parseBodyFragment(html) }.getOrNull() ?: return ""
        doc.select(DROP_TAGS).remove()
        val out = StringBuilder(html.length)
        for (node in doc.body().childNodes()) walk(node, out)
        return normalize(out)
    }

    private fun walk(node: Node, out: StringBuilder) {
        when (node) {
            is TextNode -> out.append(node.wholeText)
            is Element -> when (val tag = node.normalName()) {
                "br" -> out.append('\n')
                "img" -> {}
                in BLOCK_TAGS -> {
                    out.append("\n\n")
                    for (child in node.childNodes()) walk(child, out)
                    out.append("\n\n")
                }
                else -> for (child in node.childNodes()) walk(child, out)
            }
        }
    }

    private fun normalize(raw: CharSequence): String {
        val out = StringBuilder(raw.length)
        var pendingBlank = false
        var hasLine = false
        for (rawLine in raw.toString().replace("\r\n", "\n").replace('\r', '\n').replace('\u00A0', ' ').split('\n')) {
            val line = rawLine.replace(INLINE_SPACE, " ").trim()
            if (line.isEmpty()) {
                if (hasLine) pendingBlank = true
                continue
            }
            if (hasLine) {
                out.append('\n')
                if (pendingBlank) out.append('\n')
            }
            out.append(line)
            hasLine = true
            pendingBlank = false
        }
        return out.toString()
    }
}

/** Reads a trimmed, non-empty string field, treating JSON null / "null" / empty as absent. */
internal fun JSONObject.text(name: String): String? {
    if (!has(name) || isNull(name)) return null
    val value: Any? = opt(name)
    val raw = when (value) {
        is String -> value
        is Number -> value.toString()
        else -> null
    } ?: return null
    return raw.trim().takeIf { it.isNotEmpty() && it != "null" }
}

/** Reads a numeric field that a plugin may send as a number or a numeric string. */
internal fun JSONObject.number(name: String): Double? {
    if (!has(name) || isNull(name)) return null
    val value: Any? = opt(name)
    return when (value) {
        is Number -> value.toDouble().takeIf { !it.isNaN() }
        is String -> value.trim().toDoubleOrNull()
        else -> null
    }
}
