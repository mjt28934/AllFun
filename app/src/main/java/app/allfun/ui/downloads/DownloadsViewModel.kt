package app.allfun.ui.downloads

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.allfun.data.AppContainer
import app.allfun.data.db.DownloadEntity
import app.allfun.data.db.DownloadStatus
import app.allfun.data.download.QueueOrder
import app.allfun.data.net.userMessage
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * A row the user paused. Pausing one item parks it as [DownloadStatus.WAITING], while
 * pausing the whole queue leaves every row [DownloadStatus.QUEUED] in its place with the
 * same note, so both states count as paused and both resume the same way.
 */
val DownloadEntity.isPaused: Boolean
    get() = note == "Paused" && (status == DownloadStatus.QUEUED || status == DownloadStatus.WAITING)

/**
 * Whether a row's stored percentage is worth drawing.
 *
 * A running row is not the only one with bytes behind it. Pausing a film at 60% keeps
 * those 60% on disk, and a row queued again after a restart starts from them, so gating
 * the bar and the percentage on [DownloadStatus.RUNNING] made a paused row read as just
 * "Paused" with no sign that most of it had already arrived. A completed row is left out:
 * a full bar says nothing that "Saved" does not.
 */
internal fun showsProgress(status: DownloadStatus, progress: Int): Boolean =
    status != DownloadStatus.COMPLETED && progress in 1..100

/** One title's downloads, the unit Komikku's queue groups by. */
data class DownloadGroup(
    val mediaId: String,
    val title: String,
    val rows: List<DownloadEntity>
) {
    val active: List<DownloadEntity> by lazy { rows.filter { it.status.isActive } }
    val completed: List<DownloadEntity> by lazy {
        rows.filter { it.status == DownloadStatus.COMPLETED }
    }
    val failed: List<DownloadEntity> by lazy {
        rows.filter { it.status == DownloadStatus.FAILED || it.status == DownloadStatus.CANCELED }
    }

    /**
     * Bytes this title's saved files take on disk. Only completed rows count: a partial
     * download has nothing readable behind it yet, so including it would overstate what the
     * user could delete and free.
     */
    val completedBytes: Long by lazy {
        completed.sumOf { it.totalBytes.takeIf { size -> size > 0 } ?: it.downloadedBytes }
    }

    /**
     * Transfer progress for the header. Only rows that really reported progress count, so
     * a title with one finished chapter and one fresh queue entry does not read as 0%, and
     * a server that sent no length leaves the number out instead of inventing one.
     */
    val progress: Int? by lazy {
        val active = active
        if (active.isEmpty()) {
            if (rows.isNotEmpty() && completed.size == rows.size) 100 else null
        } else {
            val measured = active.filter { it.progress in 1..100 }
            measured.takeIf { it.isNotEmpty() }
                ?.map { it.progress }
                ?.average()
                ?.toInt()
        }
    }
}

