package app.allfun.data.download

/**
 * What the startup check should do with a completed row whose bytes it cannot see.
 *
 * That check asks the storage layer one question - "is anything still in this path?" - and
 * the storage layer answers "no" for two very different situations. A document that is
 * really gone and a picked folder on a card that is not mounted both come back empty,
 * because `DocumentsContractApi19` catches every provider error and returns a default: a
 * query that throws, a document with no MIME type, a length of zero. Marking both as
 * missing told the user to download a chapter again that was still sitting on the card, and
 * cleared the row's path so putting the card back did not bring it into the Library either.
 *
 * The schema of a row's path still tells the two apart: a `content://` path under a folder
 * this app holds a grant for is not missing while that folder cannot be queried at all.
 *
 * Kept as plain values, like [DownloadRetry] and [DownloadResume], so the rule can be
 * tested without a storage provider.
 */
internal enum class CompletedVerdict {
    /** Nothing is known to be missing: leave the row and its path exactly as they are. */
    Keep,

    /** The folder grant is gone; keep the URI so a re-granted folder starts working again. */
    GrantMissing,

    /** The bytes are really gone; the row must stop claiming to be saved. */
    Missing
}

internal object DownloadVerify {

    /**
     * The verdict for a completed row whose content check already said "nothing there".
     *
     * [grantHeld] and [folderAnswered] are only meaningful for a `content://` path. The
     * order of the tests is the rule: a revoked grant is reported first because it is the
     * one case the user can undo from Settings, and a folder that did not answer is not
     * evidence that its files are gone.
     */
    fun absent(scheme: String?, grantHeld: Boolean, folderAnswered: Boolean): CompletedVerdict =
        when {
            // A private app-storage file has no provider to be temporarily unavailable.
            scheme != "content" -> CompletedVerdict.Missing
            !grantHeld -> CompletedVerdict.GrantMissing
            !folderAnswered -> CompletedVerdict.Keep
            else -> CompletedVerdict.Missing
        }
}
