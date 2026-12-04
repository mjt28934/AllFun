package app.allfun.data.net

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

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
}
