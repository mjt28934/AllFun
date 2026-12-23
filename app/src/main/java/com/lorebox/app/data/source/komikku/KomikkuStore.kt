package com.lorebox.app.data.source.komikku

import com.lorebox.app.data.SourceException
import com.lorebox.app.data.net.Http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** One source inside an extension package, as listed by the extension repository. */
data class KomikkuRepoSource(
    val id: String,
    val name: String,
    val language: String,
    val homeUrl: String = "",
)

/** One installable extension from a Komikku/Tachiyomi extension repository. */
data class KomikkuExtension(
    val packageName: String,
    val name: String,
    val versionName: String,
    val versionCode: Long,
    val apkUrl: String,
    val iconUrl: String,
    val extensionLib: String,
    val contentWarning: ContentWarning,
    val sources: List<KomikkuRepoSource>,
    /** "Keiyoushi" or "Yuzono (Komikku)". */
    val repo: String,
) {
    val languages: List<String> get() = sources.map { it.language }.distinct().sorted()

    private val searchText: String by lazy {
        buildString {
            append(name).append(' ').append(packageName)
            for (source in sources) append(' ').append(source.name).append(' ').append(source.language)
        }.lowercase()
    }

    /** True when [query] (already trimmed) matches the name, package or a source name/language. */
    fun matches(query: String): Boolean {
        if (query.isBlank()) return true
        return query.lowercase().split(Regex("\\s+")).all { it.isNotEmpty() && searchText.contains(it) }
    }

    fun toManifestJson(): String = JSONObject().apply {
        put("packageName", packageName)
        put("name", name)
        put("versionName", versionName)
        put("versionCode", versionCode)
        put("apkUrl", apkUrl)
        put("iconUrl", iconUrl)
        put("extensionLib", extensionLib)
        put("contentWarning", contentWarning.name)
        put("repo", repo)
        put("sources", JSONArray().apply {
            for (s in sources) {
                put(JSONObject().apply {
                    put("id", s.id)
                    put("name", s.name)
                    put("language", s.language)
                    put("homeUrl", s.homeUrl)
                })
            }
        })
    }.toString()
}

/**
 * Catalog of Komikku-format extensions published in public repositories. Nothing is bundled with
 * Lorebox: the list comes from the repositories' own `index.json`, and an extension is only
 * downloaded when the user taps Install.
 */
object KomikkuStore {
    const val TYPE = "komikku"
    const val REPO_KEIYOUSHI = "Keiyoushi"
    const val REPO_YUZONO = "Yuzono (Komikku)"

    private data class Repo(val name: String, val indexUrl: String)

    private val REPOS = listOf(
        Repo(REPO_KEIYOUSHI, "https://raw.githubusercontent.com/keiyoushi/extensions/repo/index.json"),
        Repo(REPO_YUZONO, "https://raw.githubusercontent.com/komikku-app/extensions/repo/index.json"),
    )

    fun key(packageName: String): String = "$TYPE:$packageName"

    /**
     * Fetches every repository index in parallel and merges them by package name, keeping the
     * newest version. Succeeds if at least one repository answers; throws [SourceException] only
     * when all of them fail.
     */
    suspend fun fetchIndex(): List<KomikkuExtension> = withContext(Dispatchers.IO) {
        coroutineScope {
            val results = REPOS.map { repo -> async { runCatching { fetchRepo(repo) } } }.awaitAll()
            val collected = ArrayList<KomikkuExtension>()
            var firstError: Throwable? = null
            var succeeded = 0
            for (result in results) {
                result.onSuccess { succeeded++; collected += it }
                    .onFailure { if (firstError == null) firstError = it }
            }
            if (succeeded == 0) {
                throw SourceException("Couldn't load the extension catalogs. Check your internet connection and try again.")
            }
            collected
                .groupBy { it.packageName }
                .values
                .map { versions -> versions.maxByOrNull { it.versionCode } ?: versions.first() }
                .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
        }
    }

    private fun fetchRepo(repo: Repo): List<KomikkuExtension> {
        val body = Http.get(repo.indexUrl, timeoutMs = 45_000).body
        val parsed = parseIndex(body, repo.name)
        if (parsed.isEmpty()) {
            throw SourceException("The ${repo.name} extension catalog came back empty or unreadable.")
        }
        return parsed
    }

