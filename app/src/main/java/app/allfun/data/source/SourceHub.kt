package app.allfun.data.source

import android.content.Context
import android.net.Uri
import app.allfun.BuildConfig
import app.allfun.data.TimedLruCache
import app.allfun.data.db.EpisodeDao
import app.allfun.data.db.MediaDao
import app.allfun.data.db.SourceDao
import app.allfun.data.db.SourceEntity
import app.allfun.data.extension.ExtensionManager
import app.allfun.data.extension.NovelPluginHost
import app.allfun.data.model.MediaDetails
import app.allfun.data.model.SourceType
import app.allfun.data.model.StreamInfo
import app.allfun.data.model.UnitStub
import app.allfun.data.net.Http
import app.allfun.data.net.ConnectionClass
import app.allfun.data.net.NetworkState
import app.allfun.data.security.SecretStore
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import app.allfun.data.net.arr
import app.allfun.data.net.obj
import app.allfun.data.net.str
import eu.kanade.tachiyomi.source.CatalogueSource
import eu.kanade.tachiyomi.source.online.HttpSource
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.io.File

/**
 * Creates live [MediaSource] instances from stored rows and installs new sources.
 *
 * Adding a source is deliberately data-driven: a Stremio addon is a URL, a Jellyfin server
 * is a URL + credentials. Nothing executable is downloaded.
 */
