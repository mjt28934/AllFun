package com.lorebox.app.data.source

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
import com.lorebox.app.data.TxtParser
import com.lorebox.app.data.cleanText
import com.lorebox.app.data.net.Http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.w3c.dom.Element
import org.xml.sax.InputSource
import java.io.StringReader
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Project Gutenberg through its OPDS catalog (search.opds) and plain-text downloads.
 * OPDS is an open Atom-based catalog format, so no HTML scraping is needed.
 */
class GutenbergSource : Source {
    override val info = SourceInfo(
        id = ID,
        name = "Project Gutenberg",
        kind = SourceKind.NOVEL,
        description = "Over 75,000 free public-domain ebooks — classics, science fiction, mystery and more.",
        version = "1.0",
        origin = SourceOrigin.BUILTIN,
        homepage = "https://www.gutenberg.org",
    )

    override val sections = listOf(
        SectionInfo("popular", "Most downloaded"),
        SectionInfo("recent", "Recently added"),
    )

    override fun webUrl(seriesId: String): String = "$BASE/ebooks/$seriesId"

    override suspend fun browse(section: String, page: Int): Paged<SeriesSummary> = withContext(Dispatchers.IO) {
        val sort = if (section == "recent") "release_date" else "downloads"
        val start = (page - 1) * PER_PAGE + 1
        val xml = Http.get("$BASE/ebooks/search.opds/?sort_order=$sort&start_index=$start").body
        parseList(xml, page)
    }

    override suspend fun search(query: String, page: Int): Paged<SeriesSummary> = withContext(Dispatchers.IO) {
        val q = query.trim()
        if (q.isEmpty()) return@withContext Paged(emptyList(), false, page)
        val start = (page - 1) * PER_PAGE + 1
        val xml = Http.get("$BASE/ebooks/search.opds/?query=${Http.encode(q)}&sort_order=downloads&start_index=$start").body
        parseList(xml, page)
    }

    override suspend fun detail(seriesId: String): SeriesDetail = withContext(Dispatchers.IO) {
        val xml = Http.get("$BASE/ebooks/$seriesId.opds").body
        val doc = parseXml(xml)
        val entry = doc.getElementsByTagName("entry").item(0) as? Element
            ?: throw SourceException("This ebook isn't available on Project Gutenberg.")
        val title = childText(entry, "title").ifBlank { "eBook #$seriesId" }
        val authors = entry.getElementsByTagName("author").let { list ->
            buildList {
                for (i in 0 until list.length) {
                    val name = firstChildText(list.item(i) as? Element, "name")
                    if (name.isNotBlank() && name !in this) add(name)
                }
            }
        }
        var cover: String? = null
        val contentEl = firstChild(entry, "content") ?: firstChild(entry, "summary")
        var summary = ""
        val subjects = mutableListOf<String>()
        if (contentEl != null) {
            val paragraphs = contentEl.getElementsByTagName("p")
            for (i in 0 until paragraphs.length) {
                val line = paragraphs.item(i).textContent?.trim().orEmpty()
                when {
                    line.startsWith("Summary:", true) -> summary = line.substringAfter(":").trim()
                    line.startsWith("Subject:", true) -> {
                        val subject = line.substringAfter(":").trim()
                        if (subject.isNotBlank() && subject !in subjects) subjects += subject
                    }
                }
            }
            if (summary.isBlank()) summary = contentEl.textContent.orEmpty()
        }
        val links = entry.getElementsByTagName("link")
        for (i in 0 until links.length) {
            val link = links.item(i) as? Element ?: continue
            if (link.getAttribute("rel") == "http://opds-spec.org/image") {
                cover = link.getAttribute("href").takeIf { it.startsWith("http") }
                break
            }
        }
        val summaryText = cleanText(summary, 1400)
        SeriesDetail(
            summary = SeriesSummary(
                sourceId = info.id,
                id = seriesId,
                title = title,
                coverUrl = cover ?: coverUrl(seriesId),
                author = authors.joinToString(", "),
                subtitle = "Public domain · eBook #$seriesId",
                description = summaryText,
                kind = SourceKind.NOVEL,
            ),
            description = summaryText,
            author = authors.joinToString(", "),
            status = "Public domain",
            genres = subjects.take(6),
            chapters = listOf(
                ChapterSummary(
                    id = TEXT_CHAPTER,
                    title = "Read eBook",
                    group = "Plain text (UTF-8)",
                ),
            ),
        )
    }

