package app.allfun.data.model

/** The four kinds of media AllFun handles. */
enum class MediaKind(val label: String, val unit: String) {
    MANGA("Manga", "Chapter"),
    NOVEL("Novel", "Chapter"),
    MOVIE("Movie", "Video"),
    SERIES("Series", "Episode");

    val isVideo: Boolean get() = this == MOVIE || this == SERIES
    val isReading: Boolean get() = this == MANGA || this == NOVEL
}

/** What a source produces. One source feeds exactly one [SourceType]. */
enum class SourceType(val label: String) {
    MANGA("Manga"),
    NOVEL("Novels"),
    VIDEO("Video")
}

/** A card-sized result, cheap to fetch in bulk. */
data class MediaStub(
    val key: String,
    val title: String,
    val coverUrl: String? = null,
    val subtitle: String? = null,
    val description: String? = null
)

/** Everything a detail screen needs. [kind] lets video sources distinguish movies from series. */
data class MediaDetails(
    val key: String,
    val title: String,
    val kind: MediaKind? = null,
    val author: String? = null,
    /** Separate creator credited by sources that actually provide one (manga artist). */
    val artist: String? = null,
    val description: String? = null,
    val coverUrl: String? = null,
    val backdropUrl: String? = null,
    val status: String? = null,
    val year: Int? = null,
    val genres: List<String> = emptyList(),
    val cast: List<String> = emptyList(),
    val totalUnits: Int? = null,
    val unitLabel: String? = null,
    /** Source-private metadata (extension memo) needed to fetch chapters later. */
    val sourceMemo: String? = null
)

/** A chapter / episode. [url] and [payload] are source-defined handles. */
data class UnitStub(
    val id: String,
    val index: Int,
    val title: String,
    val season: Int = 0,
    val number: Double = 0.0,
    val url: String? = null,
    val payload: String? = null,
    val durationMs: Long? = null,
    val pageCount: Int? = null,
    /** Source-private metadata (chapter memo) needed to fetch pages later. */
    val memo: String? = null
)

/**
 * A playable BitTorrent stream. Stremio addons identify the torrent with either an
 * `infoHash` or a ready-made magnet; [fileIndex] selects one file inside a multi-file
 * torrent and [fileName] is the addon's filename hint when no index was given.
 */
data class TorrentRef(
    val magnet: String,
    /** Info hash of the release, used to cache its metadata between plays. */
    val infoHash: String? = null,
    val fileIndex: Int? = null,
    val fileName: String? = null,
    /** Advertised seed count, used to rank torrents from several addons. */
    val seeds: Int = 0
)

/**
 * One subtitle file offered for a stream. Stremio addons list these per stream (or per
 * title) with a language code, so keeping the whole list is what lets the viewer choose a
 * language instead of accepting whichever entry the addon happened to put first.
 */