data class DownloadsUiState(
    val rows: List<DownloadEntity> = emptyList(),
    /** True while the user has paused the whole queue, like Komikku's pause action. */
    val paused: Boolean = false
) {
    /** The live queue in its explicit, persisted order. */
    val active: List<DownloadEntity> by lazy {
        rows.filter { it.status.isActive }
            .sortedWith(compareBy({ it.queueOrder }, { it.createdAt }))
    }

    val completed: List<DownloadEntity> by lazy {
        rows.filter { it.status == DownloadStatus.COMPLETED }
            .sortedByDescending { it.completedAt ?: it.createdAt }
    }

    val failed: List<DownloadEntity> by lazy {
        rows.filter { it.status == DownloadStatus.FAILED || it.status == DownloadStatus.CANCELED }
            .sortedByDescending { it.createdAt }
    }

    /** Bytes recorded for completed downloads; these are the files really on disk. */
    val completedBytes: Long by lazy {
        completed.sumOf { it.totalBytes.takeIf { size -> size > 0 } ?: it.downloadedBytes }
    }

    /**
     * Bytes still to fetch for the rows in flight, from what each provider reported.
     *
     * Only rows that know their own size contribute: a provider that sends no
     * `Content-Length` reports [DownloadEntity.totalBytes] as zero, and counting those as
     * "nothing left" would claim the queue is nearly finished. The value is therefore a
     * floor, which is why the title says "left" only when something is in flight.
     */
    val remainingBytes: Long by lazy {
        active.sumOf { row ->
            val total = row.totalBytes.takeIf { it > 0 } ?: return@sumOf 0L
            (total - row.downloadedBytes).coerceAtLeast(0L)
        }
    }

    /** The number shown in the queue title. */
    val activeCount: Int get() = rows.count { it.status.isActive }

    /** Whether the queue can be started or paused from the floating button. */
    val canToggleQueue: Boolean get() = activeCount > 0

    /** Paused rows only; items waiting for Wi-Fi cannot be resumed by a button. */
    val pausedCount: Int get() = rows.count { it.isPaused }

    val groups: List<DownloadGroup> by lazy {
        val grouped = rows.groupBy { it.mediaId }
            .map { (mediaId, items) ->
                DownloadGroup(
                    mediaId = mediaId,
                    title = items.first().mediaTitle,
                    rows = items.sortedWith(
                        compareBy<DownloadEntity> { statusRank(it.status) }
                            .thenBy { it.queueOrder }
                            .thenBy { it.createdAt }
                    )
                )
            }
        // Groups follow the position of their first queued item, like Komikku's headers.
        grouped.sortedWith(
            compareBy<DownloadGroup> {
                it.active.minOfOrNull { row -> row.queueOrder } ?: Long.MAX_VALUE
            }.thenByDescending { group -> group.rows.maxOf { it.createdAt } }
        )
    }

    private fun statusRank(status: DownloadStatus): Int = when (status) {
        DownloadStatus.QUEUED, DownloadStatus.WAITING, DownloadStatus.RUNNING -> 0
        DownloadStatus.FAILED, DownloadStatus.CANCELED -> 1
        DownloadStatus.COMPLETED -> 2
    }
}

/**
 * The queue order after [mediaId]'s rows are rearranged, or `null` when that is not safe.
 *
 * The order is one global sequence that every title occupies a contiguous block of. Writing
 * a dragged title's keys as positions 1..n would lift it above every other title, so the new
 * order goes back into the slots that title already held and every other row stays put. A
 * title whose rows changed while the drag was in flight (a chapter finished, another was
 * added) no longer matches, and half-applying that is worse than dropping the drag.
 *
 * Returns the whole queue's keys, which is what [app.allfun.data.download.DownloadManager.reorder]
 * writes.
 */
internal fun mergeGroupOrder(
    active: List<DownloadEntity>,
    mediaId: String,
    orderedKeys: List<String>
): List<String>? {
    val slots = active.indices.filter { active[it].mediaId == mediaId }
    if (slots.isEmpty()) return null
    val byKey = active.filter { it.mediaId == mediaId }.associateBy { it.key }
    // Duplicates would make the list shorter than the slots and shift one row twice.
    val arranged = orderedKeys.distinct().mapNotNull { byKey[it] }
    if (arranged.size != slots.size) return null
    val merged = active.toMutableList()
    slots.forEachIndexed { position, slot -> merged[slot] = arranged[position] }
    return merged.map { it.key }
}

class DownloadsViewModel(private val container: AppContainer) : ViewModel() {
    private val _messages = Channel<String>(Channel.BUFFERED)
    val messages = _messages.receiveAsFlow()

    /** Set when the user asks to open the title a queue group belongs to. */
    val openMediaId = MutableStateFlow<String?>(null)

