package app.allfun.data.repo

import app.allfun.data.AppContainer
import app.allfun.data.content.ContentSourceRef
import app.allfun.data.db.MediaEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/**
 * Checks the shelf for new chapters.
 *
 * One run asks each shelfed title's own source for its chapter list and records how many
 * chapters are not stored yet. It deliberately does not write the chapters: the detail page
 * is the authority on a title's list and order, and a background job overwriting it would
 * re-order a reader's list, drop chapters a provider stopped listing, and orphan saved
 * progress. The badge is the only result, and opening the title is what makes it real.
 *
 * Failures are per title. A provider that is down, removed or slow costs its own title the
 * check and nothing else, which is why a title's failure never propagates: a worker that
 * threw would make WorkManager retry the whole shelf.
 */
class LibraryUpdateRunner(
    private val container: AppContainer,
    /** Titles fetched at once. Each check is one network round trip to one provider. */
    private val parallel: Int = DEFAULT_PARALLEL
) {

    /**
     * @param limit caps a single run so a large shelf does not hammer every provider at once.
     *   The next run continues with the titles checked longest ago.
     * @return the titles that gained chapters, most new chapters first.
     */
    suspend fun run(limit: Int = DEFAULT_LIMIT): List<MediaEntity> {
        val shelf = container.library.libraryForUpdate()
        if (shelf.isEmpty()) return emptyList()
        val batch = shelf.take(limit.coerceAtLeast(1))
        val permits = Semaphore(parallel.coerceAtLeast(1))
        val now = System.currentTimeMillis()
        val updated = coroutineScope {
            batch.map { media ->
                async { permits.withPermit { check(media, now) } }
            }.awaitAll()
        }
        return updated.filterNotNull().sortedByDescending { it.newChapterCount }
    }

    /** @return the title with its new count when it gained chapters, otherwise null. */
    suspend fun check(media: MediaEntity, now: Long = System.currentTimeMillis()): MediaEntity? {
        // Movies and books have no chapter feed to poll: one plays a stream, the other is a
        // local file. Asking their source for units every few hours achieves nothing.
        if (!media.kind.isReading) return null
        val source = container.sourceHub.sourceFor(media.sourceId) ?: run {
            // A removed or broken extension must not pin this title to the front of every
            // future batch. Marking it checked lets the rotation move on; if the source
            // comes back, the title is checked again on its next turn.
            container.library.markChecked(media.id, now)
            return null
        }
        val ref = ContentSourceRef(
            sourceId = media.sourceId,
            sourceName = source.name,
            key = media.sourceKey,
            type = source.type
        )
        val bundle = try {
            container.content.detailsWithUnits(ref, force = true).getOrNull()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (t: Throwable) {
            // Offline, a dead provider, or an extension that refuses a second update for the
            // same manga. The title keeps its count until a later run succeeds, and moving
            // it to the back keeps one broken provider from starving the rest of the shelf.
            container.library.markChecked(media.id, now)
            return null
        } ?: run {
            container.library.markChecked(media.id, now)
            return null
        }
        val added = container.library.recordUpdate(media.id, bundle.units, now)
        if (added == 0) return null
        return container.library.media(media.id)
    }

    companion object {
        /**
         * Titles per run. At twice a day this covers 100 titles daily, more than a normal
         * shelf holds; a larger one is fully covered over two days rather than fetching
         * hundreds of providers in a single wake-up.
         */
        const val DEFAULT_LIMIT = 50

        const val DEFAULT_PARALLEL = 4
    }
}
