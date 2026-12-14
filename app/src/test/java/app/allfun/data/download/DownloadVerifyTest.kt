package app.allfun.data.download

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * What a launch does with a completed row whose bytes it cannot see.
 *
 * The storage layer answers "nothing there" for a deleted file and for a card that is not
 * mounted alike, so the row's own path and the folder's answer are the only evidence left.
 * Treating the second case as missing marked a whole shelf FAILED and threw away the paths,
 * which is what makes this matrix worth pinning.
 */
class DownloadVerifyTest {

    @Test
    fun `a private file that is not there is missing`() {
        assertEquals(
            CompletedVerdict.Missing,
            DownloadVerify.absent("file", grantHeld = true, folderAnswered = true)
        )
    }

    @Test
    fun `a picked folder without its grant keeps the path`() {
        // The grant is gone, so the folder cannot answer either; the row must still keep its
        // URI so re-granting the same folder brings the download back.
        assertEquals(
            CompletedVerdict.GrantMissing,
            DownloadVerify.absent("content", grantHeld = false, folderAnswered = false)
        )
        assertEquals(
            CompletedVerdict.GrantMissing,
            DownloadVerify.absent("content", grantHeld = false, folderAnswered = true)
        )
    }

    @Test
    fun `a picked folder on a volume that cannot answer is left alone`() {
        // The card is out or the provider is down: the file is not known to be gone, so it
        // must not be failed and its path must not be cleared.
        assertEquals(
            CompletedVerdict.Keep,
            DownloadVerify.absent("content", grantHeld = true, folderAnswered = false)
        )
    }

    @Test
    fun `a file deleted from a reachable folder is missing`() {
        assertEquals(
            CompletedVerdict.Missing,
            DownloadVerify.absent("content", grantHeld = true, folderAnswered = true)
        )
    }

    @Test
    fun `a row with no usable path is missing`() {
        assertEquals(
            CompletedVerdict.Missing,
            DownloadVerify.absent(null, grantHeld = false, folderAnswered = true)
        )
    }
}