    private fun launch(block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                block()
            } catch (t: Throwable) {
                _messages.send(t.userMessage("this download"))
            }
        }
    }

    val state: StateFlow<DownloadsUiState> = combine(
        container.downloads.downloads,
        container.settings.settings
    ) { rows, settings ->
        DownloadsUiState(
            rows = rows,
            paused = settings.downloadQueuePaused
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = DownloadsUiState()
    )

    // ------------------------------------------------------------------ queue control

    /** The floating Resume/Pause button: stops or restarts the whole downloader. */
    fun toggleQueue() = launch {
        if (state.value.paused) {
            container.downloads.startAll()
            _messages.send("Downloads resumed.")
        } else {
            container.downloads.pauseAll()
            _messages.send("Queue paused. Partial files are kept.")
        }
    }

    fun sortQueue(order: QueueOrder) = launch {
        container.downloads.sortQueue(order)
        _messages.send("Queue ordered: ${order.label.lowercase()}.")
    }

    fun moveToTop(key: String) = launch { container.downloads.moveToTop(key) }

    fun moveToBottom(key: String) = launch { container.downloads.moveToBottom(key) }

    fun moveGroupToTop(mediaId: String) = launch { container.downloads.moveGroup(mediaId, toTop = true) }

    fun moveGroupToBottom(mediaId: String) = launch { container.downloads.moveGroup(mediaId, toTop = false) }

    /**
     * Persists a drag inside one title.
     *
     * The queue order is one global sequence, and a title occupies a contiguous block of it.
     * Writing [orderedKeys] as positions 1..n would lift that title above every other one, so
     * the new order is written back into the slots the title already held. A title that no
     * longer has every key (a chapter finished while the drag was in flight) is left alone
     * rather than half-written.
     */
    fun reorderGroup(mediaId: String, orderedKeys: List<String>) = launch {
        val merged = mergeGroupOrder(state.value.active, mediaId, orderedKeys) ?: return@launch
        container.downloads.reorder(merged)
    }

    /** Komikku's "Cancel all": empties the queue and deletes partial files. */
    fun clearQueue() = launch {
        val cancelled = container.downloads.clearQueue()
        _messages.send(
            when {
                cancelled == 0 -> "Nothing in the queue to cancel."
                cancelled == 1 -> "Cancelled 1 download. Partial files removed."
                else -> "Cancelled $cancelled downloads. Partial files removed."
            }
        )
    }

    fun openMedia(mediaId: String) {
        openMediaId.value = mediaId
    }

    fun clearOpen() {
        openMediaId.value = null
    }

    // ------------------------------------------------------------------ one item

    fun pause(key: String) = launch {
        container.downloads.pause(key)
        _messages.send("Paused. The partial file is kept.")
    }

    fun resume(key: String) = launch {
        container.downloads.resume(key)
        _messages.send("Queued to continue.")
    }

    fun retry(key: String) = launch {
        container.downloads.retry(key)
        _messages.send("Retrying this download.")
    }

    fun cancel(key: String) = launch {
        container.downloads.cancel(key)
        _messages.send("Download cancelled and partial files removed.")
    }

    fun remove(key: String) = launch {
        // The message has to match what was actually there: a failed row has no files.
        val row = state.value.rows.firstOrNull { it.key == key }
        val hadFiles = row?.status == DownloadStatus.COMPLETED
        container.downloads.remove(key)
        _messages.send(
            if (hadFiles) "Downloaded files removed." else "Removed from the queue."
        )
    }

    fun clearFinished() = launch {
        container.downloads.clearFinished()
        _messages.send("Finished downloads cleared.")
    }

    // ------------------------------------------------------------------ one group

    fun pauseAll(rows: List<DownloadEntity>) = launch {
        val active = rows.filter { it.status.isActive }
        if (active.isEmpty()) {
            _messages.send("Nothing in that group is running.")
            return@launch
        }
        container.downloads.pauseKeys(active.map { it.key })
        _messages.send("Paused ${active.size} ${if (active.size == 1) "download" else "downloads"}.")
    }

    fun resumeAll(rows: List<DownloadEntity>) = launch {
        // A group resume is also a resume for the queue when the user paused everything.
        if (state.value.paused) container.downloads.startAll()
        val resumable = rows.filter {
            it.isPaused ||
                it.status == DownloadStatus.WAITING ||
                it.status == DownloadStatus.FAILED ||
                it.status == DownloadStatus.CANCELED
        }
        if (resumable.isEmpty()) {
            _messages.send("Nothing in that group is paused.")
            return@launch
        }
        container.downloads.resumeAll(resumable.map { it.key })
        _messages.send("Queued ${resumable.size} ${if (resumable.size == 1) "download" else "downloads"}.")
    }

    fun cancelAll(rows: List<DownloadEntity>) = launch {
        val active = rows.filter { it.status.isActive }
        if (active.isEmpty()) {
            _messages.send("Nothing in that group is active.")
            return@launch
        }
        container.downloads.cancelAll(active.map { it.key })
        _messages.send("Cancelled ${active.size} ${if (active.size == 1) "download" else "downloads"}.")
    }

    fun refresh() {
        viewModelScope.launch { container.downloads.kick() }
    }
}
