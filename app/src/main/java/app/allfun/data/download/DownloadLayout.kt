package app.allfun.data.download

import app.allfun.data.db.DownloadEntity
import app.allfun.data.model.MediaKind
import app.allfun.data.model.SubtitleTrack
import java.util.Locale

/**
 * Where a download is written and what its files are called.
 *
 * This is the part of the old `DownloadManager` that needed no database, no network and no
 * storage provider: given a row, it says which folders the file belongs in and which names
 * the pages, the manifest and the subtitles get. Komikku keeps the same rules in its
 * `DownloadProvider`, and they are separated here for the same reason - they are the part of
 * the download path most likely to break in a way nobody notices until a file lands in the
 * wrong place, so they are the part that should be readable and testable on its own.
 *
 * Every function here is pure. Nothing touches the disk, which is what lets the rules be
 * pinned by unit tests instead of being discovered by losing a user's downloads.
 */
internal object DownloadLayout {

    /** The manifest that marks a manga chapter directory as complete. */
    const val PAGES_MANIFEST = "pages.json"

    /** Subtitle files saved next to a downloaded video. */
    val SUBTITLE_EXTENSIONS = setOf("vtt", "srt", "ass", "ssa")

    /**
     * Folder segments for a single downloaded unit: kind, title, chapter.
     *
     * The kind first keeps a manga chapter and a film from ever sharing a directory, and
     * the title next means a season download keeps every episode side by side. Segments are
     * sanitised here rather than at each call site so a provider cannot escape the folder
     * through a slash or a colon in a name.
     */
    fun unitSegments(row: DownloadEntity): List<String> = listOf(
        DownloadStorage.folderFor(row.kind),
        DownloadStorage.safeName(row.mediaTitle),
        DownloadStorage.safeName(row.unitTitle)
    )

    /**
     * Folder segments for a video unit: kind and title only.
     *
     * Episodes of one series share the title folder, which is what lets a season download
     * find its subtitles and what the old per-episode folder got wrong.
     */
    fun titleSegments(row: DownloadEntity): List<String> = listOf(
        DownloadStorage.folderFor(row.kind),
        DownloadStorage.safeName(row.mediaTitle)
    )

    /**
     * The extension for a page or file URL, with a leading dot.
     *
     * Providers serve page images from URLs that end in an extension far less often than
     * they serve them from a query string, so the fallback is normal, not exceptional.
     */
    fun extensionFor(url: String, fallback: String): String {
        val ext = url.substringBefore('?').substringAfterLast('.', "")
            .lowercase()
            .takeIf { it.length in 2..4 && it.all(Char::isLetterOrDigit) }
        return "." + (ext ?: fallback)
    }

    /** The file name for one page of a chapter: 1-based, zero-padded, with its extension. */
    fun pageName(index: Int, url: String): String =
        "page_" + String.format(Locale.ROOT, "%03d", index + 1) + extensionFor(url, "jpg")

    /**
     * The file name a downloaded video gets, without its extension.
     *
     * Episodes of one series share a folder, so the name has to be unique on its own. An
     * addon's label is not: two seasons both call their first episode "Episode 1", and a
     * blank label names every episode the same thing. `S01E02` goes in front of the label
     * when the row knows its episode number, and a row that does not (a film, or one
     * queued before the season was stored) keeps the old label-only name so an upgrade
     * does not orphan a file that is already on disk.
     */
    fun videoName(row: DownloadEntity): String {
        val label = DownloadStorage.safeName(row.unitTitle)
        // Only a series has episode numbering to add. A film keeps its title as the name.
        if (row.kind != MediaKind.SERIES) return label
        if (row.unitNumber <= 0.0) return label
        // Padded by hand rather than with String.format: a locale that uses non-Latin
        // digits would otherwise put those digits in a file name.
        val episode = row.unitNumber.toInt().toString().padStart(2, '0')
        val prefix = if (row.unitSeason > 0) {
            "S" + row.unitSeason.toString().padStart(2, '0') + "E" + episode
        } else {
            "E$episode"
        }
        // The label is kept after the number because it is what the user recognises; the
        // number is what makes the name unique.
        return "$prefix - $label"
    }

    /**
     * The subtitle sidecars saved beside [videoName], from a listing of its folder.
     *
     * A download writes `<video>.<lang>.<ext>` next to the video, so the language is in the
     * file name and no database column is needed. Matching on the video's own stem keeps a
     * film from picking up a neighbouring episode's subtitles, which share the folder in a
     * season download.
     */
    fun sidecarTracks(videoName: String, files: List<Sibling>): List<SubtitleTrack> {
        val stem = videoName.substringBeforeLast('.', videoName)
        return files
            .filter { it.size > 0L && isSidecar(videoName, it.name) }
            .sortedBy { it.name }
            .map { file ->
                val middle = file.name.removePrefix("$stem.").substringBeforeLast('.')
                SubtitleTrack(lang = middle.ifBlank { "und" }, url = file.url)
            }
    }

    /**
     * Whether [fileName] is a subtitle saved beside a video called [videoName].
     *
     * Shared with the storage inspector: a sidecar is written by the download but no row
     * points at it, so a cleanup pass that only knew about row paths treated every
     * subtitle as an orphan and deleted it.
     */
    fun isSidecar(videoName: String, fileName: String): Boolean {
        val stem = videoName.substringBeforeLast('.', videoName)
        if (fileName == videoName) return false
        if (!fileName.startsWith("$stem.")) return false
        return SUBTITLE_EXTENSIONS.any { fileName.endsWith(".$it", ignoreCase = true) }
    }

    /**
     * The file name for a subtitle track beside [videoName].
     *
     * The language comes from an addon, so it is used as a file name only after the same
     * sanitising a title gets: "EN/Sub" must not try to create a folder called "EN".
     */
    fun subtitleName(videoName: String, language: String, extension: String): String {
        val safeLanguage = DownloadStorage.safeName(language).lowercase()
        return videoName.substringBeforeLast('.', videoName) + "." + safeLanguage + "." + extension
    }

    /** The MIME type for a subtitle extension. */
    fun subtitleMime(extension: String): String = when (extension) {
        "srt" -> "application/x-subrip"
        "ass", "ssa" -> "text/x-ssa"
        else -> "text/vtt"
    }

    /**
     * Wraps plain chapter text as the HTML that is saved for an offline novel chapter.
     *
     * Paragraphs arrive double-spaced from most providers, so blank lines become `</p><p>`
     * boundaries. The text is escaped for the same reason a title is sanitised: it is
     * provider content being written into a document the reader will render as HTML.
     */
    fun novelHtml(text: String): String = text
        .split(Regex("\n\\s*\n"))
        .joinToString("\n") { "<p>" + it.replace("&", "&amp;").replace("<", "&lt;") + "</p>" }

}