class SourceHub(
    private val context: Context,
    private val http: Http,
    private val mediaDao: MediaDao,
    private val episodeDao: EpisodeDao,
    private val sourceDao: SourceDao,
    private val extensions: ExtensionManager,
    private val novelHost: NovelPluginHost,
    private val secrets: SecretStore,
    /** Classifies the current link so stream ordering can follow it. */
    private val network: NetworkState = NetworkState(context.applicationContext)
) {
    private val appContext = context.applicationContext

    /**
     * 0.7 removed local media browsing: AllFun is an entertainment client for installed
     * extensions, not a file browser. The built-in source rows are therefore gone; the
     * cleanup in [AppContainer.bootstrap] removes the rows older versions seeded.
     */
    fun builtIns(): List<SourceEntity> = emptyList()

    suspend fun ensureSeeded() = Unit

    /**
     * Re-registers sources for extension APKs that are on disk but missing from the
     * database. That happens after restoring a backup onto a device that already had
     * extensions installed, or after a database reset: the Extensions screen listed the
     * APKs while the category screens still said "no source". Loading is best-effort so
     * one incompatible extension cannot stop startup.
     */
    suspend fun reconcileInstalledExtensions() {
        val rows = sourceDao.all()
        val byApk = rows.mapNotNull { entity ->
            configApk(entity)?.let { apk -> apk to entity }
        }.groupBy({ it.first }, { it.second })
        extensions.installed().forEach { info ->
            val existing = byApk[info.apk.name].orEmpty()
            when {
                existing.isEmpty() -> runCatching {
                    registerExtension(info, repoUrl = null, version = info.versionName)
                }

                // Extensions installed before 0.21.5 registered every source of a
                // multi-language extension under one repeated name. Only the name is
                // rewritten here: the rows keep the repository, version and enabled
                // state the user already has.
                existing.map { it.name }.distinct().size == existing.size -> Unit

                else -> runCatching { renameAmbiguousSources(info, existing) }
            }
        }
    }

    /**
     * Rewrites the display name of each source an already-registered extension exposes.
     * Used once to repair rows that were all stored under the same repeated name; the
     * names it writes are unique, so the next launch finds nothing left to repair.
     */
    private suspend fun renameAmbiguousSources(
        info: ExtensionManager.ExtensionInfo,
        existing: List<SourceEntity>
    ) {
        val loaded = extensions.load(info)
        val catalogues = loaded.sources.mapNotNull { it as? CatalogueSource }
        val names = sourceDisplayNames(catalogues.map { it.name to it.lang })
        catalogues.forEachIndexed { index, catalogue ->
            val id = "komikku:" + catalogue.id
            val row = existing.firstOrNull { it.id == id } ?: return@forEachIndexed
            if (row.name != names[index]) sourceDao.rename(id, names[index])
        }
    }

    private fun configApk(entity: SourceEntity): String? = runCatching {
        Json.parseToJsonElement(entity.configJson ?: "{}").jsonObject.str("apk")
    }.getOrNull()

    fun instance(entity: SourceEntity): MediaSource? {
        val kind = runCatching {
            Json.parseToJsonElement(entity.configJson ?: "{}").jsonObject.str("kind")
        }.getOrNull()
        return when (kind) {
            "stremio" -> StremioSource(entity, http)
            "jellyfin" -> JellyfinSource(entity, http, secrets)
            "lnreader" -> {
                val config = runCatching {
                    Json.parseToJsonElement(entity.configJson ?: "{}").jsonObject
                }.getOrNull() ?: return null
                val pluginFile = config.str("plugin") ?: return null
                val pluginId = config.str("pluginId") ?: return null
                val file = File(File(appContext.filesDir, "lnreader"), pluginFile)
                if (!file.exists()) return null
                LnReaderMediaSource(entity, novelHost, file, pluginId)
            }
            "komikku" -> {
                val config = runCatching {
                    Json.parseToJsonElement(entity.configJson ?: "{}").jsonObject
                }.getOrNull() ?: return null
                val apk = config.str("apk") ?: return null
                val sourceId = config["sourceId"]?.jsonPrimitive?.longOrNull
                val catalogue = extensions.catalogue(apk, sourceId) ?: return null
                KomikkuMediaSource(entity, catalogue, mediaDao, episodeDao)
            }
            else -> null
        }
    }

    /**
     * Installs a Tachiyomi/Komikku extension APK and registers every manga source it
     * exposes. The APK stays in private storage; only metadata goes into the database.
     */
    suspend fun addExtension(
        uri: Uri,
        repoUrl: String? = null,
        version: String? = null
    ): Result<List<SourceEntity>> = runCatching {
        val info = extensions.install(uri).getOrThrow()
        registerExtension(info, repoUrl, version)
    }

    /** Installs an already-downloaded APK (used by the repository installer). */
    suspend fun addExtension(
        file: File,
        repoUrl: String? = null,
        version: String? = null,
        expectedSigningKey: String? = null
    ): Result<List<SourceEntity>> = runCatching {
        val info = extensions.installFile(file, expectedSigningKey).getOrThrow()
        registerExtension(info, repoUrl, version)
    }

    private suspend fun registerExtension(
        info: ExtensionManager.ExtensionInfo,
        repoUrl: String?,
        version: String?
    ): List<SourceEntity> {
        val loaded = extensions.load(info)
        val catalogues = loaded.sources.mapNotNull { it as? CatalogueSource }
        if (catalogues.isEmpty()) error("That extension contains no manga sources")
        // A multi-language extension repeats one name for every language, so the language
        // goes into the name only where it is what tells two rows apart.
        val names = sourceDisplayNames(catalogues.map { it.name to it.lang })
        val entities = catalogues.mapIndexed { index, catalogue ->
            val entity = SourceEntity(
                id = "komikku:" + catalogue.id,
                type = SourceType.MANGA,
                name = names[index],
                baseUrl = (catalogue as? HttpSource)?.baseUrl,
                configJson = buildJsonObject {
                    put("kind", "komikku")
                    put("apk", info.apk.name)
                    put("sourceId", catalogue.id)
                    put("className", info.className)
                }.toString(),
                builtIn = false,
                repoUrl = repoUrl,
                version = version ?: info.versionName
            )
            sourceDao.upsert(entity)
            entity
        }
        // An update can drop a source the previous version exposed. Leaving that row behind
        // makes it a permanently broken provider in Browse; the library entries stay, so a
        // title whose source vanished still shows the migration path.
        pruneRemovedSources(info.apk.name, entities.mapTo(mutableSetOf()) { it.id })
        return entities
    }

    private suspend fun pruneRemovedSources(apk: String, keep: Set<String>) {
        sourceDao.all().forEach { entity ->
            if (entity.id in keep) return@forEach
            if (configKind(entity) != "komikku") return@forEach
            val config = runCatching {
                Json.parseToJsonElement(entity.configJson ?: "{}").jsonObject
            }.getOrNull() ?: return@forEach
            if (config.str("apk") != apk) return@forEach
            sourceDao.delete(entity.id)
            forgetDetails(entity.id)
            forgetPages(entity.id)
        }
    }

    private fun configKind(entity: SourceEntity): String? = runCatching {
        Json.parseToJsonElement(entity.configJson ?: "{}").jsonObject.str("kind")
    }.getOrNull()

    /**
     * A stable id for a URL-keyed addon or server.
     *
     * 32 bits is not enough to call two URLs distinct when one of them keys a saved
     * login: a birthday collision stops being improbable once a few thousand addons
     * exist, and the failure is silent - the second install overwrites the first source's
     * row. SHA-256 is used from the start now.
     *
     * Existing rows keep the id they already have. The lookup below matches on base URL
     * and kind, so re-adding a server the user already has returns its old id and an
     * upgrade renames nothing; only a genuinely new source gets the longer form.
     */
    private suspend fun stableSourceId(prefix: String, base: String, kind: String): String {
        val existing = sourceDao.all().firstOrNull { entity ->
            entity.baseUrl == base && configKind(entity) == kind
        }
        if (existing != null) return existing.id
        return prefix + sourceIdDigest(base)
    }

    suspend fun sourceFor(sourceId: String): MediaSource? = when (sourceId) {
        SourceIds.LOCAL_NOVEL -> LocalNovelSource(mediaDao, episodeDao)
        SourceIds.LOCAL_MANGA -> LocalMangaSource(
            mediaDao,
            episodeDao,
            File(appContext.filesDir, "books")
        )
        else -> sourceDao.byId(sourceId)?.let { instance(it) }
    }

    /**
     * A Stremio addon with no catalogs is a stream provider (Torrentio and similar). It
     * is installed and queried by [streamFor], but it must not appear in a category feed
     * or be reported as a broken catalogue.
     */
    fun isStreamProviderOnly(entity: SourceEntity): Boolean {
        if (entity.type != SourceType.VIDEO) return false
        val configJson = entity.configJson ?: "{}"
        streamOnlyByConfig.get(configJson)?.let { return it }
        val answer = runCatching {
            val config = Json.parseToJsonElement(configJson).jsonObject
            if (config.str("kind") != "stremio") return@runCatching false
            val manifest = config.obj("manifest") ?: return@runCatching false
            manifest.arr("catalogs").isNullOrEmpty() &&
                StremioManifest.supports(manifest, "stream")
        }.getOrDefault(false)
        streamOnlyByConfig.put(configJson, answer)
        return answer
    }

    /**
     * Resolves a video stream across every installed Stremio addon that accepts the
     * content id. Catalog addons supply the metadata; stream addons such as Torrentio
     * answer requests for another addon's ids, so asking only the item's origin addon
     * would hide every torrent source.
     */
    suspend fun streamFor(
        originSourceId: String,
        key: String,
        unitId: String,
        payload: String?
    ): StreamInfo? = streamsFor(originSourceId, key, unitId, payload).firstOrNull()

    /**
     * Every playable option for a title. Direct HTTP streams come first because they
     * start instantly; torrents follow, preferring 1080p/720p then seed count. The player
     * shows this list when more than one addon or release answers, so an unreachable
     * tracker never leaves the viewer with no alternative.
     */
    suspend fun streamsFor(
        originSourceId: String,
        key: String,
        unitId: String,
        payload: String?,
        preferredSourceId: String? = null
    ): List<StreamInfo> {
        val origin = sourceDao.byId(originSourceId) ?: return emptyList()
        if (origin.type != SourceType.VIDEO) return emptyList()
        val originSource = runCatching { instance(origin) }.getOrNull() ?: return emptyList()

        // Jellyfin and other non-Stremio sources use their own internal ids; querying an
        // IMDb-keyed addon with those would always fail.
        if (originSource !is StremioSource) {
            return originSource.streams(key, unitId, payload)
        }

        val type = key.substringBefore('|', "movie")
        val streamId = payload?.takeIf { it.isNotBlank() } ?: unitId
        val addons = sourceDao.all()
            .filter { it.enabled && it.type == SourceType.VIDEO }
            .mapNotNull { entity ->
                runCatching { instance(entity) }.getOrNull() as? StremioSource
            }
            .filter { it.supportsStreams && it.acceptsStream(type, streamId) }

        val perAddon = collectStreams(addons, key, unitId, payload)

        val unique = perAddon.flatten().distinctBy(::streamIdentity)
        // Ordering follows the connection: a fast unmetered link leads with the highest
        // resolution and prefers a well-seeded swarm, while mobile data leads with small
        // releases and a direct file first, because a swarm may never assemble over
        // tethering. See ConnectionAwareRanking. One order for the whole list, so the
        // release the player starts on is the first one the picker shows; only the addon
        // the viewer picked on the detail page stays grouped ahead of the rest.
        val connection = connectionClass()
        val ranked = unique.sortedWith(ConnectionAwareRanking.comparator(connection))
        val preferredName = preferredSourceId
            ?.let { id -> sourceDao.byId(id)?.name }
        return ranked.partition { it.addonName == preferredName }
            .let { (preferred, rest) -> preferred + rest }
            .take(MAX_STREAMS)
    }

    /**
     * Queries every stream addon concurrently, but does not keep the player waiting for
     * the slowest one. A dead addon used to hold the screen for the full timeout even
     * when a healthy addon had already answered. Results are returned as soon as every
     * addon has answered, or a short grace period after the first non-empty answer.
     */
    private suspend fun collectStreams(
        addons: List<StremioSource>,
        key: String,
        unitId: String,
        payload: String?
    ): List<List<StreamInfo>> = coroutineScope {
        if (addons.isEmpty()) return@coroutineScope emptyList()
        val channel = Channel<List<StreamInfo>>(addons.size)
        val jobs = addons.map { addon ->
            launch {
                val result = withTimeoutOrNull(STREAM_LOOKUP_TIMEOUT_MS) {
                    try {
                        addon.streams(key, unitId, payload)
                    } catch (cancelled: kotlinx.coroutines.CancellationException) {
                        throw cancelled
                    } catch (_: Throwable) {
                        emptyList()
                    }
                } ?: emptyList()
                try {
                    channel.send(result)
                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                    throw cancelled
                } catch (_: Throwable) {
                    // The collector already has enough answers and closed the channel.
                }
            }
        }

        val results = mutableListOf<List<StreamInfo>>()
        val startedAt = System.currentTimeMillis()
        var firstResultAt = 0L
        var received = 0
        while (received < addons.size) {
            val deadline = if (firstResultAt == 0L) {
                startedAt + STREAM_LOOKUP_TIMEOUT_MS
            } else {
                minOf(
                    startedAt + STREAM_LOOKUP_TIMEOUT_MS,
                    firstResultAt + STREAM_RESULT_GRACE_MS
                )
            }
            val remaining = deadline - System.currentTimeMillis()
            if (remaining <= 0L) break
            val batch = withTimeoutOrNull(remaining) { channel.receive() } ?: break
            received++
            if (batch.isNotEmpty()) {
                results += batch
                if (firstResultAt == 0L) firstResultAt = System.currentTimeMillis()
            }
        }
        jobs.forEach { it.cancel() }
        channel.close()
        results
    }

    // ------------------------------------------------------------------ metadata

    /** A detail page and its chapter/episode list, resolved in one lookup. */
    data class DetailsBundle(val details: MediaDetails, val units: List<UnitStub>)

    // The same bounded cache the content layer uses. Each entry is a whole chapter list,
    // so an unbounded map here pinned every title browsed until the process died.
    private val detailsCache =
        TimedLruCache<String, DetailsBundle>(DETAILS_TTL_MS, MAX_CACHED_DETAILS)

    /**
     * Fetches outlive the screen that started them: the category screen navigates away
     * the moment the detail screen appears, and its refresh must still land.
     */
    private val fetchScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val singleFlight = SingleFlight()

    /** Chapter page lists, shared by the reader and downloads. */
    private val pageLists = PageListCache<PageImage>()

    /**
     * Whether a source is a stream-only addon, remembered per config blob.
     *
     * [isStreamProviderOnly] parses the whole stored Stremio manifest, and it is asked for
     * every source on every feed build, search and `onResume`. A manifest only changes when
     * the source row is rewritten, so the answer is keyed by the config JSON itself rather
     * than by id: a reinstall that changes the catalogs produces a new string and therefore
     * a fresh answer, while re-reading the same row costs a map lookup.
     */
    private val streamOnlyByConfig =
        TimedLruCache<String, Boolean>(Long.MAX_VALUE, MAX_MANIFEST_ENTRIES)

    /**
     * A chapter's page URLs, from the source that owns it.
     *
     * The reader and a download can ask for the same chapter at the same time (the reader
     * preloads the next chapter while the downloader starts it), and a provider asked twice
     * for one page list often answers the second call with a failure. [singleFlight] makes
     * them one request, and [pageLists] keeps the answer so reopening a chapter does not
     * repeat the request at all.
     *
     * Returns null when the source itself is gone, and an empty list when the source exists
     * but produced nothing. Callers word those differently, and an empty answer is not
     * cached.
     */
    suspend fun chapterPages(sourceId: String, key: String, unitId: String): List<String>? =
        chapterPageImages(sourceId, key, unitId)?.map { it.url }

    /**
     * The chapter's pages with the headers their source asked for.
     *
     * Sharing one cache with [chapterPages] matters: a download started from the reader
     * must not ask the site for the page list a second time, and the downloader needs the
     * per-page headers that [MediaSource.pages] cannot carry.
     */
    suspend fun chapterPageImages(
        sourceId: String,
        key: String,
        unitId: String
    ): List<PageImage>? {
        val cacheKey = pageCacheKey(sourceId, key, unitId)
        pageLists.get(cacheKey)?.let { return it }
        return singleFlight.run(fetchScope, cacheKey) {
            val source = sourceFor(sourceId) ?: return@run null
            // A failure propagates to every waiter and is never cached; only a real
            // answer is remembered.
            val pages = source.pageImages(key, unitId)
            pageLists.put(cacheKey, pages)
            pages
        }
    }

    private fun pageCacheKey(sourceId: String, key: String, unitId: String): String =
        "$sourceId|$key|$unitId"

    /** The current link's class, with a safe fallback if the platform cannot answer. */
    private fun connectionClass(): ConnectionClass =
        runCatching { network.connectionClass() }.getOrDefault(ConnectionClass.UNKNOWN)

    /**
     * Loads a title's metadata and units from the source that owns it, fanning out across
     * every installed Stremio addon that declares the `meta` resource.
     *
     * Stremio separates catalogues from metadata. A catalogue-only addon (Netflix, HBO Max
     * and similar aggregators) answers `catalog` but not `meta`, so asking only the addon
     * that supplied the card returned an HTML error page. Cinemeta or another meta-capable
     * addon supplies the real detail page in that case, exactly as Stremio itself does.
     * Returns null only when no installed addon can answer; callers keep the cached row.
     */
    suspend fun detailsWithUnits(
        sourceId: String,
        key: String,
        force: Boolean = false
    ): DetailsBundle? {
        val cacheKey = "$sourceId|$key"
        if (!force) detailsCache.get(cacheKey)?.let { return it }

        // Two screens open the same title at once, and an extension rejects a second
        // getMangaUpdate for the same manga while the first is running. Sharing the
        // in-flight lookup means both get the answer instead of one getting a failure.
        return singleFlight.run(fetchScope, cacheKey) {
            // `sourceFor` rather than the DAO row: imports are built-in sources with no row
            // of their own, so a lookup by table alone would make an imported comic fail to
            // refresh even though its files are right there.
            val source = sourceFor(sourceId) ?: return@run null
            val bundle = try {
                if (source !is StremioSource) {
                    source.bundle(key)
                } else {
                    stremioDetails(source, sourceId, key)
                }
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                // Keep the cached row; the screen shows what it already has.
                null
            } ?: return@run null
            detailsCache.put(cacheKey, bundle)
            bundle
        }
    }

    /** Forgets a cached detail page, e.g. after the user removes the addon that served it. */
    fun forgetDetails(sourceId: String) {
        detailsCache.removeIf { it.startsWith("$sourceId|") }
    }

    /** Forgets a source's remembered chapter page lists. */
    fun forgetPages(sourceId: String) {
        pageLists.invalidateSource(sourceId)
    }

    private suspend fun stremioDetails(
        origin: StremioSource,
        originId: String,
        key: String
    ): DetailsBundle? {
        val type = key.substringBefore('|', "movie")
        val metaId = key.substringAfter('|', key)
        val candidates = buildList {
            if (origin.supportsMeta && origin.acceptsMeta(type, metaId)) add(origin)
            sourceDao.all()
                .filter { it.enabled && it.type == SourceType.VIDEO && it.id != originId }
                .mapNotNull { entity ->
                    runCatching { instance(entity) }.getOrNull() as? StremioSource
                }
                .filter { it.supportsMeta && it.acceptsMeta(type, metaId) }
                .forEach(::add)
        }
        if (candidates.isEmpty()) return null

        val answers = coroutineScope {
            candidates.map { addon ->
                async {
                    withTimeoutOrNull(DETAILS_LOOKUP_TIMEOUT_MS) {
                        runCatching { addon.metaBundle(key) }.getOrNull()
                    }
                }
            }.awaitAll()
        }
        // Prefer an answer with an episode list: a film from Cinemeta always includes its
        // single video, while a bare stub would leave the detail screen without a player.
        val best = answers.firstOrNull { it != null && it.hasVideos }
            ?: answers.firstNotNullOfOrNull { it }
            ?: return null
        return DetailsBundle(best.details, best.units)
    }

    private fun streamIdentity(stream: StreamInfo): String {
        val hash = stream.torrent?.magnet
            ?.substringAfter("xt=urn:btih:", "")
            ?.substringBefore('&')
            ?.lowercase()
        return if (hash.isNullOrBlank()) stream.url else "btih:$hash"
    }

    /** Whether the files an extension-backed source needs are still on disk. */
    fun isAvailable(entity: SourceEntity): Boolean {
        val config = runCatching {
            Json.parseToJsonElement(entity.configJson ?: "{}").jsonObject
        }.getOrNull() ?: return true
        return when (config.str("kind")) {
            "lnreader" -> {
                val plugin = config.str("plugin") ?: return false
                File(File(appContext.filesDir, "lnreader"), plugin).isFile
            }
            "komikku" -> {
                val apk = config.str("apk") ?: return false
                extensions.installed().any { it.apk.name == apk }
            }
            else -> true
        }
    }

    /**
     * Imports an LNReader plugin (a single `.js` file) and registers it as a novel
     * source. The script stays in private storage and runs in [NovelPluginHost].
     */
    suspend fun addLnReader(uri: Uri): Result<SourceEntity> = runCatching {
        val source = appContext.contentResolver.openInputStream(uri)?.use { stream ->
            readTextLimited(stream, MAX_PLUGIN_BYTES)
        } ?: error("Could not read that plugin file")
        installLnReader(source, repoUrl = null, version = null)
    }

    /** Reads a picked text file without letting a huge one exhaust the heap. */
    private fun readTextLimited(input: java.io.InputStream, limit: Long): String {
        val output = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        var total = 0L
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            total += read
            if (total > limit) error("That plugin is larger than the 2 MB limit")
            output.write(buffer, 0, read)
        }
        return output.toByteArray().toString(Charsets.UTF_8)
    }

    /**
     * Installs LNReader plugin source text that was already fetched (from a repository or
     * a file picker). The plugin is validated by the sandbox host before anything is
     * written, so a broken or unsupported script never becomes a source row.
     */
    suspend fun installLnReader(
        source: String,
        repoUrl: String? = null,
        version: String? = null
    ): SourceEntity {
        if (source.isBlank()) error("That plugin file is empty")
        val info = novelHost.inspect(source)
        val pluginId = info.optString("id").takeIf { it.isNotBlank() }
            ?: error("That plugin has no id")
        val pluginName = info.optString("name").takeIf { it.isNotBlank() } ?: pluginId
        val site = info.optString("site").trimEnd('/')
        val pluginVersion = version?.takeIf { it.isNotBlank() }
            ?: info.optString("version").takeIf { it.isNotBlank() }

        val directory = File(appContext.filesDir, "lnreader").apply { mkdirs() }
        val fileName = pluginId.replace(Regex("[^A-Za-z0-9._-]"), "_") + ".js"
        File(directory, fileName).writeText(source)

        val config = buildJsonObject {
            put("kind", "lnreader")
            put("plugin", fileName)
            put("pluginId", pluginId)
            put("site", site)
            put("version", pluginVersion)
            put("lang", info.optString("lang"))
        }.toString()

        val entity = SourceEntity(
            id = "lnreader:$pluginId",
            type = SourceType.NOVEL,
            name = pluginName,
            baseUrl = site.ifBlank { null },
            configJson = config,
            builtIn = false,
            repoUrl = repoUrl,
            version = pluginVersion
        )
        sourceDao.upsert(entity)
        return entity
    }

    /** Installs a Stremio addon from its manifest URL (or the addon's base URL). */
    suspend fun addStremio(
        rawUrl: String,
        allowCleartext: Boolean = false
    ): Result<SourceEntity> = runCatching {
        val base = normalize(rawUrl)
        approveCleartextIfConsented(base, allowCleartext)
        http.policy?.requireAllowed(base)
        val manifest = http.getJson("$base/manifest.json").jsonObject
        val name = manifest.str("name") ?: error("That addon has no manifest name")
        val catalogs = manifest.arr("catalogs").orEmpty()
        // Stream-only addons (Torrentio, media fusion) are valid: they answer stream
        // requests for ids supplied by Cinemeta or another catalog addon. Catalog-only
        // aggregators are valid too: cards open through any installed addon with `meta`.
        // Rejecting either kind was why those addons appeared to install and then vanished.
        if (catalogs.isEmpty() && !StremioManifest.supports(manifest, "stream")) {
            error("That addon exposes neither catalogs nor streams")
        }

        // Keep the whole manifest: catalog `extra` declarations decide which request
        // shapes the addon accepts (search, skip, genre), and the stream/subtitle
        // resources decide what the player can do. Flattening loses all of that.
        val config = buildJsonObject {
            put("kind", "stremio")
            put("manifest", manifest)
            put("catalogs", buildJsonArray {
                catalogs.forEach { element ->
                    val cat = element.jsonObject
                    val type = cat.str("type") ?: return@forEach
                    val id = cat.str("id") ?: return@forEach
                    addJsonObject {
                        put("type", type)
                        put("id", id)
                        put("name", cat.str("name") ?: "$type · $id")
                    }
                }
            })
        }.toString()

        val entity = SourceEntity(
            id = stableSourceId("stremio:", base, "stremio"),
            type = SourceType.VIDEO,
            name = name,
            baseUrl = base,
            configJson = config,
            builtIn = false
        )
        sourceDao.upsert(entity)
        entity
    }

    /** Authenticates against Jellyfin and stores the resulting access token. */
    suspend fun addJellyfin(
        rawUrl: String,
        username: String,
        password: String,
        allowCleartext: Boolean = false
    ): Result<SourceEntity> = runCatching {
        val base = normalize(rawUrl)
        approveCleartextIfConsented(base, allowCleartext)
        http.policy?.requireAllowed(base)
        val authHeader =
            """MediaBrowser Client="AllFun", Device="Android", DeviceId="allfun-android", Version="${BuildConfig.VERSION_NAME}""""
        val body = buildJsonObject {
            put("Username", username)
            put("Pw", password)
        }.toString()

        val response = http.postJson(
            "$base/Users/AuthenticateByName",
            body,
            mapOf("X-Emby-Authorization" to authHeader)
        ).jsonObject

        val token = response.str("AccessToken") ?: error("Jellyfin rejected those credentials")
        val userId = response.obj("User")?.str("Id") ?: error("No user returned by Jellyfin")
        val serverName = runCatching {
            http.getJson("$base/System/Info/Public").jsonObject.str("ServerName")
        }.getOrNull()?.takeIf { it.isNotBlank() } ?: "Jellyfin"

        val config = buildJsonObject {
            put("kind", "jellyfin")
            put("base", base)
            put("token", secrets.seal(token))
            put("userId", userId)
        }.toString()

        val entity = SourceEntity(
            id = stableSourceId("jellyfin:", base, "jellyfin"),
            type = SourceType.VIDEO,
            name = serverName,
            baseUrl = base,
            configJson = config,
            builtIn = false
        )
        sourceDao.upsert(entity)
        entity
    }

    suspend fun remove(sourceId: String) {
        if (builtIns().any { it.id == sourceId }) return
        val entity = sourceDao.byId(sourceId) ?: return
        sourceDao.delete(sourceId)
        forgetDetails(sourceId)
        forgetPages(sourceId)
        val config = runCatching {
            Json.parseToJsonElement(entity.configJson ?: "{}").jsonObject
        }.getOrNull() ?: return
        if (config.str("kind") == "komikku") {
            val apk = config.str("apk") ?: return
            val stillUsed = sourceDao.all().any { entity ->
                configKind(entity) == "komikku" && runCatching {
                    Json.parseToJsonElement(entity.configJson ?: "{}").jsonObject.str("apk")
                }.getOrNull() == apk
            }
            if (!stillUsed) extensions.remove(apk)
        } else if (config.str("kind") == "lnreader") {
            val plugin = config.str("plugin") ?: return
            val stillUsed = sourceDao.all().any { entity ->
                configKind(entity) == "lnreader" && runCatching {
                    Json.parseToJsonElement(entity.configJson ?: "{}").jsonObject.str("plugin")
                }.getOrNull() == plugin
            }
            if (!stillUsed) File(File(appContext.filesDir, "lnreader"), plugin).delete()
        }
    }

    /**
     * The user explicitly ticked "use unencrypted HTTP" for this server. Approval is per
     * host and persisted; the policy still refuses plain HTTP for every other address,
     * and this is the only place an approval can be granted.
     */
    private fun approveCleartextIfConsented(base: String, allowCleartext: Boolean) {
        if (!allowCleartext) return
        if (!base.startsWith("http://", ignoreCase = true)) return
        val host = base.toHttpUrlOrNull()?.host ?: return
        http.policy?.approveCleartext(host)
    }

    private fun normalize(raw: String): String {
        var value = raw.trim().trimEnd('/')
        // Stremio install links look like stremio://host/manifest.json or
        // stremio:https://host/manifest.json; both point at an HTTPS addon.
        value = value.removePrefix("stremio:").removePrefix("stremio://")
        if (value.startsWith("//")) value = "https:$value"
        if (!value.startsWith("http://") && !value.startsWith("https://")) {
            value = "https://$value"
        }
        if (value.endsWith("/manifest.json")) value = value.removeSuffix("/manifest.json")
        return value
    }

    private companion object {
        /** Upper bound for one addon; a dead addon must not stall the player. */
        const val STREAM_LOOKUP_TIMEOUT_MS = 8_000L

        /** After the first answer, give the remaining addons this long to join in. */
        const val STREAM_RESULT_GRACE_MS = 3_000L

        /** Metadata addons answer in a second or two; do not hold the screen on a dead one. */
        const val DETAILS_LOOKUP_TIMEOUT_MS = 12_000L
        const val DETAILS_TTL_MS = 5 * 60_000L

        /** Enough alternatives to escape a dead tracker without an endless picker. */
        const val MAX_STREAMS = 60

        /**
         * Detail pages kept in memory. Each one carries the title's whole chapter list, so
         * this is deliberately smaller than the page-list cache: 32 titles is far more than
         * a reader moves between in one session, and past that the LRU drops the oldest.
         */
        const val MAX_CACHED_DETAILS = 32

        /** Parsed manifests kept for stream-only detection; one per installed addon. */
        const val MAX_MANIFEST_ENTRIES = 256

        /** A picked LNReader plugin is a small script; anything larger is not one. */
        const val MAX_PLUGIN_BYTES = 2L * 1024 * 1024
    }
}

/**
 * Sixteen bytes of SHA-256 rendered as hex: 128 bits, and short enough to read in a log.
 *
 * This is the id of a URL-keyed addon or server. `String.hashCode()` gave 32 bits, which
 * is not enough to call two URLs distinct once one of them keys a saved Jellyfin login: a
 * collision silently replaces the other source's row. Existing rows keep the id they
 * already have, because [SourceHub] looks a server up by base URL first, so an upgrade
 * renames nothing.
 *
 * Top-level and internal rather than a companion member so a unit test can pin the
 * behaviour from plain JVM code without widening the visibility of every other constant.
 */
internal fun sourceIdDigest(value: String, bytes: Int = 16): String {
    val digest = java.security.MessageDigest.getInstance("SHA-256")
        .digest(value.toByteArray(Charsets.UTF_8))
    return digest.take(bytes).joinToString("") { "%02x".format(it) }
}