data class SubtitleTrack(
    /** BCP-47-ish tag from the addon ("en", "pt-BR"); "und" when it declared none. */
    val lang: String,
    val url: String,
    /** Human label for the picker; falls back to a name derived from [lang]. */
    val label: String? = null
) {
    /** Format guess from the file extension, used to pick the right Media3 decoder. */
    val format: String
        get() {
            val path = url.substringBefore('?').lowercase()
            return when {
                path.endsWith(".srt") -> "srt"
                path.endsWith(".ass") || path.endsWith(".ssa") -> "ass"
                path.endsWith(".sub") -> "sub"
                path.endsWith(".ttml") || path.endsWith(".dfxp") -> "ttml"
                else -> "vtt"
            }
        }

    /** What the subtitle picker shows: the addon's label, else a readable language name. */
    val displayLabel: String
        get() = label?.takeIf { it.isNotBlank() } ?: languageName(lang)

    companion object {
        /**
         * A readable name for the language codes addons actually emit. Anything unknown is
         * shown upper-cased rather than dropped, because a picker that hides a track is
         * worse than one that shows an unfamiliar code.
         */
        fun languageName(code: String): String {
            val key = code.trim().lowercase()
            if (key.isEmpty() || key == "und") return "Unlabelled"
            // "pt-br" and "pt_br" name the same language for display purposes.
            val base = key.replace('_', '-')
            return NAMES[base] ?: NAMES[base.substringBefore('-')] ?: code.uppercase()
        }

        private val NAMES = mapOf(
            "en" to "English",
            "es" to "Spanish",
            "fr" to "French",
            "de" to "German",
            "it" to "Italian",
            "pt" to "Portuguese",
            "pt-br" to "Portuguese (Brazil)",
            "ru" to "Russian",
            "uk" to "Ukrainian",
            "pl" to "Polish",
            "nl" to "Dutch",
            "sv" to "Swedish",
            "no" to "Norwegian",
            "da" to "Danish",
            "fi" to "Finnish",
            "cs" to "Czech",
            "sk" to "Slovak",
            "hu" to "Hungarian",
            "ro" to "Romanian",
            "bg" to "Bulgarian",
            "el" to "Greek",
            "tr" to "Turkish",
            "ar" to "Arabic",
            "he" to "Hebrew",
            "fa" to "Persian",
            "hi" to "Hindi",
            "ta" to "Tamil",
            "te" to "Telugu",
            "ml" to "Malayalam",
            "bn" to "Bengali",
            "ur" to "Urdu",
            "th" to "Thai",
            "vi" to "Vietnamese",
            "id" to "Indonesian",
            "ms" to "Malay",
            "fil" to "Filipino",
            "tl" to "Tagalog",
            "zh" to "Chinese",
            "zh-hans" to "Chinese (Simplified)",
            "zh-hant" to "Chinese (Traditional)",
            "ja" to "Japanese",
            "ko" to "Korean",
            // Addons sometimes send a language *name* in the code field.
            "english" to "English",
            "spanish" to "Spanish",
            "french" to "French",
            "german" to "German",
            "portuguese" to "Portuguese",
            "russian" to "Russian",
            "chinese" to "Chinese",
            "japanese" to "Japanese",
            "korean" to "Korean"
        )
    }
}

data class StreamInfo(
    val url: String,
    val headers: Map<String, String> = emptyMap(),
    /**
     * Every subtitle the addon offered. [subtitleUrl] is kept as the first entry so older
     * callers and single-track sources keep working unchanged.
     */
    val subtitles: List<SubtitleTrack> = emptyList(),
    /** Convenience for a stream that only ever had one subtitle. */
    val subtitleUrl: String? = null,
    /** Non-null when [url] is a magnet and playback must go through the torrent engine. */
    val torrent: TorrentRef? = null,
    /** Addon that supplied this stream, shown when several addons answer a title. */
    val addonName: String? = null,
    /** Addon's own label, such as "Torrentio · 1080p". */
    val name: String? = null,
    /** Longer addon description: release name, seeds and size for a torrent. */
    val detail: String? = null,
    /**
     * True when the server re-encodes this URL on the fly instead of serving a stored
     * file. Such a stream has no fixed length, so it can be played but never downloaded.
     */
    val transcoded: Boolean = false
)

data class Catalog(val id: String, val name: String)

/**
 * One page of a provider's catalogue, with the provider's own answer about whether
 * another page follows.
 *
 * A page of results alone cannot say that. A source that returns twenty of twenty
 * chapters on its last page looks exactly like one that returns twenty of forty, and a
 * source that ignores the requested page returns the same rows forever. [hasMore] carries
 * whatever the provider actually knows: Tachiyomi extensions report `hasNextPage`, a
 * Jellyfin library reports its total count, and a Stremio catalogue only pages when it
 * advertises `skip`.
 *
 * A provider with no way to tell sets it to [items] being non-empty, which is no worse
 * than the old rule but says so honestly at the one place that knows.
 */
data class CatalogPage(
    val items: List<MediaStub>,
    val hasMore: Boolean
) {
    companion object {
        val Empty = CatalogPage(emptyList(), false)

        /**
         * The rule for a provider that pages with a fixed size and reports nothing.
         *
         * A full page means there is probably another one; a short page is the end. A
         * provider that returns a few extra rows on a full page reports one page too many,
         * which costs an empty request rather than a missing chapter.
         */
        fun of(items: List<MediaStub>, pageSize: Int): CatalogPage =
            CatalogPage(items, hasMore = pageSize > 0 && items.size >= pageSize)
    }
}