    /**
     * Parses an `index.json` from a Keiyoushi/Yuzono-style extension repository. The live file is
     * a single object `{ "name": …, "extensionList": { "extensions": [ … ] } }`; an array of such
     * objects is accepted too because older repository layouts used one.
     */
    fun parseIndex(body: String, repoName: String): List<KomikkuExtension> {
        val trimmed = body.trim()
        val lists = ArrayList<JSONObject>()
        if (trimmed.startsWith("[")) {
            val root = runCatching { JSONArray(trimmed) }.getOrNull() ?: return emptyList()
            for (i in 0 until root.length()) {
                root.optJSONObject(i)?.optJSONObject("extensionList")?.let { lists += it }
            }
        } else {
            val root = runCatching { JSONObject(trimmed) }.getOrNull() ?: return emptyList()
            root.optJSONObject("extensionList")?.let { lists += it }
        }
        val out = ArrayList<KomikkuExtension>()
        for (list in lists) {
            val extensions = list.optJSONArray("extensions") ?: continue
            for (j in 0 until extensions.length()) {
                val obj = extensions.optJSONObject(j) ?: continue
                parseExtension(obj, repoName)?.let { out += it }
            }
        }
        return out
    }

    private fun parseExtension(obj: JSONObject, repoName: String): KomikkuExtension? {
        val packageName = obj.optString("packageName").trim()
        if (packageName.isEmpty()) return null
        val resources = obj.optJSONObject("resources") ?: return null
        val apkUrl = resources.optString("apkUrl").trim()
        if (!apkUrl.startsWith("https://", ignoreCase = true)) return null

        val sources = ArrayList<KomikkuRepoSource>()
        val rawSources = obj.optJSONArray("sources") ?: JSONArray()
        for (k in 0 until rawSources.length()) {
            val s = rawSources.optJSONObject(k) ?: continue
            val name = s.optString("name").trim()
            val language = normalizeLanguage(s.optString("language"))
            if (name.isEmpty()) continue
            sources += KomikkuRepoSource(
                id = s.optString("id").trim(),
                name = name,
                language = language,
                homeUrl = s.optString("homeUrl").trim(),
            )
        }

        return KomikkuExtension(
            packageName = packageName,
            name = obj.optString("name").trim().ifEmpty { packageName },
            versionName = obj.optString("versionName").trim(),
            versionCode = obj.optString("versionCode").toLongOrNull() ?: 0L,
            apkUrl = apkUrl,
            iconUrl = resources.optString("iconUrl").trim(),
            extensionLib = obj.optString("extensionLib").trim(),
            contentWarning = ContentWarning.fromRepo(obj.optString("contentWarning")),
            sources = sources,
            repo = repoName,
        )
    }

    /** Maps repository language codes to readable labels for filter chips. */
    fun languageLabel(code: String): String = when (code.lowercase()) {
        "all" -> "Multi-language"
        "other" -> "Other"
        "en" -> "English"
        "es" -> "Spanish"
        "ja" -> "Japanese"
        "ko" -> "Korean"
        "zh", "zh-hans", "zh-hant" -> "Chinese"
        "pt", "pt-br" -> "Portuguese"
        "fr" -> "French"
        "de" -> "German"
        "it" -> "Italian"
        "ru" -> "Russian"
        "id" -> "Indonesian"
        "vi" -> "Vietnamese"
        "th" -> "Thai"
        "tr" -> "Turkish"
        "ar" -> "Arabic"
        "pl" -> "Polish"
        "uk" -> "Ukrainian"
        "hi" -> "Hindi"
        "ms" -> "Malay"
        "tl", "fil" -> "Filipino"
        else -> code
    }

    private fun normalizeLanguage(raw: String): String {
        val value = raw.trim()
        return when {
            value.isEmpty() -> "other"
            value.equals("zh-hans", true) -> "zh-Hans"
            value.equals("zh-hant", true) -> "zh-Hant"
            value.equals("pt-br", true) -> "pt-BR"
            else -> value.lowercase()
        }
    }

    /**
     * Applies the store's filters: free-text query, language code and whether adult-only or
     * mixed-content extensions may be shown.
     */
    fun filter(
        all: List<KomikkuExtension>,
        query: String,
        language: String?,
        showAdult: Boolean,
        installed: Set<String> = emptySet(),
    ): List<KomikkuExtension> {
        val q = query.trim()
        return all.filter { ext ->
            if (!showAdult && ext.contentWarning != ContentWarning.SAFE) return@filter false
            if (language != null && ext.sources.none { it.language.equals(language, true) }) return@filter false
            ext.matches(q)
        }.sortedWith(
            compareByDescending<KomikkuExtension> { it.packageName in installed }
                .thenBy(String.CASE_INSENSITIVE_ORDER) { it.name },
        )
    }

    /** Language codes present in [all], most common first, for filter chips. */
    fun availableLanguages(all: List<KomikkuExtension>): List<String> =
        all.asSequence()
            .flatMap { ext -> ext.sources.asSequence().map { it.language }.filter { it.isNotBlank() }.distinct() }
            .groupingBy { it }
            .eachCount()
            .entries
            .sortedWith(
                compareByDescending<Map.Entry<String, Int>> { it.value }
                    .thenBy(String.CASE_INSENSITIVE_ORDER) { languageLabel(it.key) },
            )
            .map { it.key }
}
