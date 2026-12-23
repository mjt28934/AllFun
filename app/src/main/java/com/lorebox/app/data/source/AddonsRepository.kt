package com.lorebox.app.data.source

import android.content.Context
import com.lorebox.app.data.SourceException
import com.lorebox.app.data.net.Http
import com.lorebox.app.data.source.komikku.KomikkuExtension
import com.lorebox.app.data.source.komikku.KomikkuRuntime
import com.lorebox.app.data.source.komikku.KomikkuSourceAdapter
import com.lorebox.app.data.source.komikku.KomikkuStore
import com.lorebox.app.data.source.lnreader.LnReaderPlugin
import com.lorebox.app.data.source.lnreader.LnReaderRuntime
import com.lorebox.app.data.source.lnreader.LnReaderSourceAdapter
import com.lorebox.app.data.source.lnreader.LnReaderStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * A user-installed source: a Stremio addon (by manifest URL), a Lorebox plugin (by base URL),
 * a Komikku-format extension package (by package name) or an LNReader-format novel plugin.
 * The raw manifest is kept so the source can be rebuilt at startup without the network.
 */
data class InstalledAddon(
    val key: String,
    /** "stremio", "plugin", "komikku" or "lnreader". */
    val type: String,
    val url: String,
    val id: String,
    val name: String,
    val version: String = "",
    val kind: String = "",
    val description: String = "",
    val manifestJson: String = "",
    val installedAt: Long = 0L,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("key", key)
        put("type", type)
        put("url", url)
        put("id", id)
        put("name", name)
        put("version", version)
        put("kind", kind)
        put("description", description)
        put("manifestJson", manifestJson)
        put("installedAt", installedAt)
    }

    companion object {
        fun fromJson(obj: JSONObject) = InstalledAddon(
            key = obj.optString("key"),
            type = obj.optString("type"),
            url = obj.optString("url"),
            id = obj.optString("id"),
            name = obj.optString("name"),
            version = obj.optString("version", ""),
            kind = obj.optString("kind", ""),
            description = obj.optString("description", ""),
            manifestJson = obj.optString("manifestJson", ""),
            installedAt = obj.optLong("installedAt", 0L),
        )
    }
}

class AddonsRepository(context: Context) {
    private val appContext = context.applicationContext
    private val file = File(appContext.filesDir, "addons.json")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()

    private val _addons = MutableStateFlow<List<InstalledAddon>>(emptyList())
    val addons: StateFlow<List<InstalledAddon>> = _addons.asStateFlow()

    private val _loadErrors = MutableStateFlow<Map<String, String>>(emptyMap())

    /** Why an installed add-on couldn't be turned into a working source, keyed by add-on key. */
    val loadErrors: StateFlow<Map<String, String>> = _loadErrors.asStateFlow()

    init {
        load()
    }

    private fun load() {
        if (!file.exists()) return
        runCatching {
            val root = JSONObject(file.readText(Charsets.UTF_8))
            val array = root.optJSONArray("addons") ?: JSONArray()
            val loaded = buildList {
                for (i in 0 until array.length()) {
                    array.optJSONObject(i)?.let { add(InstalledAddon.fromJson(it)) }
                }
            }
            _addons.value = loaded
        }
    }

