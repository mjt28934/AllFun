package app.allfun.ui.update

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.allfun.data.AppContainer
import app.allfun.data.db.MediaEntity
import app.allfun.data.repo.LibraryUpdateRunner
import app.allfun.ui.countLabel
import app.allfun.ui.relativeTime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Drives the Library updates screen. The list comes straight from the database, so a
 * notification tap, a check running in the background and this screen all show the same
 * rows without a second source of truth.
 */
class LibraryUpdatesViewModel(private val container: AppContainer) : ViewModel() {

    data class State(
        val updated: List<MediaEntity> = emptyList(),
        val totalTitles: Int = 0,
        val checking: Boolean = false,
        val everChecked: Boolean = false,
        val autoCheck: Boolean = true,
        val lastCheckAt: Long = 0L
    ) {
        val canCheck: Boolean get() = totalTitles > 0 && !checking

        /** The header's meta line: what the screen is about, in one phrase. */
        val summary: String
            get() = when {
                checking -> "Checking now"
                updated.isEmpty() -> "No new chapters"
                else -> countLabel(updated.sumOf { it.newChapterCount }, "new chapter")
            }

        /**
         * The last-check line and the badge note only belong on screen once a check has
         * run. Before that the empty state already says "No check has run yet", so showing
         * both repeated the same news twice above an explanation of it.
         */
        val showCheckInfo: Boolean get() = everChecked

        val lastCheckLine: String
            get() = when {
                !everChecked -> "Not checked yet"
                lastCheckAt <= 0L -> "Last checked: unknown"
                else -> "Last checked ${relativeTime(lastCheckAt)}"
            }

        /**
         * One honest sentence per reason the list can be empty. Saying "everything is up to
         * date" before any fetch has run would claim a result that does not exist.
         */
        val emptyMessage: String
            get() = when {
                totalTitles == 0 ->
                    "Add a title to your library and this page will tell you when it gets " +
                        "new chapters."
                !autoCheck ->
                    "Automatic checks are off, so nothing is looked up in the background. " +
                        "You can still check now, and opening a title always refreshes it."
                checking -> "Asking each provider for its latest chapter list."
                everChecked ->
                    "No title in your library has been given a new chapter since the last " +
                        "time it was checked."
                else ->
                    "Start a check to see which titles have chapters you have not read yet."
            }
    }

    private val checking = MutableStateFlow(false)
    private val channel = Channel<String>(Channel.BUFFERED)
    val messages = channel.receiveAsFlow()

    val state: StateFlow<State> = combine(
        container.library.observeNewChapters(),
        container.library.observeLibrary(),
        container.settings.settings,
        checking
    ) { updated, shelf, settings, running ->
        State(
            updated = updated,
            totalTitles = shelf.size,
            checking = running,
            // Any title with a check timestamp proves a run completed, even if nothing new
            // was found. Deriving it from the badge would claim "never checked" forever on a
            // library that is genuinely up to date.
            everChecked = shelf.any { it.lastCheckedAt > 0L } || running,
            autoCheck = settings.autoCheckLibrary,
            lastCheckAt = shelf.maxOfOrNull { it.lastCheckedAt } ?: 0L
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = State()
    )

    /**
     * Runs the same check the worker runs, on demand. Success is reported as counts rather
     * than "done": zero new chapters is a real, useful answer and should say so.
     */
    fun checkNow() {
        if (checking.value) return
        checking.value = true
        viewModelScope.launch {
            try {
                val updated = LibraryUpdateRunner(container).run()
                val newChapters = updated.sumOf { it.newChapterCount }
                channel.send(
                    if (updated.isEmpty()) {
                        "Checked your library: nothing new."
                    } else {
                        "Found ${countLabel(newChapters, "new chapter")} in " +
                            "${countLabel(updated.size, "title")}."
                    }
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (t: Throwable) {
                // The runner swallows per-title failures; anything reaching here is a
                // database problem, which the user can retry.
                channel.send("The check could not run. Try again in a moment.")
            } finally {
                checking.value = false
            }
        }
    }
}
