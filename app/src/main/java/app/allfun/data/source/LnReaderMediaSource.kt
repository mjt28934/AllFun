package app.allfun.data.source

import app.allfun.data.db.SourceEntity
import app.allfun.data.extension.NovelPluginHost
import app.allfun.data.model.Catalog
import app.allfun.data.model.MediaDetails
import app.allfun.data.model.MediaKind
import app.allfun.data.model.MediaStub
import app.allfun.data.model.SourceType
import app.allfun.data.model.UnitStub
import org.jsoup.Jsoup
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Adapter that presents one LNReader plugin as an AllFun novel source.
 *
 * The plugin itself lives in `filesDir/lnreader/<id>.js` and is executed by
 * [NovelPluginHost]. Everything here is just shape conversion: LNReader's
 * `NovelItem`/`SourceNovel`/chapter paths become [MediaStub], [MediaDetails] and
 * [UnitStub] values.
 */
class LnReaderMediaSource(
    private val entity: SourceEntity,
    private val host: NovelPluginHost,
    private val pluginFile: File,
    private val pluginId: String
) : MediaSource() {

    override val id = entity.id
    override val name = entity.name
    override val type = SourceType.NOVEL
    override val chaptersAreRemote = true

    private val site = (entity.baseUrl ?: "").trimEnd('/')

    override fun catalogs(): List<Catalog> = listOf(
        Catalog(CATALOG_POPULAR, "Popular"),
        Catalog(CATALOG_LATEST, "Latest")
    )

    /**
     * Runs one plugin operation with this source's bundle installed.
     *
     * The host owns a single WebView and a single plugin scope, so installing the bundle
     * and making the call have to be one atomic step. A per-instance lock was not enough:
     * with two novel sources enabled, the other source could load its plugin between this
     * one's load and its call, so results came from the wrong site.
     */
    private suspend fun <T> onPlugin(block: suspend () -> T): T = host.withPlugin(
        pluginId = pluginId,
        source = {
            if (!pluginFile.exists()) error("Plugin file is missing")
            pluginFile.readText()
        },
        block = block
    )

    override suspend fun browse(catalog: String?, page: Int): List<MediaStub> {
        // Latest is a different feed in LNReader's API. Plugins that only implement
        // popularNovels answer it with nothing, so the shelf is absent instead of being a
        // copy of Popular under a second label.
        val method = if (catalog == CATALOG_LATEST) "latest" else "popular"
        val raw = onPlugin { host.call(method, "[${page.coerceAtLeast(1)}]") }
        return novels(raw)
    }

    override suspend fun search(query: String, page: Int): List<MediaStub> {
        val args = JSONArray().put(query).put(page.coerceAtLeast(1)).toString()
        return novels(onPlugin { host.call("search", args) })
    }

    override suspend fun details(key: String): MediaDetails = detailsOf(key, loadNovel(key))

    override suspend fun units(key: String): List<UnitStub> = chapterStubs(loadNovel(key))

    /**
     * One plugin call answers both the metadata and the chapter list. Calling [details]
     * and then [units] ran `parseNovel` twice for the same novel, which doubled the wait
     * before a book's chapter list appeared.
     */
    override suspend fun bundle(key: String): SourceHub.DetailsBundle {
        val novel = loadNovel(key)
        return SourceHub.DetailsBundle(detailsOf(key, novel), chapterStubs(novel))
    }

    private suspend fun loadNovel(key: String): JSONObject = onPlugin {
        host.toJsonObject(host.call("novel", JSONArray().put(key).toString()))
    }

    private fun detailsOf(key: String, novel: JSONObject): MediaDetails {
        val chapters = novel.optJSONArray("chapters") ?: JSONArray()
        return MediaDetails(
            key = key,
            title = novel.text("name") ?: "Untitled",
            kind = MediaKind.NOVEL,
            author = novel.text("author"),
            artist = novel.text("artist"),
            description = novel.text("summary"),
            coverUrl = absolute(novel.text("cover")),
            status = novel.text("status"),
            genres = (novel.text("genres") ?: "")
                .split(',', ';')
                .map { it.trim() }
                .filter { it.isNotEmpty() },
            totalUnits = chapters.length(),
            unitLabel = "Chapter"
        )
    }

    /** LNReader's chapter array in source order, with the fields the reader needs. */
    private fun chapterStubs(novel: JSONObject): List<UnitStub> {
        val chapters = novel.optJSONArray("chapters") ?: return emptyList()
        val total = chapters.length()
        return (0 until total).mapNotNull { index ->
            val chapter = chapters.optJSONObject(index) ?: return@mapNotNull null
            val path = chapter.text("path") ?: return@mapNotNull null
            val number = if (chapter.has("chapterNumber") && !chapter.isNull("chapterNumber")) {
                chapter.optDouble("chapterNumber")
            } else {
                (total - index).toDouble()
            }
            UnitStub(
                id = path,
                index = index,
                title = chapter.text("name") ?: "Chapter ${index + 1}",
                number = number,
                url = path
            )
        }
    }

    override suspend fun chapterText(key: String, unitId: String): String? {
        val html = chapterBody(key, unitId) ?: return null
        return Jsoup.parse(html).text()
    }

    /**
     * LNReader's `parseChapter` returns HTML, which is what the reader should render.
     * Everything executable is stripped and relative links are made absolute before the
     * fragment reaches the WebView.
     */
    override suspend fun chapterBody(key: String, unitId: String): String? {
        val raw = onPlugin {
            host.call("chapter", JSONArray().put(unitId).toString())
        }
        val html = runCatching { JSONArray("[$raw]").optString(0) }.getOrElse { raw }
        if (html.isBlank()) return null
        return sanitize(html)
    }

    private fun sanitize(raw: String): String {
        val doc = Jsoup.parseBodyFragment(raw)
        doc.select("script, style, noscript, iframe, object, embed").remove()
        doc.select("*").forEach { element ->
            element.attributes().asList().toList().forEach { attribute ->
                val name = attribute.key
                if (name.startsWith("on", ignoreCase = true)) {
                    element.removeAttr(name)
                    return@forEach
                }
                if (name == "href" || name == "src") {
                    if (attribute.value.startsWith("javascript:", ignoreCase = true)) {
                        element.removeAttr(name)
                    } else {
                        absolute(attribute.value)?.let { element.attr(name, it) }
                    }
                }
            }
        }
        return doc.body().html()
    }

    private fun novels(raw: String): List<MediaStub> {
        val array = host.toJsonArray(raw)
        return (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            val path = item.text("path") ?: return@mapNotNull null
            MediaStub(
                key = path,
                title = item.text("name") ?: "Untitled",
                coverUrl = absolute(item.text("cover"))
            )
        }
    }

    /**
     * A text field, treating JSON `null` as absent.
     *
     * Android's `optString` returns the literal string `"null"` for a JSON null, which is
     * not blank: without this, a plugin that omits `artist` made the detail screen say
     * "Art by null", and an absent cover became a URL ending in `/null`.
     */
    private fun JSONObject.text(key: String): String? =
        if (!has(key) || isNull(key)) null else optString(key).takeIf { it.isNotBlank() }

    private fun absolute(path: String?): String? {
        if (path.isNullOrBlank()) return null
        if (path.startsWith("http://") || path.startsWith("https://")) return path
        if (path.startsWith("data:")) return path
        if (site.isEmpty()) return path
        return if (path.startsWith("/")) site + path else "$site/$path"
    }

    private companion object {
        const val CATALOG_POPULAR = "popular"
        const val CATALOG_LATEST = "latest"
    }
}