    private fun persist(snapshot: List<InstalledAddon>) {
        runCatching {
            val root = JSONObject().apply {
                put("version", 1)
                put("addons", JSONArray().apply { snapshot.forEach { put(it.toJson()) } })
            }
            val temp = File(appContext.filesDir, "addons.json.tmp")
            temp.writeText(root.toString(), Charsets.UTF_8)
            Files.move(temp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    }

    private fun save(list: List<InstalledAddon>) {
        _addons.value = list
        scope.launch { mutex.withLock { persist(_addons.value) } }
    }

    /**
     * Installs whatever lives at [rawUrl]: a Stremio addon manifest URL or a Lorebox
     * plugin base URL. The manifest is fetched now so mistakes surface immediately.
     */
    suspend fun install(rawUrl: String): InstalledAddon = withContext(Dispatchers.IO) {
        val trimmed = rawUrl.trim()
        if (!trimmed.startsWith("http://", true) && !trimmed.startsWith("https://", true)) {
            throw SourceException("Enter the addon's address starting with http:// or https://")
        }
        val manifestUrl = if (trimmed.endsWith("/manifest.json")) trimmed else trimmed.trimEnd('/') + "/manifest.json"
        val body = try {
            Http.get(manifestUrl).body
        } catch (e: SourceException) {
            throw SourceException("Couldn't find an addon manifest at that address. Check the link and that it loads in a browser.")
        }
        val json = runCatching { JSONObject(body) }.getOrElse {
            throw SourceException("That address answered, but not with an addon manifest (manifest.json).")
        }
        val kindRaw = json.optString("kind", "").lowercase()
        val addon = when {
            kindRaw in setOf("comic", "novel", "film") -> {
                val manifest = PluginManifest.parse(json)
                InstalledAddon(
                    key = "plugin:${manifest.id}",
                    type = "plugin",
                    url = PluginSource.normalizeBase(manifestUrl),
                    id = manifest.id,
                    name = manifest.name,
                    version = manifest.version,
                    kind = manifest.kind.key,
                    description = manifest.description,
                    manifestJson = json.toString(),
                    installedAt = System.currentTimeMillis(),
                )
            }
            json.has("types") || json.has("catalogs") || json.has("resources") -> {
                val manifest = StremioManifest.parse(json, manifestUrl)
                InstalledAddon(
                    key = "stremio:${manifest.id}",
                    type = "stremio",
                    url = manifestUrl,
                    id = manifest.id,
                    name = manifest.name,
                    version = manifest.version,
                    kind = "film",
                    description = manifest.description,
                    manifestJson = json.toString(),
                    installedAt = System.currentTimeMillis(),
                )
            }
            else -> throw SourceException("That manifest.json isn't a Stremio addon or a Lorebox plugin.")
        }
        val updated = _addons.value.filterNot { it.key == addon.key } + addon
        save(updated)
        addon
    }

    fun remove(key: String) {
        val target = _addons.value.firstOrNull { it.key == key }
        save(_addons.value.filterNot { it.key == key })
        _loadErrors.update { it - key }
        when (target?.type) {
            // Delete the extension's APK and unload it from memory off the main thread.
            KomikkuStore.TYPE -> scope.launch { runCatching { KomikkuRuntime.remove(target.id) } }
            // Delete the plugin's script and saved data.
            LnReaderStore.TYPE -> scope.launch { runCatching { LnReaderRuntime.remove(target.id) } }
        }
    }

    /**
     * Downloads and installs a Komikku-format extension package from the store. The APK is
     * saved to app storage, loaded once to make sure it runs, and recorded so its sources
     * appear on Home and in Search. Throws [SourceException] with a readable message on failure.
     */
    suspend fun installKomikku(extension: KomikkuExtension): InstalledAddon = withContext(Dispatchers.IO) {
        val pkg = extension.packageName.trim()
        if (!PACKAGE_NAME.matches(pkg)) throw SourceException("This extension has an invalid package name.")
        KomikkuRuntime.install(appContext)
        // Drop any previous copy first so its APK file can be replaced.
        KomikkuRuntime.unload(pkg)
        val target = KomikkuRuntime.apkFile(pkg)
        try {
            Http.download(extension.apkUrl, target, timeoutMs = 90_000)
        } catch (e: SourceException) {
            throw SourceException("Couldn't download ${extension.name}: ${e.message}")
        }
        val meta = KomikkuRuntime.readApkMeta(target)
        if (meta == null || meta.packageName != pkg) {
            runCatching { target.delete() }
            throw SourceException("The downloaded file isn't the ${extension.name} extension package. Try again later.")
        }
        val loaded = try {
            KomikkuRuntime.load(pkg)
        } catch (e: SourceException) {
            KomikkuRuntime.remove(pkg)
            throw e
        }
        val addon = InstalledAddon(
            key = KomikkuStore.key(pkg),
            type = KomikkuStore.TYPE,
            url = extension.apkUrl,
            id = pkg,
            name = extension.name,
            version = loaded.versionName.ifBlank { extension.versionName },
            kind = "comic",
            description = describeKomikku(extension, loaded.sources.map { it.name }),
            manifestJson = extension.toManifestJson(),
            installedAt = System.currentTimeMillis(),
        )
        val updated = _addons.value.filterNot { it.key == addon.key } + addon
        save(updated)
        addon
    }

    /**
     * Downloads an LNReader-format novel plugin from the public plugin repository, starts it once
     * to make sure it runs, and records it so it shows up as a novel source on Home. Throws
     * [SourceException] with a readable message on failure.
     */
    suspend fun installLnReader(plugin: LnReaderPlugin): InstalledAddon = withContext(Dispatchers.IO) {
        val id = plugin.id.trim()
        if (!LnReaderStore.VALID_ID.matches(id) || !plugin.url.startsWith("https://", ignoreCase = true)) {
            throw SourceException("This catalog entry doesn't have a downloadable plugin script.")
        }
        LnReaderRuntime.install(appContext)
        val code = try {
            Http.get(plugin.url, timeoutMs = 45_000).body
        } catch (e: SourceException) {
            throw SourceException("Couldn't download ${plugin.name}: ${e.message}")
        }
        if (code.isBlank() || !code.contains("default")) {
            throw SourceException("The downloaded file isn't the ${plugin.name} plugin script. Try again later.")
        }
        LnReaderRuntime.savePlugin(id, code)
        val info = try {
            LnReaderRuntime.info(id)
        } catch (e: Throwable) {
            LnReaderRuntime.remove(id)
            throw e
        }
        val manifest = JSONObject()
            .put("id", id)
            .put("name", plugin.name)
            .put("site", plugin.site)
            .put("lang", plugin.lang)
            .put("version", info.optString("version").ifBlank { plugin.version })
            .put("iconUrl", plugin.iconUrl)
            .put("url", plugin.url)
        val addon = InstalledAddon(
            key = LnReaderStore.key(id),
            type = LnReaderStore.TYPE,
            url = plugin.site.ifBlank { plugin.url },
            id = id,
            name = info.optString("name").trim().ifBlank { plugin.name },
            version = info.optString("version").trim().ifBlank { plugin.version },
            kind = "novel",
            description = "${plugin.languageLabel} novel source · ${Http.host(plugin.site.ifBlank { plugin.url })}",
            manifestJson = manifest.toString(),
            installedAt = System.currentTimeMillis(),
        )
        val updated = _addons.value.filterNot { it.key == addon.key } + addon
        save(updated)
        addon
    }

    private fun describeKomikku(extension: KomikkuExtension, sourceNames: List<String>): String {
        val distinct = sourceNames.distinct()
        val namesPart = when {
            sourceNames.size <= 3 -> sourceNames.joinToString(", ")
            distinct.size <= 3 -> "${distinct.joinToString(", ")} (${sourceNames.size} sources)"
            else -> "${sourceNames.size} sources"
        }
        return "$namesPart · ${extension.repo}"
    }

    /** Rebuilds a runnable [Source] from the stored manifest, or null if it can't be parsed. */
    fun buildSource(addon: InstalledAddon): Source? = runCatching {
        if (addon.manifestJson.isBlank()) return null
        val json = JSONObject(addon.manifestJson)
        when (addon.type) {
            "plugin" -> PluginSource(addon.url, PluginManifest.parse(json))
            "stremio" -> StremioAddonSource(addon.url, StremioManifest.parse(json, addon.url))
            else -> null
        }
    }.getOrNull()

    /**
     * Rebuilds every runnable [Source] an installed add-on provides. Extension packages can
     * contribute several sources; everything else contributes at most one.
     */
    fun buildSources(addon: InstalledAddon): List<Source> {
        when (addon.type) {
            KomikkuStore.TYPE -> return try {
                val ext = KomikkuRuntime.load(addon.id)
                val sources = ext.sources.map { source -> KomikkuSourceAdapter(addon.id, ext, source) }
                clearLoadError(addon.key)
                sources
            } catch (e: SourceException) {
                recordLoadError(addon.key, e.message ?: "This extension couldn't be loaded on this device.")
                emptyList()
            } catch (t: Throwable) {
                recordLoadError(addon.key, "This extension couldn't be loaded on this device. Try installing it again from the store.")
                emptyList()
            }

            LnReaderStore.TYPE -> return try {
                val json = runCatching { JSONObject(addon.manifestJson) }.getOrNull() ?: JSONObject()
                if (!LnReaderRuntime.isDownloaded(addon.id)) {
                    throw SourceException("This plugin isn't on this device any more. Reinstall it from the store.")
                }
                clearLoadError(addon.key)
                listOf(
                    LnReaderSourceAdapter(
                        pluginId = addon.id,
                        displayName = json.optString("name").ifBlank { addon.name },
                        site = json.optString("site"),
                        version = json.optString("version").ifBlank { addon.version },
                    ),
                )
            } catch (e: SourceException) {
                recordLoadError(addon.key, e.message ?: "This plugin couldn't be loaded.")
                emptyList()
            } catch (t: Throwable) {
                recordLoadError(addon.key, "This plugin couldn't be loaded. Try installing it again from the store.")
                emptyList()
            }
        }
        return listOfNotNull(buildSource(addon))
    }

    private fun recordLoadError(key: String, message: String) {
        _loadErrors.update { if (it[key] == message) it else it + (key to message) }
    }

    private fun clearLoadError(key: String) {
        _loadErrors.update { if (key in it) it - key else it }
    }

    private companion object {
        val PACKAGE_NAME = Regex("[A-Za-z0-9_]+(\\.[A-Za-z0-9_]+)+")
    }
}

/** Built-in sources plus everything the user installed. */
class SourceManager(private val addons: AddonsRepository) {
    private val builtIns: List<Source> = listOf(MangaDexSource(), GutenbergSource(), ArchiveFilmSource())
    private val _sources = MutableStateFlow(builtIns)

    val sources: StateFlow<List<Source>> = _sources.asStateFlow()

    init {
        rebuild()
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            addons.addons.collect { rebuild() }
        }
    }

    private fun rebuild() {
        val installed = addons.addons.value.flatMap { addons.buildSources(it) }
        _sources.value = builtIns + installed
    }

    fun find(id: String?): Source? = _sources.value.firstOrNull { it.info.id == id }
}
