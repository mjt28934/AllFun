package app.allfun.data.download

/**
 * What to do with a large single file that may already be partly on disk.
 *
 * A video is the one download here big enough that restarting it from zero is painful: a
 * 900 MB film on a phone that sleeps at 80% costs the whole download again. The server is
 * the only one who can say whether it will continue from an offset, and its answer is the
 * status code:
 *
 * - `206 Partial Content` to a `Range` request means the bytes after [alreadyOnDisk] follow.
 * - `200 OK` means it ignored the range and is sending the whole file, so the partial copy
 *   must be thrown away rather than appended to.
 * - `416 Range Not Satisfiable` means there is nothing left to fetch, which is the honest
 *   way for a server to say the file is already complete.
 *
 * Kept as plain data so the rules can be tested without a network or a downloads folder.
 */
sealed interface DownloadResume {

    /** Append after [offset]; [total] is the finished size, or -1 when the server hid it. */
    data class Continue(val offset: Long, val total: Long) : DownloadResume

    /** Start again at zero; [total] is the whole file, or -1 when unknown. */
    data class Restart(val total: Long) : DownloadResume

    /** The bytes already on disk are the whole file. */
    data object AlreadyComplete : DownloadResume

    companion object {
        /**
         * @param alreadyOnDisk bytes this row already wrote, from a previous run.
         * @param status the HTTP status the server returned.
         * @param contentLength the length of the body that actually arrives.
         * @param ranged whether the request carried a `Range` header.
         */
        fun plan(
            alreadyOnDisk: Long,
            status: Int,
            contentLength: Long,
            ranged: Boolean
        ): DownloadResume {
            val offset = alreadyOnDisk.coerceAtLeast(0L)
            if (ranged && status == 206 && offset > 0L) {
                val total = if (contentLength > 0L) offset + contentLength else -1L
                return Continue(offset, total)
            }
            if (ranged && status == 416 && offset > 0L) return AlreadyComplete
            return Restart(contentLength)
        }
    }
}
