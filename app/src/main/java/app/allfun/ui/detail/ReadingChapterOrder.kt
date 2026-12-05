package app.allfun.ui.detail

import app.allfun.data.db.EpisodeEntity

/** Chapter ordering offered by the chapter-list sheet, matching Komikku's options. */
enum class ChapterSort(val label: String) {
    SOURCE("Source order"),
    NEWEST("Chapter number, newest first"),
    OLDEST("Chapter number, oldest first")
}

enum class ChapterFilter(val label: String) {
    ALL("All"),
    UNREAD("Unread"),
    DOWNLOADED("Downloaded")
}

/**
 * Source order is whatever the provider returned, which is already the order readers
 * expect. Numeric sorts fall back to the stored index when chapter numbers repeat.
 */
fun orderedChapters(chapters: List<EpisodeEntity>, sort: ChapterSort): List<EpisodeEntity> =
    when (sort) {
        ChapterSort.SOURCE -> chapters
        ChapterSort.NEWEST -> chapters.sortedWith(
            compareByDescending<EpisodeEntity> { it.number }.thenByDescending { it.orderIndex }
        )
        ChapterSort.OLDEST -> chapters.sortedWith(
            compareBy<EpisodeEntity> { it.number }.thenBy { it.orderIndex }
        )
    }

fun filteredChapters(
    chapters: List<EpisodeEntity>,
    filter: ChapterFilter,
    downloadedIds: Set<String>
): List<EpisodeEntity> = when (filter) {
    ChapterFilter.ALL -> chapters
    ChapterFilter.UNREAD -> chapters.filter { !it.read }
    ChapterFilter.DOWNLOADED -> chapters.filter { it.id in downloadedIds }
}

/**
 * What the download button saves, chosen before the queue is filled. Downloading a 1,200
 * chapter title because you wanted the next few is the failure this prevents.
 *
 * [UNREAD] walks the list in its current order, so the source/category order the reader
 * just set decides what "next" means. Anything already saved or queued is skipped by the
 * queue itself, so overlapping choices do not create duplicates.
 */
enum class DownloadScope(val label: String) {
    NEXT_UNREAD("Next 10 unread"),
    ALL_UNREAD("Every unread chapter"),
    EVERYTHING("Every chapter, read or not");

    /** How many chapters [NEXT_UNREAD] takes; the label above must agree with it. */
    val nextCount: Int get() = 10
}

fun chaptersToDownload(
    ordered: List<EpisodeEntity>,
    scope: DownloadScope,
    downloadedIds: Set<String>
): List<EpisodeEntity> {
    // Never offer to fetch a chapter that is already on disk; the count in the sheet and
    // the work queued then describe the same thing.
    val pending = ordered.filter { it.id !in downloadedIds }
    return when (scope) {
        DownloadScope.NEXT_UNREAD -> pending.filter { !it.read }.take(DownloadScope.NEXT_UNREAD.nextCount)
        DownloadScope.ALL_UNREAD -> pending.filter { !it.read }
        DownloadScope.EVERYTHING -> pending
    }
}
