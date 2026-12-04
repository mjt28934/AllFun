package app.allfun.data.download

import app.allfun.data.db.DownloadEntity
import app.allfun.data.model.MediaKind

/**
 * How many download workers may run at once.
 *
 * A chapter is a folder of images and a film is one file, so the two want different
 * queue widths: four manga chapters already keep a phone's uplink busy with page
 * requests, while a film or a book uses a single connection and can share the queue
 * with others. The overall cap is unchanged; only manga is narrower.
 */
internal const val MAX_ACTIVE_DOWNLOADS = 10

/** Chapters are page-heavy, so four of them at a time is the useful ceiling. */
internal const val MAX_ACTIVE_MANGA_CHAPTERS = 4

internal fun activeWidthFor(kind: MediaKind): Int =
    if (kind == MediaKind.MANGA) MAX_ACTIVE_MANGA_CHAPTERS else MAX_ACTIVE_DOWNLOADS

/**
 * Picks the next rows to start, in queue order, without letting one kind take slots it
 * is not allowed to use.
 *
 * [running] is what is already in flight per kind: a manga chapter that is downloading
 * still counts against the manga width, or a queue of ten chapters would start four and
 * then four more on the next pump. The global [capacity] is the number of free slots
 * right now, so a queue of films and books can still use the whole pool.
 */
internal fun chooseNextDownloads(
    candidates: List<DownloadEntity>,
    running: Map<MediaKind, Int>,
    capacity: Int
): List<DownloadEntity> {
    if (capacity <= 0) return emptyList()
    val started = HashMap<MediaKind, Int>()
    val chosen = ArrayList<DownloadEntity>(capacity)
    for (row in candidates) {
        if (chosen.size >= capacity) break
        val already = running[row.kind] ?: 0
        val now = started[row.kind] ?: 0
        // The width is a per-kind branch width, never above the pool itself.
        if (already + now >= activeWidthFor(row.kind)) continue
        chosen += row
        started[row.kind] = now + 1
    }
    return chosen
}
