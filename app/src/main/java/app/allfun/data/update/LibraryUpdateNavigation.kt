package app.allfun.data.update

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * A tap on a new-chapters notification that has not been acted on yet.
 *
 * The notification can only launch the activity, which is often already running, so the
 * request has to survive `onNewIntent` and reach the composition. It is a flag rather than a
 * title id: the notification is about the whole check, and the Library updates page is what
 * lists every affected title.
 */
object LibraryUpdateNavigation {

    private val _pending = MutableStateFlow(false)

    val pending: StateFlow<Boolean> = _pending.asStateFlow()

    fun open() {
        _pending.value = true
    }

    /** Called by the UI once it has navigated, so the page is not reopened. */
    fun clear() {
        _pending.value = false
    }
}
