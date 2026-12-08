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
     * A page that failed with no HTTP answer (a dropped connection, a timeout) is worth a
     * second pass; a page the host refused is not. `null` means "not an HTTP answer".
     */
    fun shouldRetryAfterChapter(code: Int?): Boolean = code == null || !isPermanent(code)
}
