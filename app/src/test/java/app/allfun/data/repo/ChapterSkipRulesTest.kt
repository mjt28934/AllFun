package app.allfun.data.repo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The rules that decide what a chapter number is and which chapters the user never sees.
 *
 * Both used to exist only as a sort expression inside one source and a two-value enum in the
 * chapter sheet. They are ordinary functions now, which is the point: a wrong number reorders
 * a list silently, and a bad skip pattern hides a chapter the user wanted.
 */
class ChapterNumbersTest {

    @Test
    fun `a provider field wins over the title`() {
        assertEquals(12.0, ChapterNumbers.of(12.0, "Chapter 99"), 0.0001)
    }

    @Test
    fun `a -1 field is replaced by the number in the title`() {
        assertEquals(1009.0, ChapterNumbers.of(-1.0, "Chapter 1009"), 0.0001)
    }

    @Test
    fun `a negative field with no number in the title becomes zero`() {
        // 0 is the "special, no number" convention; leaking -1 into a sort would put every
        // one-shot before chapter 1.
        assertEquals(0.0, ChapterNumbers.of(-1.0, "Omake"), 0.0001)
    }

    @Test
    fun `chapter prefixes are read in their common forms`() {
        assertEquals(5.0, ChapterNumbers.fromTitle("Ch. 5") ?: Double.NaN, 0.0001)
        assertEquals(5.0, ChapterNumbers.fromTitle("CH 5") ?: Double.NaN, 0.0001)
        assertEquals(12.5, ChapterNumbers.fromTitle("Chapter 12.5 - bonus") ?: Double.NaN, 0.0001)
        assertEquals(3.0, ChapterNumbers.fromTitle("#3") ?: Double.NaN, 0.0001)
    }

    @Test
    fun `a bare number at the start of a title is a chapter number`() {
        assertEquals(27.0, ChapterNumbers.fromTitle("27") ?: Double.NaN, 0.0001)
        assertEquals(27.0, ChapterNumbers.fromTitle("27 - The End") ?: Double.NaN, 0.0001)
    }

    @Test
    fun `a number in the middle of prose is not a chapter number`() {
        assertNull(ChapterNumbers.fromTitle("The 5 stages of grief"))
        // "March 5" must not read as "ch 5"; the prefix needs a word boundary.
        assertNull(ChapterNumbers.fromTitle("March 5"))
    }

    @Test
    fun `a volume label is a number but a title with none is null`() {
        assertEquals(3.0, ChapterNumbers.fromTitle("Volume 3") ?: Double.NaN, 0.0001)
        assertNull(ChapterNumbers.fromTitle("Extra"))
        assertNull(ChapterNumbers.fromTitle(""))
    }
}

class ChapterSkipRulesTest {

    private fun chapter(
        id: String,
        title: String,
        number: Double = 0.0,
        read: Boolean = false
    ) = app.allfun.data.db.EpisodeEntity(
        mediaId = "m1",
        id = id,
        orderIndex = 0,
        title = title,
        number = number,
        read = read
    )

    @Test
    fun `empty rules never hide anything`() {
        val rules = ChapterSkipRules()
        assertTrue(rules.isEmpty)
        assertFalse(rules.skips(chapter("c1", "Chapter 1", 1.0)))
    }

    @Test
    fun `a listed number is hidden`() {
        val rules = ChapterSkipRules(numbers = setOf(169.0, 170.0))
        assertTrue(rules.skips(chapter("c169", "Chapter 169", 169.0)))
        assertFalse(rules.skips(chapter("c171", "Chapter 171", 171.0)))
    }

    @Test
    fun `number zero never matches, so a specials rule cannot hide every one-shot`() {
        val rules = ChapterSkipRules(numbers = setOf(0.0))
        // Zero is dropped by decode(), and skips() refuses it even when built by hand.
        assertFalse(rules.skips(chapter("c0", "Omake", 0.0)))
        assertEquals(emptySet<Double>(), ChapterSkipRules.decode("0", null).numbers)
    }

    @Test
    fun `the recognised number is used when the stored field is missing`() {
        val rules = ChapterSkipRules(numbers = setOf(12.0))
        // Stored number is -1, but the title says chapter 12, so the rule still matches.
        assertTrue(rules.skips(chapter("c12", "Chapter 12", -1.0)))
    }

    @Test
    fun `a plain title pattern is a case-insensitive substring`() {
        val rules = ChapterSkipRules(titlePatterns = listOf("credit page"))
        assertTrue(rules.skips(chapter("c1", "Credit Page for Chapter 5")))
        assertFalse(rules.skips(chapter("c2", "Chapter 6")))
    }

    @Test
    fun `a slashed pattern is a regex`() {
        val rules = ChapterSkipRules(titlePatterns = listOf("""/^Chapter \d+\.5$/"""))
        assertTrue(rules.skips(chapter("c1", "Chapter 12.5")))
        assertFalse(rules.skips(chapter("c2", "Chapter 12")))
    }

    @Test
    fun `a bare tag is plain text, not a character class`() {
        // `[scan]` is a valid regex that matches any single letter from the set; treating it
        // as one would hide nearly every title. It must match the literal tag instead.
        val rules = ChapterSkipRules(titlePatterns = listOf("[scan]"))
        assertTrue(rules.skips(chapter("c1", "Chapter 9 [SCAN]")))
        assertFalse(rules.skips(chapter("c2", "Chapter 10")))
    }

    @Test
    fun `a broken slashed pattern falls back to plain text instead of throwing`() {
        val rules = ChapterSkipRules(titlePatterns = listOf("/chapter (/"))
        assertFalse(rules.skips(chapter("c1", "Chapter 5")))
    }

    @Test
    fun `a blank pattern matches nothing`() {
        val rules = ChapterSkipRules(titlePatterns = listOf("", "   "))
        assertFalse(rules.skips(chapter("c1", "Chapter 1")))
    }

    @Test
    fun `visible keeps the caller's order`() {
        val chapters = listOf(
            chapter("c1", "Chapter 1", 1.0),
            chapter("c2", "Credit page", 0.0),
            chapter("c3", "Chapter 2", 2.0)
        )
        val rules = ChapterSkipRules(titlePatterns = listOf("credit"))
        assertEquals(listOf("c1", "c3"), rules.visible(chapters).map { it.id })
    }

    @Test
    fun `rules round-trip through their stored form`() {
        val rules = ChapterSkipRules(
            numbers = setOf(12.0, 12.5, 169.0),
            titlePatterns = listOf("credit page", "scan group")
        )
        val decoded = ChapterSkipRules.decode(
            ChapterSkipRules.encodeNumbers(rules.numbers),
            ChapterSkipRules.encodePatterns(rules.titlePatterns)
        )
        assertEquals(rules, decoded)
    }

    @Test
    fun `whole numbers are written without a trailing decimal`() {
        assertEquals("12,12.5,169", ChapterSkipRules.encodeNumbers(setOf(169.0, 12.5, 12.0)))
    }

    @Test
    fun `decode drops junk instead of failing`() {
        val decoded = ChapterSkipRules.decode("12, abc, ,-3, 0, 14.5", "\n  \ncredit\n")
        assertEquals(setOf(12.0, 14.5), decoded.numbers)
        assertEquals(listOf("credit"), decoded.titlePatterns)
    }
}
