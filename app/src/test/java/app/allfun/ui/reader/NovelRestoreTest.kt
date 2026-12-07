package app.allfun.ui.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * When a novel chapter layout restores, and to what.
 *
 * A chapter document is laid out more than once, and the difference between those layouts
 * is the whole point: the opening layout wants the saved mark, a reload wants the reader's
 * current place. Getting it backwards silently sends the reader to the top of the chapter
 * on every rotation, which is why these rules are pinned here rather than discovered on a
 * phone.
 */
class NovelRestoreTest {

    @Test
    fun `the opening layout restores to the saved position`() {
        val restore = NovelRestore()
        restore.begin(0.42f, quote = null)

        assertEquals(0.42f, restore.position(current = 0f), 0.0001f)
    }

    @Test
    fun `a reload resumes where the reader is, not where the chapter opened`() {
        val restore = NovelRestore()
        restore.begin(0.42f, quote = null)
        restore.position(current = 0f)

        // The WebView is recreated mid-chapter: the reader is now at 61%, and the saved
        // mark must not drag them back to 42%.
        assertEquals(0.61f, restore.position(current = 0.61f), 0.0001f)
    }

    @Test
    fun `the quote is searched for only on the opening layout`() {
        val restore = NovelRestore()
        restore.begin(0.2f, quote = "the tide went out")
        // The screen asks for the position first and the quote second, in one call.
        restore.position(current = 0f)
        assertEquals("the tide went out", restore.quote())

        restore.position(current = 0.3f)
        assertNull("A reload must not re-hunt the passage", restore.quote())
    }

    @Test
    fun `resolving the quote moves where the opening layout goes`() {
        val restore = NovelRestore()
        restore.begin(0.2f, quote = "the tide went out")
        // The provider republished the chapter with an author's note on top, so the quote
        // is really at 33% now; the resolved value is what the opening layout uses.
        restore.refine(0.33f)

        assertEquals(0.33f, restore.position(current = 0f), 0.0001f)
        assertEquals("the tide went out", restore.quote())
    }

    @Test
    fun `a resolved quote cannot move an already laid-out chapter`() {
        val restore = NovelRestore()
        restore.begin(0.2f, quote = null)
        restore.position(current = 0f)

        // Resolution arrives late from the download path; the page has already been placed.
        restore.refine(0.9f)

        assertEquals(0.25f, restore.position(current = 0.25f), 0.0001f)
    }

    @Test
    fun `a chapter opened without a saved position starts at the top`() {
        val restore = NovelRestore()
        restore.begin(0f, quote = null)

        assertEquals(0f, restore.position(current = 0.75f), 0.0001f)
        assertNull(restore.quote())
    }

    @Test
    fun `opening a second chapter forgets the first one's quote`() {
        val restore = NovelRestore()
        restore.begin(0.5f, quote = "a passage from chapter one")
        restore.begin(0f, quote = null)

        assertNull(restore.quote())
        assertEquals(0f, restore.position(current = 0.4f), 0.0001f)
    }
}
