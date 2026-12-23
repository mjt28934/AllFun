package com.lorebox.app.data

import org.json.JSONArray
import org.json.JSONObject

enum class MediaKind(val key: String, val label: String) {
    COMIC("comic", "Comic"),
    BOOK("book", "Book"),
    VIDEO("video", "Video");

    companion object {
        fun fromKey(key: String?): MediaKind = entries.firstOrNull { it.key == key } ?: COMIC
    }
}

/**
 * A single title in the on-device library. Everything the app needs is stored
 * under the app's private files directory, so there is no network dependency.
 */
data class LibraryItem(
    val id: String,
    val title: String,
    val creator: String = "",
    val kind: MediaKind,
    val format: String,
    val sourceName: String,
    /** Path relative to filesDir: a file for video/PDF, a directory for comics/books. */
    val payload: String,
    val pageCount: Int = 0,
    val chapterTitles: List<String> = emptyList(),
    val durationMs: Long = 0L,
    val addedAt: Long = 0L,
    val lastOpenedAt: Long = 0L,
    val progress: Float = 0f,
    val progressLabel: String = "",
    val completed: Boolean = false,
    val accent: Int = 0,
    val bytes: Long = 0L,
) {
    val coverRelativePath: String get() = "covers/$id.jpg"

    val hasStarted: Boolean get() = lastOpenedAt > 0L && !completed && progress > 0f

    val progressPercent: Int get() = (progress.coerceIn(0f, 1f) * 100f).toInt()

    val detailLine: String
        get() = when (kind) {
            MediaKind.COMIC -> when (format) {
                "PDF" -> "PDF · $pageCount ${if (pageCount == 1) "page" else "pages"}"
                "JPG", "PNG", "WEBP" -> "Image · 1 page"
                else -> "$format · $pageCount ${if (pageCount == 1) "page" else "pages"}"
            }

            MediaKind.BOOK -> {
                val chapters = chapterTitles.size
                val count = if (chapters > 0) "$chapters ${if (chapters == 1) "chapter" else "chapters"}" else "Ebook"
                if (creator.isNotBlank()) "$creator · $count" else "$format · $count"
            }

            MediaKind.VIDEO -> {
                val runtime = formatDuration(durationMs)
                when {
                    runtime != null -> "$format · $runtime"
                    else -> format
                }
            }
        }

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("title", title)
        put("creator", creator)
        put("kind", kind.key)
        put("format", format)
        put("sourceName", sourceName)
        put("payload", payload)
        put("pageCount", pageCount)
        put("chapterTitles", JSONArray(chapterTitles))
        put("durationMs", durationMs)
        put("addedAt", addedAt)
        put("lastOpenedAt", lastOpenedAt)
        put("progress", progress.toDouble())
        put("progressLabel", progressLabel)
        put("completed", completed)
        put("accent", accent)
        put("bytes", bytes)
    }

    companion object {
        fun fromJson(json: JSONObject): LibraryItem {
            val titles = mutableListOf<String>()
            json.optJSONArray("chapterTitles")?.let { array ->
                for (i in 0 until array.length()) titles += array.optString(i)
            }
            return LibraryItem(
                id = json.getString("id"),
                title = json.optString("title", "Untitled"),
                creator = json.optString("creator", ""),
                kind = MediaKind.fromKey(json.optString("kind")),
                format = json.optString("format", ""),
                sourceName = json.optString("sourceName", ""),
                payload = json.optString("payload", ""),
                pageCount = json.optInt("pageCount", 0),
                chapterTitles = titles,
                durationMs = json.optLong("durationMs", 0L),
                addedAt = json.optLong("addedAt", 0L),
                lastOpenedAt = json.optLong("lastOpenedAt", 0L),
                progress = json.optDouble("progress", 0.0).toFloat().coerceIn(0f, 1f),
                progressLabel = json.optString("progressLabel", ""),
                completed = json.optBoolean("completed", false),
                accent = json.optInt("accent", 0),
                bytes = json.optLong("bytes", 0L),
            )
        }
    }
}

fun formatDuration(ms: Long): String? {
    if (ms <= 0L) return null
    val totalSeconds = ms / 1000L
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0) {
        "%d:%02d:%02d".format(hours, minutes, seconds)
    } else {
        "%d:%02d".format(minutes, seconds)
    }
}
