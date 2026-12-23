package com.lorebox.app.data

/**
 * Source-agnostic content models. Every online source (built-in, Lorebox plugin or
 * Stremio addon) translates its own API into these types, so the UI and the library
 * never need to know where a series came from.
 */

enum class SourceKind(val key: String, val label: String, val plural: String) {
    COMIC("comic", "Comics", "Comics & manhwa"),
    NOVEL("novel", "Novels", "Books & novels"),
    FILM("film", "Films & TV", "Movies & shows");

    val mediaKind: MediaKind
        get() = when (this) {
            COMIC -> MediaKind.COMIC
            NOVEL -> MediaKind.BOOK
            FILM -> MediaKind.VIDEO
        }

    companion object {
        fun fromKey(key: String?): SourceKind = entries.firstOrNull { it.key == key } ?: COMIC
    }
}

enum class SourceOrigin(val key: String) {
    BUILTIN("builtin"),
    PLUGIN("plugin"),
    STREMIO("stremio"),
    KOMIKKU("komikku"),
    LNREADER("lnreader");

    companion object {
        fun fromKey(key: String?): SourceOrigin = entries.firstOrNull { it.key == key } ?: BUILTIN
    }
}

data class SourceInfo(
    val id: String,
    val name: String,
    val kind: SourceKind,
    val description: String = "",
    val version: String = "",
    val origin: SourceOrigin = SourceOrigin.BUILTIN,
    val homepage: String = "",
)

data class SectionInfo(val id: String, val label: String)

data class SeriesSummary(
    val sourceId: String,
    val id: String,
    val title: String,
    val coverUrl: String? = null,
    val author: String = "",
    val subtitle: String = "",
    val description: String = "",
    val kind: SourceKind = SourceKind.COMIC,
)

data class ChapterSummary(
    val id: String,
    val title: String,
    val number: String = "",
    val group: String = "",
    val pages: Int = 0,
    val publishedAt: Long = 0L,
    /** Video length in seconds, when the source knows it. */
    val durationSec: Long = 0L,
)

data class SeriesDetail(
    val summary: SeriesSummary,
    val description: String = "",
    val author: String = "",
    val artist: String = "",
    val status: String = "",
    val year: String = "",
    val genres: List<String> = emptyList(),
    val chapters: List<ChapterSummary> = emptyList(),
)

data class Paged<T>(
    val items: List<T>,
    val hasMore: Boolean = false,
    val page: Int = 1,
)

data class RemotePage(
    val url: String,
    val headers: Map<String, String> = emptyMap(),
)

data class StreamOption(
    val url: String,
    val label: String = "",
    val detail: String = "",
    val headers: Map<String, String> = emptyMap(),
    /** Non-null when this option is listed only for transparency (torrents, YouTube…). */
    val unsupportedReason: String? = null,
    /** A web page that plays or hosts this video; opened in the browser. */
    val externalUrl: String? = null,
) {
    val playable: Boolean get() = url.isNotBlank() && unsupportedReason == null
}

sealed interface ChapterContent {
    data class Comic(val pages: List<RemotePage>) : ChapterContent
    data class Novel(val chapters: List<BookChapter>) : ChapterContent
    data class Film(val streams: List<StreamOption>) : ChapterContent
}

/** Thrown by sources for anything the user should see as a readable message. */
class SourceException(message: String, val code: Int = 0) : Exception(message)

/** Thrown when a film source answers but has no streams to offer (e.g. a catalog-only Stremio addon). */
class NoStreamsException(message: String) : Exception(message)

fun seriesKey(sourceId: String, seriesId: String): String = "$sourceId::$seriesId"

fun cleanText(raw: String?, maxLen: Int = 1200): String {
    if (raw.isNullOrBlank()) return ""
    val stripped = HtmlText.decodeEntities(raw.replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), "\n").replace(Regex("<[^>]+>"), " "))
        .replace(Regex("[ \\t]+"), " ")
        .replace(Regex("\\n\\s*\\n+"), "\n\n")
        .trim()
    return if (stripped.length > maxLen) stripped.take(maxLen).trimEnd() + "…" else stripped
}
