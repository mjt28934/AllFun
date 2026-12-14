package app.allfun.data.download

import java.io.IOException

/**
 * An HTTP answer that carries its status, so the retry rules can tell a permanent refusal
 * from a momentary one.
 *
 * It lives with those rules rather than in one of the downloaders because every kind of
 * transfer throws it: a page, a film, a subtitle. Without a code on the exception the film
 * path could not apply the permanent-error rule at all, and asked a 404 for the same file
 * four times over fourteen seconds.
 */
internal class HttpStatusException(val code: Int, message: String) : IOException(message)

/**
 * A failure another attempt cannot change, where no HTTP answer is involved.
 *
 * The page path refuses a body over 32 MB before reading it. That is a rule of this app,
 * not a flaky host, so asking the same URL again spends the whole body a second time for a
 * certain failure. The retry helper cannot tell that from a dropped socket by type, hence
 * this one.
 */
internal class PermanentTransferException(message: String) : IOException(message)

/**
 * When a failed transfer is worth another attempt, and how long to wait first.
 *
 * Komikku waits 2, 4 and 8 seconds between attempts at a flaky host, which is the right
 * shape for a phone dropping off Wi-Fi mid-chapter. The other half of the rule matters
 * more: a 404 or a 403 will answer the same way however many times it is asked, and
 * retrying it holds a queue slot for fourteen seconds before reporting the failure the
 * provider already gave. Both rules live here, as plain functions, because the page path,
 * the film path and the torrent path all need to agree on them.
 */
internal object DownloadRetry {

    /** Attempts after the first one, so a transfer can be tried four times in total. */
    const val MAX_RETRIES = 3

    /** 2 s, 4 s, 8 s for the retries, doubling from [attempt] being zero. */
    fun delayMillis(attempt: Int): Long = (2L shl attempt.coerceIn(0, 30)) * 1_000L

    /**
     * An answer another attempt cannot change.
     *
     * Timeouts and rate limits are 4xx too, but they are exactly what a later attempt
     * fixes, so they are not permanent.
     */
    fun isPermanent(code: Int): Boolean =
        code in 400..499 && code != 408 && code != 429

    /**
     * Whether a page that failed should get one more pass after the chapter is finished.
     *
     * The same rule as [shouldRetry], applied to a recorded failure rather than a code.
     */
    fun shouldRetryAfterChapter(error: Throwable?): Boolean =
        error == null || shouldRetry(error)

    /**
     * Whether this failure is worth another attempt at all.
     *
     * An [Error] is out of memory or a broken invariant; retrying it three more times with
     * pauses spends the memory that is already gone, and the page path relies on an `Error`
     * ending the chapter immediately. A local rule this app imposed - a body over its own
     * size ceiling - is also final. Everything else, including a dropped socket and a 5xx,
     * is what a second attempt exists for.
     */
    fun shouldRetry(error: Throwable): Boolean = when (error) {
        is Error -> false
        is PermanentTransferException -> false
        is HttpStatusException -> !isPermanent(error.code)
        else -> true
    }

    /**
     * Whether a failed run should wait for the connection instead of failing the row.
     *
     * Losing signal mid-chapter used to spend three retries and half a minute of backoff
     * on requests that could not leave the phone, then mark the row FAILED with a
     * connection message the user could do nothing about. The bytes already written are
     * still good, so the honest state is "waiting for network": the queue parks it, the
     * connectivity callback wakes it, and the next run reuses every page it saved.
     *
     * An [Error] is not parked: out of memory will not fix itself when the Wi-Fi returns.
     */
    fun shouldParkForNetwork(online: Boolean, error: Throwable): Boolean =
        !online && error !is Error
}
