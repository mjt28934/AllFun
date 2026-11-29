package app.allfun.data.reading

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class TextAnchorTest {

    @Test
    fun aQuoteThatMovedIsRelocatedToItsRealPosition() {
        val chapter = "Chapter one. " + "Padding text that was added later. ".repeat(20) +
            "The line the reader saved."
        val stored = 10 // the bookmark was created before the padding existed
        val resolved = TextAnchor.resolve("The line the reader saved.", chapter, stored)
        assertEquals(true, resolved > 500)
    }

    @Test
    fun aMissingQuoteFallsBackToTheStoredPositionInsteadOfTheTop() {
        val chapter = "Nothing here matches."
        assertEquals(420, TextAnchor.resolve("gone", chapter, 420))
        assertEquals(420, TextAnchor.resolve(null, chapter, 420))
        assertEquals(420, TextAnchor.resolve("  ", chapter, 420))
    }

    @Test
    fun positionsAreClampedToThePermilleRange() {
        assertEquals(1000, TextAnchor.resolve("missing", "abc", 5000))
        assertEquals(0, TextAnchor.resolve(null, "abc", -20))
    }

    @Test
    fun whitespaceReflowStillMatchesTheQuote() {
        val chapter = "Before\n\n  the   saved\tline after."
        assertNotNull(TextAnchor.locate("the saved line", chapter))
        assertEquals(0, TextAnchor.locate("Before the saved line after.", chapter))
    }

    @Test
    fun markupIsReducedToVisibleTextBeforeMatching() {
        val html = "<html><style>p{color:red}</style><body><p>First line.</p>" +
            "<p>The <em>saved</em> passage.</p><script>var x = 'The saved passage.';</script>" +
            "</body></html>"
        val text = TextAnchor.plainText(html)
        assertNull(TextAnchor.locate("color:red", text))
        assertNotNull(TextAnchor.locate("The saved passage.", text))
    }

    @Test
    fun anEmptyChapterHasNoAnchor() {
        assertNull(TextAnchor.locate("anything", ""))
    }
}
