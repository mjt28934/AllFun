package com.lorebox.app.data.source

import com.lorebox.app.data.ChapterContent
import com.lorebox.app.data.ChapterSummary
import com.lorebox.app.data.NoStreamsException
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
import com.lorebox.app.data.net.Http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Client for the Stremio addon protocol (https://github.com/Stremio/stremio-addon-sdk).
 *
 * Supported: catalog browsing/search, meta (videos become episodes) and streams whose
 * `url` is a direct HTTP(S) video or HLS link. Torrent (`infoHash`) and YouTube (`ytId`)
 * streams are listed with an explanation instead of being played, and `externalUrl`
 * entries open in the browser.
 */
class StremioAddonSource(
    manifestUrl: String,
    manifest: StremioManifest,
) : Source {
    val manifestUrl: String = manifestUrl
    val manifest: StremioManifest = manifest
    private val base: String = baseOf(manifestUrl)

    override val info = SourceInfo(
        id = "stremio:${manifest.id}",
        name = manifest.name,
        kind = SourceKind.FILM,
        description = manifest.description,
        version = manifest.version,
        origin = SourceOrigin.STREMIO,
        homepage = manifestUrl,
    )

    private val catalogs: List<StremioCatalog> = manifest.catalogs.filter { it.type in VIDEO_TYPES }

    // Catalogs that share a name across types (e.g. "Popular" for movies and for series) get a type suffix so the tabs stay distinguishable.
    override val sections: List<SectionInfo> = run {
        val nameCounts = catalogs.groupingBy { it.name.trim().lowercase() }.eachCount()
        catalogs.map { catalog ->
            val baseName = catalog.name.ifBlank { catalog.id }
            val label = if ((nameCounts[catalog.name.trim().lowercase()] ?: 0) > 1) "$baseName · ${typeLabel(catalog.type)}" else baseName
            SectionInfo(sectionId(catalog), label)
        }
    }

    private fun typeLabel(type: String): String = when (type.lowercase()) {
        "movie" -> "Movies"
        "series" -> "Series"
        else -> type.replaceFirstChar { it.uppercase() }
    }

    private val nextSkip = java.util.concurrent.ConcurrentHashMap<String, Int>()

    override suspend fun browse(section: String, page: Int): Paged<SeriesSummary> = withContext(Dispatchers.IO) {
        val catalog = catalogs.firstOrNull { sectionId(it) == section } ?: catalogs.firstOrNull()
            ?: return@withContext Paged(emptyList(), false, page)
        val skip = if (page <= 1) 0 else nextSkip["$section#${page - 1}"] ?: ((page - 1) * 20)
        val url = if (skip == 0) {
            "$base/catalog/${Http.encode(catalog.type)}/${Http.encode(catalog.id)}.json"
        } else {
            "$base/catalog/${Http.encode(catalog.type)}/${Http.encode(catalog.id)}/skip=$skip.json"
        }
        val metas = fetchMetas(url, catalog.type)
        nextSkip["$section#$page"] = skip + metas.size
        Paged(metas, hasMore = metas.isNotEmpty(), page = page)
    }

    override suspend fun search(query: String, page: Int): Paged<SeriesSummary> = withContext(Dispatchers.IO) {
        val q = query.trim()
        if (q.isEmpty() || page > 1) return@withContext Paged(emptyList(), false, page)
        val searchable = catalogs.filter { it.searchable }.ifEmpty { return@withContext Paged(emptyList(), false, page) }
        val seen = HashSet<String>()
        val merged = mutableListOf<SeriesSummary>()
        var lastError: SourceException? = null
        var anyOk = false
        for (catalog in searchable) {
            val url = "$base/catalog/${Http.encode(catalog.type)}/${Http.encode(catalog.id)}/search=${Http.encode(q)}.json"
            try {
                val metas = fetchMetas(url, catalog.type)
                anyOk = true
                for (meta in metas) if (seen.add(meta.id)) merged += meta
                if (merged.size >= 60) break
            } catch (e: SourceException) {
                lastError = e
            }
        }
        if (!anyOk && lastError != null) throw lastError
        Paged(merged, hasMore = false, page = page)
    }

    override suspend fun detail(seriesId: String): SeriesDetail = withContext(Dispatchers.IO) {
        val type = seriesId.substringBefore(':', "movie")
        val metaId = seriesId.substringAfter(':', seriesId)
        val root = runCatching { Http.get("$base/meta/${Http.encode(type)}/${encodeId(metaId)}.json").json() }.getOrNull()
        val meta = root?.optJSONObject("meta")
            ?: throw SourceException("${manifest.name} doesn't return details for this item (it may only offer streams).")
        val name = meta.optString("name", "").ifBlank { metaId }
        val description = cleanText(firstString(meta.opt("description")), 1400)
        val videos = meta.optJSONArray("videos") ?: JSONArray()
        val chapters = buildList {
            for (i in 0 until videos.length()) {
                val video = videos.optJSONObject(i) ?: continue
                val videoId = video.optString("id", "").takeIf { it.isNotBlank() } ?: continue
                val season = video.optInt("season", -1)
                val episode = video.optInt("episode", -1)
                val number = when {
                    season > 0 && episode > 0 -> "S${season}E$episode"
                    episode > 0 -> "Ep. $episode"
                    season > 0 -> "Season $season"
                    else -> ""
                }
                add(
                    ChapterSummary(
                        id = videoId,
                        title = video.optString("title", "").ifBlank { video.optString("name", "").ifBlank { "Episode ${i + 1}" } },
                        number = number,
                        group = video.optString("released", "").take(10),
                        publishedAt = 0L,
                    ),
                )
            }
            if (isEmpty()) {
                add(ChapterSummary(id = metaId, title = "Watch", group = if (type == "series") "Series" else "Film"))
            }
        }
        SeriesDetail(
            summary = SeriesSummary(
                sourceId = info.id,
                id = seriesId,
                title = name,
                coverUrl = meta.optString("poster", "").ifBlank { meta.optString("logo", "") }.takeIf { it.startsWith("http") || it.startsWith("/") }?.let { Http.resolve(base, it) },
                author = firstString(meta.opt("director")),
                subtitle = subtitleFor(meta, type),
                description = description.take(400),
                kind = SourceKind.FILM,
            ),
            description = description,
            author = firstString(meta.opt("director")),
            status = if (type == "series") "Series" else "Film",
            year = meta.optString("releaseInfo", "").take(4).takeIf { it.all(Char::isDigit) && it.length == 4 }.orEmpty(),
            genres = stringList(meta.opt("genres")).take(5),
            chapters = chapters,
        )
    }

    override suspend fun chapter(seriesId: String, chapterId: String): ChapterContent = withContext(Dispatchers.IO) {
        val type = seriesId.substringBefore(':', "movie")
        val root = try {
            Http.get("$base/stream/${Http.encode(type)}/${encodeId(chapterId)}.json").json()
        } catch (e: SourceException) {
            // Catalog-only addons (e.g. Cinemeta) have no /stream/ endpoint or nothing under it.
            if (e.code == 404) {
                throw NoStreamsException("${manifest.name} doesn't provide streams for this video — it's a catalog add-on for browsing. Add a streaming add-on that serves direct video links to watch it.")
            }
            throw e
        }
        val streams = root.optJSONArray("streams") ?: JSONArray()
        val options = buildList {
            for (i in 0 until streams.length()) {
                val stream = streams.optJSONObject(i) ?: continue
                val label = stream.optString("name", "").ifBlank { manifest.name }
                val detail = cleanText(stream.optString("title", stream.optString("description", "")), 160)
                val url = stream.optString("url", "")
                val external = stream.optString("externalUrl", "")
                val hints = stream.optJSONObject("behaviorHints")
                val headers = hints?.optJSONObject("proxyHeaders")?.optJSONObject("request").let(::headerMap)
                when {
                    url.startsWith("http://", true) || url.startsWith("https://", true) -> add(
                        StreamOption(url = url, label = label, detail = detail, headers = headers),
                    )
                    external.startsWith("http://", true) || external.startsWith("https://", true) -> add(
                        StreamOption(
                            url = "",
                            label = label,
                            detail = detail.ifBlank { "Plays on an external website" },
                            externalUrl = external,
                            unsupportedReason = "Opens in your browser",
                        ),
                    )
                    stream.optString("ytId", "").isNotBlank() -> add(
                        StreamOption(url = "", label = label, detail = detail, unsupportedReason = "YouTube streams aren't supported"),
                    )
                    stream.optString("infoHash", "").isNotBlank() -> add(
                        StreamOption(url = "", label = label, detail = detail, unsupportedReason = "Torrent streams aren't supported — Lorebox plays direct links only"),
                    )
                    else -> {}
                }
            }
        }.sortedBy { if (it.playable) 0 else 1 }
        if (options.isEmpty()) throw NoStreamsException("${manifest.name} returned no playable streams for this video.")
        ChapterContent.Film(options)
    }

    private fun fetchMetas(url: String, type: String): List<SeriesSummary> {
        val root = Http.get(url).json()
        val metas = root.optJSONArray("metas") ?: return emptyList()
        return buildList {
            for (i in 0 until metas.length()) {
                val meta = metas.optJSONObject(i) ?: continue
                val id = meta.optString("id", "").takeIf { it.isNotBlank() } ?: continue
                val metaType = meta.optString("type", "").ifBlank { type }.takeIf { it in VIDEO_TYPES } ?: type
                add(
                    SeriesSummary(
                        sourceId = info.id,
                        id = "$metaType:$id",
                        title = meta.optString("name", "").ifBlank { id },
                        coverUrl = meta.optString("poster", "").ifBlank { meta.optString("logo", "") }.takeIf { it.isNotBlank() }?.let { Http.resolve(base, it) },
                        subtitle = subtitleFor(meta, metaType),
                        description = cleanText(firstString(meta.opt("description")), 400),
                        kind = SourceKind.FILM,
                    ),
                )
            }
        }
    }

    private fun subtitleFor(meta: JSONObject, type: String): String {
        val parts = mutableListOf<String>()
        if (type == "series") parts += "Series"
        val release = meta.optString("releaseInfo", "").trim()
        if (release.isNotBlank()) parts += release
        val rating = meta.optString("imdbRating", "").trim()
        if (rating.isNotBlank()) parts += "★ $rating"
        return parts.joinToString(" · ")
    }

    private fun headerMap(obj: JSONObject?): Map<String, String> {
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

    private fun firstString(value: Any?): String = when (value) {
        null, JSONObject.NULL -> ""
        is JSONArray -> (0 until value.length()).asSequence().map { firstString(value.opt(it)) }.firstOrNull { it.isNotBlank() }.orEmpty()
        else -> value.toString().trim()
    }

    private fun stringList(value: Any?): List<String> = when (value) {
        null, JSONObject.NULL -> emptyList()
        is JSONArray -> (0 until value.length()).mapNotNull { i -> firstString(value.opt(i)).takeIf { it.isNotBlank() } }
        else -> value.toString().split(",").map { it.trim() }.filter { it.isNotBlank() }
    }

    /** Meta/video ids can contain ':' (e.g. "tt123:1:2"); keep those literal in the path. */
    private fun encodeId(id: String): String = id.split("/").joinToString("/") { Http.encode(it).replace("+", "%20") }

    private fun sectionId(catalog: StremioCatalog): String = "${catalog.type}|${catalog.id}"

    companion object {
        private val VIDEO_TYPES = setOf("movie", "series")

        fun baseOf(manifestUrl: String): String {
            val trimmed = manifestUrl.trim().trimEnd('/')
            return if (trimmed.endsWith("/manifest.json")) trimmed.removeSuffix("/manifest.json") else trimmed
        }
    }
}

data class StremioCatalog(
    val type: String,
    val id: String,
    val name: String,
    val searchable: Boolean,
)

data class StremioManifest(
    val id: String,
    val name: String,
    val description: String,
    val version: String,
    val types: List<String>,
    val catalogs: List<StremioCatalog>,
    val resources: List<String>,
    val idPrefixes: List<String>,
) {
    companion object {
        fun parse(obj: JSONObject, url: String): StremioManifest {
            val id = obj.optString("id", "").trim()
            if (id.isEmpty()) throw SourceException("That URL isn't a Stremio addon: manifest.json has no id.")
            val types = obj.optJSONArray("types")?.let { array -> (0 until array.length()).mapNotNull { array.optString(it, "").takeIf(String::isNotBlank) } }.orEmpty()
            val catalogs = buildList {
                val array = obj.optJSONArray("catalogs") ?: JSONArray()
                for (i in 0 until array.length()) {
                    val cat = array.optJSONObject(i) ?: continue
                    val type = cat.optString("type", "")
                    val catId = cat.optString("id", "")
                    if (type.isBlank() || catId.isBlank()) continue
                    val extra = cat.opt("extra")
                    var searchable = false
                    var needsUnsupportedExtra = false
                    fun noteExtra(name: String, required: Boolean) {
                        when {
                            name.isBlank() -> {}
                            name == "search" -> searchable = true
                            // "skip" is how catalogs page; anything else that is required (a genre, a
                            // year, a list of ids…) can't be supplied, so the catalog is left out.
                            required && name != "skip" -> needsUnsupportedExtra = true
                        }
                    }
                    when (extra) {
                        is JSONArray -> {
                            for (j in 0 until extra.length()) {
                                val e = extra.optJSONObject(j) ?: continue
                                noteExtra(e.optString("name", ""), e.optBoolean("isRequired", false))
                            }
                        }
                        is JSONObject -> {
                            val keys = extra.keys()
                            while (keys.hasNext()) {
                                val key = keys.next()
                                noteExtra(key, extra.optJSONObject(key)?.optBoolean("isRequired", false) == true)
                            }
                        }
                    }
                    cat.optJSONArray("extraRequired")?.let { required ->
                        for (j in 0 until required.length()) noteExtra(required.optString(j, ""), true)
                    }
                    if (needsUnsupportedExtra) continue
                    add(StremioCatalog(type = type, id = catId, name = cat.optString("name", "").ifBlank { catId }, searchable = searchable))
                }
            }
            val resources = buildList {
                val array = obj.optJSONArray("resources") ?: JSONArray()
                for (i in 0 until array.length()) {
                    when (val item = array.opt(i)) {
                        is JSONObject -> item.optString("name", "").takeIf { it.isNotBlank() }?.let(::add)
                        is String -> if (item.isNotBlank()) add(item)
                    }
                }
            }
            val idPrefixes = obj.optJSONArray("idPrefixes")?.let { array ->
                (0 until array.length()).mapNotNull { array.optString(it, "").takeIf(String::isNotBlank) }
            }.orEmpty()
            return StremioManifest(
                id = id,
                name = obj.optString("name", "").trim().ifBlank { id },
                description = cleanText(obj.optString("description", ""), 600),
                version = obj.optString("version", ""),
                types = types,
                catalogs = catalogs,
                resources = resources,
                idPrefixes = idPrefixes,
            )
        }
    }
}
