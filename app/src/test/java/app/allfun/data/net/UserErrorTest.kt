package app.allfun.data.net

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

/**
 * The technical disclosure is the only place a real exception name reaches the viewer, so it
 * has to name the exception and not the builder that formats it. This was wrong once: the
 * text read "StringBuilder" for every failure because the formatter's receiver shadowed the
 * exception.
 */
class UserErrorTest {

    @Test
    fun `technical text names the exception and its message`() {
        val error = IllegalStateException("The addon returned nothing.").toUserError("this stream")
        assertTrue(error.technical.orEmpty(), error.technical.orEmpty().startsWith("IllegalStateException"))
        assertTrue(error.technical.orEmpty(), error.technical.orEmpty().contains("The addon returned nothing."))
    }

    @Test
    fun `technical text never names the string builder`() {
        val technical = RuntimeException("boom").toUserError().technical.orEmpty()
        assertTrue("was: $technical", !technical.startsWith("StringBuilder"))
    }

    /** An exception with no message still identifies itself rather than becoming blank. */
    @Test
    fun `a message-less exception is named once`() {
        val error = IllegalStateException().toUserError("this stream")
        assertEquals("IllegalStateException", error.technical?.substringBefore('\n'))
    }

    @Test
    fun `the readable sentence never falls back to the raw stack language`() {
        val error = IllegalStateException("nyi").toUserError("this stream")
        assertEquals("nyi", error.message)
        assertTrue(error.technical.orEmpty().contains("IllegalStateException"))
    }

    /**
     * A download failure AllFun raised on purpose has already been written for the reader.
     * Replacing it with "check your connection" told people their network was at fault when
     * the real reason was a missing folder, an empty chapter or an exhausted retry budget.
     */
    @Test
    fun `a download failure keeps the explanation AllFun wrote`() {
        val empty = IOException("This provider returned no pages for that chapter.")
            .toUserError("this download")
        assertEquals("This provider returned no pages for that chapter.", empty.message)

        val folder = IOException("The downloads folder is not available. Choose it again in Settings.")
            .toUserError("this download")
        assertTrue(folder.message, folder.message.startsWith("The downloads folder"))

        val missing = IOException("That chapter or episode no longer exists.")
            .toUserError("this download")
        assertEquals("That chapter or episode no longer exists.", missing.message)
    }

    /** Raw socket text is not a sentence, so it still gets the actionable sentence instead. */
    @Test
    fun `a low-level io failure still gets the connection sentence`() {
        val error = IOException("unexpected end of stream").toUserError("this download")
        assertEquals("Could not load this download. Check your connection or try again.", error.message)
    }

    /** An HTTP status keeps its own, more useful wording. */
    @Test
    fun `an http failure is not mistaken for a written sentence`() {
        val error = IOException("HTTP 403 while downloading a page.").toUserError("this download")
        assertEquals(
            "This source rejected the request. Sign in again or check your credentials.",
            error.message
        )
    }
}
