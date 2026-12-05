package app.allfun.data.source

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

/**
 * Runs one in-flight job per key and hands the same result to every caller.
 *
 * Opening a title touches the provider from two places at once: the category screen
 * refetches the detail page after navigation so the card's stub row gains real metadata,
 * and the detail screen refreshes it too. Without this, both callers started their own
 * request for the same title, and an extension that refuses two `getMangaUpdate` calls for
 * the same manga at once failed the second one outright - so the screen could show no
 * chapters for a title whose request had actually succeeded.
 *
 * The first caller registers a [CompletableDeferred] and runs the work in [scope]; every
 * later caller awaits that same deferred instead of fetching again. The entry is removed
 * when the work finishes, so a later open still refetches (the detail cache has its own,
 * longer TTL). A waiter that is cancelled cancels only its own await, not the work.
 */
internal class SingleFlight {

    private val running = ConcurrentHashMap<String, CompletableDeferred<Any?>>()

    /**
     * @param scope the scope the work runs in. It should outlive any single caller, so one
     *   screen leaving does not cancel a fetch another screen is waiting on.
     */
    @Suppress("UNCHECKED_CAST")
    suspend fun <T> run(scope: CoroutineScope, key: String, block: suspend () -> T): T {
        val mine = CompletableDeferred<Any?>()
        val shared = running.putIfAbsent(key, mine)
        if (shared != null) return shared.await() as T

        scope.launch {
            try {
                val value = block()
                // Unregister before handing the result to the waiters: completing the
                // deferred resumes an awaiting caller straight away, and that caller can
                // call run() for the same key before this coroutine gets another turn. While
                // the finished entry stayed registered, that second call coalesced into a
                // fetch that had already completed and never refetched.
                //
                // Removed only if this is still the value for the key: a finished entry
                // that a newer call already replaced must not be dropped from under it.
                running.remove(key, mine)
                mine.complete(value)
            } catch (t: Throwable) {
                running.remove(key, mine)
                mine.completeExceptionally(t)
                if (t is CancellationException) throw t
            }
        }
        return mine.await() as T
    }

    /** Jobs currently in flight. Exposed so tests can prove coalescing actually happened. */
    internal fun inFlight(): Int = running.size
}
