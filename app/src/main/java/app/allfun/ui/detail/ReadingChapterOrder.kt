package app.allfun.ui.detail

import app.allfun.data.db.EpisodeEntity
import app.allfun.data.repo.ChapterNumbers
import app.allfun.data.repo.ChapterSkipRules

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
 *
 * A chapter whose provider field is missing is sorted by the number recovered from its
 * title ([ChapterNumbers]), because sorting the raw field put "1009, 101, 1010" in that
 * order whenever an extension reported `-1`. Ties still fall back to the provider's own
 * index, so a list the source already ordered does not get shuffled.
 */
fun orderedChapters(chapters: List<EpisodeEntity>, sort: ChapterSort): List<EpisodeEntity> =
    when (sort) {
        ChapterSort.SOURCE -> chapters
        ChapterSort.NEWEST -> chapters.sortedWith(
            compareByDescending<EpisodeEntity> { ChapterNumbers.of(it) }
                .thenByDescending { it.orderIndex }
        )
        ChapterSort.OLDEST -> chapters.sortedWith(
            compareBy<EpisodeEntity> { ChapterNumbers.of(it) }.thenBy { it.orderIndex }
        )
    }

/**
 * The list after the user's skip rules and the chip filter.
 *
 * Skip rules are applied first so the counts on the filter chips describe what can actually
 * be read: a chapter the user marked "never show this" should not inflate the Unread count
 * they are using to decide how much is left.
 */
fun filteredChapters(
    chapters: List<EpisodeEntity>,
    filter: ChapterFilter,
    downloadedIds: Set<String>,
    skipRules: ChapterSkipRules = ChapterSkipRules()
): List<EpisodeEntity> {
    val visible = skipRules.visible(chapters)
    return when (filter) {
        ChapterFilter.ALL -> visible
        ChapterFilter.UNREAD -> visible.filter { !it.read }
        ChapterFilter.DOWNLOADED -> visible.filter { it.id in downloadedIds }
    }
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
