package app.allfun.data.model

/**
 * Where playback continues from after a stream is (re)started.
 *
 * The player creates a new stream for three reasons: the episode was opened, the viewer
 * switched release (or the device fell back after a decode failure), and the viewer retried.
 * Only the first should use the position the episode was *opened* at; the others continue
 * from where the viewer actually was. Otherwise a source switch in the middle of a film
 * jumps back to the resume point from the start of the session, which looks like the
 * player lost the place the viewer had just reached.
 */
object PlaybackResume {

    /** A position this close to the end counts as "finished". */
    const val END_EPSILON_MS = 5_000L

    /**
     * The seek position for a stream of an episode [durationMs] long that was watched up
     * to [positionMs].
     *
     * A finished episode starts over: seeking to the last second would end again at once.
     * An unknown or zero duration cannot prove the episode finished, so the position is
     * kept as given.
     */
    fun at(positionMs: Long, durationMs: Long): Long {
        if (positionMs <= 0L) return 0L
        if (durationMs > 0L && positionMs >= durationMs - END_EPSILON_MS) return 0L
        return positionMs
    }
}
