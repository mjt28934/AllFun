package com.lorebox.app.data.source.lnreader

import com.lorebox.app.data.SourceException
import com.lorebox.app.data.net.Http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray

/** One installable novel source from the public LNReader plugin repository. */
data class LnReaderPlugin(
    val id: String,
    val name: String,
    val site: String,
    /** The repository's language label, e.g. "English" or "Español" (used as the filter key). */
    val lang: String,
    val version: String,
    /** Address of the compiled plugin script. */
    val url: String,
    val iconUrl: String = "",
) {
    val languageLabel: String get() = LnReaderStore.languageLabel(lang)

    private val searchText: String by lazy { "$name $id $site ${LnReaderStore.languageLabel(lang)}".lowercase() }

    /** True when [query] (already trimmed) matches the name, id, site or language. */
    fun matches(query: String): Boolean {
        if (query.isBlank()) return true
        return query.lowercase().split(Regex("\\s+")).all { it.isNotEmpty() && searchText.contains(it) }
    }
}

/**
 * Catalog of LNReader-format novel plugins published in the LNReader plugin repository. Nothing
 * is bundled with Lorebox: the list comes from the repository's own index, and a plugin script is
 * only downloaded when the user taps Install.
 */
object LnReaderStore {
    const val TYPE = "lnreader"
    const val INDEX_URL =
        "https://raw.githubusercontent.com/LNReader/lnreader-plugins/plugins/v3.0.0/.dist/plugins.min.json"

    /** Plugin ids become folder names, so they are kept to a safe character set. */
    val VALID_ID = Regex("[A-Za-z0-9_\\-]+")

    fun key(id: String): String = "$TYPE:$id"

    suspend fun fetchIndex(): List<LnReaderPlugin> = withContext(Dispatchers.IO) {
        val body = try {
            Http.get(INDEX_URL, timeoutMs = 45_000).body
        } catch (e: SourceException) {
            throw SourceException("Couldn't load the LNReader plugin catalog. Check your internet connection and try again.")
        }
        val parsed = parseIndex(body)
        if (parsed.isEmpty()) {
            throw SourceException("The LNReader plugin catalog came back empty or unreadable.")
        }
        parsed.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
    }

    /** Parses the repository's `plugins.min.json`: an array of `{ id, name, site, lang, version, url, iconUrl }`. */
    fun parseIndex(body: String): List<LnReaderPlugin> {
        val array = runCatching { JSONArray(body.trim()) }.getOrNull() ?: return emptyList()
        val out = ArrayList<LnReaderPlugin>(array.length())
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val id = obj.optString("id").trim()
            val url = obj.optString("url").trim()
            if (id.isEmpty() || !VALID_ID.matches(id)) continue
            if (!url.startsWith("https://", ignoreCase = true)) continue
            out += LnReaderPlugin(
                id = id,
                name = obj.optString("name").trim().ifEmpty { id },
                site = obj.optString("site").trim(),
                lang = obj.optString("lang").trim().ifEmpty { "Other" },
                version = obj.optString("version").trim(),
                url = url,
                iconUrl = obj.optString("iconUrl").trim(),
            )
        }
        return out
    }

    /** Applies the store's filters: free-text query, language label and installed-first ordering. */
    fun filter(
        all: List<LnReaderPlugin>,
        query: String,
        language: String?,
        installed: Set<String> = emptySet(),
    ): List<LnReaderPlugin> {
        val q = query.trim()
        return all.filter { plugin ->
            if (language != null && plugin.lang != language) return@filter false
            plugin.matches(q)
        }.sortedWith(
            compareByDescending<LnReaderPlugin> { it.id in installed }
                .thenBy(String.CASE_INSENSITIVE_ORDER) { it.name },
        )
    }

    /** Language keys present in [all], most common first, for filter chips. */
    fun availableLanguages(all: List<LnReaderPlugin>): List<String> =
        all.asSequence()
            .map { it.lang }
            .filter { it.isNotBlank() }
            .groupingBy { it }
            .eachCount()
            .entries
            .sortedWith(
                compareByDescending<Map.Entry<String, Int>> { it.value }
                    .thenBy(String.CASE_INSENSITIVE_ORDER) { languageLabel(it.key) },
            )
            .map { it.key }

    /** Short display label for a repository language value (some list several names or carry direction marks). */
    fun languageLabel(lang: String): String {
        val clean = lang.replace(Regex("[\\u200E\\u200F\\u202A-\\u202E]"), "").trim()
        return when {
            clean.isEmpty() -> "Other"
            clean.equals("Multi", true) -> "Multi-language"
            clean.startsWith("中文") -> "Chinese"
            clean.startsWith("조선말") -> "Korean"
            else -> clean
        }
    }
}
