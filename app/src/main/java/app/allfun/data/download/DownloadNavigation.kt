package app.allfun.data.download

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * A tap on a download notification that has not been acted on yet.
 *
 * A notification's `PendingIntent` can only launch an activity with an `Intent`, and the
 * activity is often already running, so `onNewIntent` has to hand the request to the
 * composition somehow. This holds it until the UI has navigated, then clears it: a value
 * that stayed set would re-open the same title on every recomposition.
 */
object DownloadNavigation {

    private val _pending = MutableStateFlow<String?>(null)

    /** The media id the user tapped, or null when nothing is waiting. */
    val pending: StateFlow<String?> = _pending.asStateFlow()

    fun open(mediaId: String) {
        _pending.value = mediaId
    }

    /** Called by the UI once it has navigated, so the request is not replayed. */
    fun clear() {
        _pending.value = null
    }
}
