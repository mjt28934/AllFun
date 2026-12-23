package com.lorebox.app.data.source

import com.lorebox.app.data.SeriesSummary
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

/** The first page of one catalog shelf on Home. */
data class ShelfState(
    val items: List<SeriesSummary> = emptyList(),
    val loading: Boolean = false,
    /** True once the source answered (even with nothing in the section). */
    val loaded: Boolean = false,
    val error: String? = null,
)

/**
 * Loads and caches the first page of Home's catalog shelves, keyed by [ShelfSpec.key].
 *
 * Results stay in memory for the session, so coming back from a series or switching tabs
 * doesn't reload every row. Each shelf loads independently: one slow or unreachable source
 * only affects its own row.
 */
class CatalogFeed {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _shelves = MutableStateFlow<Map<String, ShelfState>>(emptyMap())
    val shelves: StateFlow<Map<String, ShelfState>> = _shelves.asStateFlow()
    private val jobs = ConcurrentHashMap<String, Job>()

    /**
     * Starts loading [spec]'s shelf unless it is already loading, loaded, or remembered as
     * failed. Pass [retry] to ask again after a failure (or for a section that came back empty).
     */
    fun request(spec: ShelfSpec, retry: Boolean = false) {
        val key = spec.key
        val current = _shelves.value[key]
        if (!retry && current != null && (current.loading || current.loaded || current.error != null)) return
        if (jobs[key]?.isActive == true) return
        _shelves.update { it + (key to (current ?: ShelfState()).copy(loading = true, error = null)) }
        jobs[key] = scope.launch {
            val outcome = try {
                Result.success(spec.source.browse(spec.sectionId, page = 1))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            }
            _shelves.update { map ->
                val base = map[key] ?: ShelfState()
                val next = outcome.fold(
                    onSuccess = { page -> base.copy(items = page.items, loading = false, loaded = true, error = null) },
                    onFailure = { e -> base.copy(items = emptyList(), loading = false, loaded = false, error = e.readableMessage()) },
                )
                map + (key to next)
            }
        }
    }

    private fun Throwable.readableMessage(): String =
        message?.takeIf { it.isNotBlank() } ?: "This source didn't answer. Check your connection and try again."
}