    override suspend fun chapter(seriesId: String, chapterId: String): ChapterContent = withContext(Dispatchers.IO) {
        val raw = try {
            Http.get("$BASE/ebooks/$seriesId.txt.utf-8").body
        } catch (e: SourceException) {
            if (e.code == 404) Http.get("$BASE/ebooks/$seriesId.txt").body else throw e
        }
        val body = stripBoilerplate(raw)
        if (body.isBlank()) throw SourceException("This book has no readable text.")
        val chapters: List<BookChapter> = TxtParser.parse(body)
        if (chapters.isEmpty()) throw SourceException("This book has no readable text.")
        ChapterContent.Novel(chapters)
    }

    private fun parseList(xml: String, page: Int): Paged<SeriesSummary> {
        val doc = parseXml(xml)
        val root = doc.documentElement
        val total = root.getElementsByTagName("opensearch:totalResults").item(0)?.textContent?.trim()?.toIntOrNull()
        val entries = root.getElementsByTagName("entry")
        val items = mutableListOf<SeriesSummary>()
        for (i in 0 until entries.length) {
            val entry = entries.item(i) as? Element ?: continue
            var bookId: String? = null
            var cover: String? = null
            val links = entry.getElementsByTagName("link")
            for (j in 0 until links.length) {
                val link = links.item(j) as? Element ?: continue
                val href = link.getAttribute("href")
                val rel = link.getAttribute("rel")
                val match = Regex("/ebooks/(\\d+)\\.opds").find(href)
                if (match != null && bookId == null) bookId = match.groupValues[1]
                if (rel == "http://opds-spec.org/image" && href.startsWith("http")) cover = href
            }
            val id = bookId ?: continue // skip "Authors", "Subjects" and social links
            val title = childText(entry, "title").ifBlank { "eBook #$id" }
            val author = firstChildText(childOf(entry, "author"), "name")
            val summary = cleanText(
                (firstChild(entry, "content") ?: firstChild(entry, "summary"))?.textContent,
                360,
            )
            items += SeriesSummary(
                sourceId = info.id,
                id = id,
                title = title,
                coverUrl = cover ?: coverUrl(id),
                author = author,
                subtitle = "Public domain · eBook #$id",
                description = summary,
                kind = SourceKind.NOVEL,
            )
        }
        val start = (page - 1) * PER_PAGE
        val hasMore = if (total != null) start + items.size < total else entries.length >= PER_PAGE
        return Paged(items, hasMore && items.isNotEmpty(), page)
    }

    private fun coverUrl(id: String): String = "$BASE/cache/epub/$id/pg$id.cover.medium.jpg"

    private fun parseXml(xml: String) = try {
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = false
            runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
            runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
        }
        factory.newDocumentBuilder().parse(InputSource(StringReader(xml)))
    } catch (e: Exception) {
        throw SourceException("Project Gutenberg sent a catalog Lorebox couldn't read.")
    }

    private fun childOf(parent: Element?, name: String): Element? = firstChild(parent, name)

    private fun firstChild(parent: Element?, name: String): Element? {
        if (parent == null) return null
        val nodes = parent.childNodes
        for (i in 0 until nodes.length) {
            val node = nodes.item(i)
            if (node is Element && node.tagName == name) return node
        }
        return null
    }

    private fun childText(parent: Element?, name: String): String = firstChild(parent, name)?.textContent?.trim().orEmpty()

    private fun firstChildText(parent: Element?, name: String): String = childText(parent, name)

    private fun stripBoilerplate(raw: String): String {
        val text = raw.replace("\r\n", "\n").replace('\r', '\n')
        val startRe = Regex("\\*\\*\\*\\s*START OF (?:THE|THIS) PROJECT GUTENBERG EBOOK[^\\n]*\\*\\*\\*", RegexOption.IGNORE_CASE)
        val endRe = Regex("\\*\\*\\*\\s*END OF (?:THE|THIS) PROJECT GUTENBERG EBOOK[^\\n]*\\*\\*\\*", RegexOption.IGNORE_CASE)
        val start = startRe.find(text)
        val from = start?.range?.last?.plus(1) ?: 0
        val end = endRe.find(text, from)
        val body = text.substring(from, end?.range?.first ?: text.length).trim()
        return body.ifBlank { text.trim() }
    }

    companion object {
        const val ID = "gutenberg"
        const val TEXT_CHAPTER = "text"
        private const val BASE = "https://www.gutenberg.org"
        private const val PER_PAGE = 25
    }
}
