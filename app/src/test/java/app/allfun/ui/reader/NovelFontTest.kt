package app.allfun.ui.reader

import app.allfun.data.settings.NovelFont
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The reader's typeface choice, which has to survive being written into a CSS string.
 *
 * The stacks are system families only. This reader loads chapters with
 * `loadDataWithBaseURL(null, ...)`, so a relative `@font-face` URL has nothing to resolve
 * against and a bundled font would silently fall back to the WebView's default — the one
 * thing a "Reader theme" setting should not do.
 */
class NovelFontTest {

    @Test
    fun `every stack ends in a generic family`() {
        // A stack with no generic tail asks for families the phone may not have and leaves
        // the WebView to pick whatever it likes for the rest.
        listOf(NovelFont.SERIF, NovelFont.SANS, NovelFont.HUMANIST).forEach { font ->
            val stack = fontStack(font).orEmpty()
            assertTrue(
                "${font.name} was: $stack",
                stack.endsWith("serif") || stack.endsWith("sans-serif")
            )
        }
    }

    @Test
    fun `publisher leaves the chapter's own typography alone`() {
        // Null rather than a stack: no `font-family` rule is written, so an EPUB that
        // ships its own face keeps it. An empty string would still emit the declaration.
        assertNull(fontStack(NovelFont.PUBLISHER))
    }

    @Test
    fun `each installed stack is different`() {
        val stacks = listOf(NovelFont.SERIF, NovelFont.SANS, NovelFont.HUMANIST)
            .mapNotNull { fontStack(it) }
        assertNotEquals(stacks[0], stacks[1])
        assertNotEquals(stacks[1], stacks[2])
        assertNotEquals(stacks[0], stacks[2])
    }

    /** A family name with a space has to stay quoted, or the declaration is invalid. */
    @Test
    fun `multi word families are quoted`() {
        val stack = fontStack(NovelFont.SANS).orEmpty()
        assertTrue("was: $stack", stack.contains("\"Helvetica Neue\""))
    }
}
