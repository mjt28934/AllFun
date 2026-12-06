package app.allfun.data.source

import app.allfun.data.db.SourceEntity
import app.allfun.data.model.CatalogPage
import app.allfun.data.model.MediaDetails
import app.allfun.data.model.MediaKind
import app.allfun.data.model.MediaStub
import app.allfun.data.model.SourceType
import app.allfun.data.model.StreamInfo
import app.allfun.data.model.UnitStub
import app.allfun.data.net.Http
import app.allfun.data.net.ImageHeaders
import app.allfun.data.security.SecretStore
import app.allfun.data.net.arr
import app.allfun.data.net.int
import app.allfun.data.net.long
import app.allfun.data.net.obj
import app.allfun.data.net.str
import app.allfun.data.net.strings
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import okhttp3.Headers
import java.net.URLEncoder

/** Talks to a Jellyfin server: browse, detail, episodes and direct-play streams. */
class JellyfinSource(
    private val entity: SourceEntity,
    private val http: Http,
    private val secrets: SecretStore
) : MediaSource() {

    override val id = entity.id
    override val name = entity.name
    override val type = SourceType.VIDEO

    private val config: JellyfinConfig? = runCatching {
        val obj = Json.parseToJsonElement(entity.configJson ?: "{}").jsonObject
        JellyfinConfig(
            base = (obj.str("base") ?: entity.baseUrl ?: "").trimEnd('/'),
            token = secrets.open(obj.str("token").orEmpty()),
            userId = obj.str("userId").orEmpty()
        )
    }.getOrNull()

    data class JellyfinConfig(val base: String, val token: String, val userId: String)

    /** Items requested per catalogue page. Jellyfin's own clients use a similar size. */
    private val pageSize: Int = 60

    private fun headers() = mapOf("X-Emby-Token" to (config?.token ?: ""))

    private fun api(path: String): String = (config?.base ?: "") + path

    private fun imageUrl(itemId: String, tag: String?): String? {
        if (tag.isNullOrBlank()) return null
        val token = config?.token?.takeIf { it.isNotBlank() } ?: return null
        val url = api("/Items/$itemId/Images/Primary?maxHeight=720&tag=$tag")
        // The token travels as a header rather than as `api_key`: URLs end up in logs,
        // cache keys and the player's technical-details text.
        ImageHeaders.register(url, Headers.Builder().add("X-Emby-Token", token).build())
        return url
    }

    // Browse and browsePage differ only in whether the total count is read, so the
    // request and the mapping live in one place and the pair cannot drift apart.
    override suspend fun browse(catalog: String?, page: Int): List<MediaStub> =
        browsePage(catalog, page).items

    /**
     * Jellyfin answers with the total number of items, so the end of the library is
     * known instead of guessed. A server that omits the count falls back to the page
     * size, which is the same rule the other providers use.
     */
    override suspend fun browsePage(catalog: String?, page: Int): CatalogPage {
        val start = page * pageSize
        val url = api(
            "/Items?Recursive=true&IncludeItemTypes=Movie,Series&SortBy=SortName" +
                "&Fields=ProductionYear,ImageTags,Overview&StartIndex=$start&Limit=$pageSize" +
                "&userId=${config?.userId.orEmpty()}"
        )
        val root = http.getJson(url, headers()).jsonObject
        val items = root.arr("Items")?.mapNotNull { element ->
            val item = element.jsonObject
            val itemId = item.str("Id") ?: return@mapNotNull null
            MediaStub(
                key = itemId,
                title = item.str("Name") ?: "Untitled",
                coverUrl = imageUrl(itemId, item.obj("ImageTags")?.str("Primary")),
                subtitle = item.int("ProductionYear")?.toString(),
                description = item.str("Overview")
            )
        } ?: emptyList()
        val total = root.int("TotalRecordCount")
        return if (total != null) {
            CatalogPage(items, hasMore = start + items.size < total)
        } else {
            CatalogPage.of(items, pageSize)
        }
    }

    override suspend fun search(query: String, page: Int): List<MediaStub> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val url = api(
            "/Items?Recursive=true&IncludeItemTypes=Movie,Series&SearchTerm=$encoded" +
                "&Fields=ProductionYear,ImageTags,Overview&Limit=60&StartIndex=${page * 60}" +
                "&userId=${config?.userId.orEmpty()}"
        )
        val root = http.getJson(url, headers()).jsonObject
        return root.arr("Items")?.mapNotNull { element ->
            val item = element.jsonObject
            val itemId = item.str("Id") ?: return@mapNotNull null
            MediaStub(
                key = itemId,
                title = item.str("Name") ?: "Untitled",
                coverUrl = imageUrl(itemId, item.obj("ImageTags")?.str("Primary")),
                subtitle = item.int("ProductionYear")?.toString(),
                description = item.str("Overview")
            )
        } ?: emptyList()
    }

    override suspend fun details(key: String): MediaDetails {
        val url = api("/Items/$key?userId=${config?.userId.orEmpty()}")
        val item = http.getJson(url, headers()).jsonObject
        val isSeries = item.str("Type") == "Series"
        return MediaDetails(
            key = key,
            title = item.str("Name") ?: "Untitled",
            kind = if (isSeries) MediaKind.SERIES else MediaKind.MOVIE,
            author = (item.arr("Studios")?.firstOrNull() as? JsonObject)?.str("Name"),
            description = item.str("Overview"),
            coverUrl = imageUrl(key, item.obj("ImageTags")?.str("Primary")),
            status = null,
            year = item.int("ProductionYear"),
            genres = item.strings("Genres"),
            totalUnits = item.int("ChildCount"),
            unitLabel = if (isSeries) "Episode" else "Video"
        )
    }

    override suspend fun units(key: String): List<UnitStub> {
        val detailUrl = api("/Items/$key?userId=${config?.userId.orEmpty()}")
        val item = http.getJson(detailUrl, headers()).jsonObject
        if (item.str("Type") != "Series") {
            val ticks = item.long("RunTimeTicks") ?: 0L
            return listOf(
                UnitStub(
                    id = key,
                    index = 0,
                    title = item.str("Name") ?: "Feature",
                    url = key,
                    durationMs = ticks / 10_000L
                )
            )
        }
        val url = api("/Shows/$key/Episodes?userId=${config?.userId.orEmpty()}&Fields=Overview")
        val root = http.getJson(url, headers()).jsonObject
        val items = root.arr("Items")?.mapNotNull { it.jsonObject } ?: return emptyList()
        return items.sortedWith(
            compareBy({ it.int("ParentIndexNumber") ?: 0 }, { it.int("IndexNumber") ?: 0 })
        ).mapIndexed { index, episode ->
            val episodeId = episode.str("Id") ?: error("Episode without id")
            val season = episode.int("ParentIndexNumber") ?: 1
            val number = episode.int("IndexNumber") ?: (index + 1)
            UnitStub(
                id = episodeId,
                index = index,
                title = "S%02dE%02d • %s".format(season, number, episode.str("Name") ?: "Episode"),
                season = season,
                number = number.toDouble(),
                url = episodeId,
                durationMs = (episode.long("RunTimeTicks") ?: 0L) / 10_000L
            )
        }
    }

    override suspend fun stream(key: String, unitId: String, payload: String?): StreamInfo? {
        val cfg = config ?: return null
        // `static=true` asks Jellyfin for the file itself; the token goes in the header
        // so it never appears in the URI the player reports on failure.
        val url = "${cfg.base}/Videos/$unitId/stream?static=true"
        return StreamInfo(
            url = url,
            headers = mapOf("X-Emby-Token" to cfg.token)
        )
    }

    /**
     * Direct play first, then a server-side re-encode of the same title.
     *
     * Jellyfin always answered with `static=true`, so a DTS track or a codec the phone has
     * no decoder for produced a silent video with no way out: the player offered "choose
     * another stream", but the server only ever had one. Asking for `stream.mp4` without
     * `static` makes Jellyfin transcode on the fly, and the second entry is only tried when
     * the first really fails, so direct play stays the default and costs nothing.
     */
    override suspend fun streams(
        key: String,
        unitId: String,
        payload: String?
    ): List<StreamInfo> {
        val cfg = config ?: return emptyList()
        val headers = mapOf("X-Emby-Token" to cfg.token)
        val direct = StreamInfo(
            url = "${cfg.base}/Videos/$unitId/stream?static=true",
            headers = headers,
            name = "Direct play"
        )
        // H.264/AAC in MP4 is the combination every Android device decodes in hardware.
        // The bitrate cap keeps a 4K remux from overwhelming a phone's decoder, which is
        // exactly the case that previously played as a black screen.
        val transcoded = StreamInfo(
            url = "${cfg.base}/Videos/$unitId/stream.mp4" +
                "?static=false&Container=mp4&VideoCodec=h264&AudioCodec=aac" +
                "&VideoBitRate=8000000&AudioBitRate=192000&MaxAudioChannels=2",
            headers = headers,
            name = "Transcode (H.264/AAC)",
            transcoded = true
        )
        return listOf(direct, transcoded)
    }
}
