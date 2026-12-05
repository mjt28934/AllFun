package app.allfun.data.repo

import app.allfun.data.db.EpisodeEntity

/**
 * The chapter number a provider actually meant, read from its own text.
 *
 * Extensions disagree about where the number lives. Keiyoushi sources fill `chapter_number`
 * and only sometimes repeat it in `name`; others report `-1` and put the real number in the
 * title; LNReader publishes `chapterNumber` for some novels and a bare title for the rest.
 * [KomikkuMediaSource] already had a private version of this rule to keep a chapter list in
 * reading order. That copy only answered "what do I sort by"; the same number is also what
 * a reader means by "skip chapter 12", so the rule now lives here once and both callers use
 * it.
 *
 * The parsing is deliberately narrow. A number is only recognised when the text marks it as
 * a chapter number (a `ch.` / `chapter` / `#` prefix, or a number at the very start of a
 * bare title) and the number is plausible. Guessing more aggressively is how a title such as
 * "Volume 3" becomes chapter 3 and the list silently reorders itself.
 */
object ChapterNumbers {

    /**
     * Words that introduce a chapter number. Longest first so `chapter` wins over `ch`.
     * Word boundaries matter: `march 5` must not read as `ch 5`.
     */
    private val NUMBER_PREFIX = Regex(
        """(?:^|[^\p{L}])(?:chapter|chap|ch|episode|ep|vol|volume|#)\s*[.:\-]?\s*(\d+(?:\.\d+)?)""",
        RegexOption.IGNORE_CASE
    )

    /** A number that opens a title on its own, as most providers publish it. */
    private val LEADING_NUMBER = Regex("""^\s*(\d+(?:\.\d+)?)(?:\s|$|[:.\-])""")

    /**
     * A number written into a title, or null when the title does not commit to one.
     *
     * Negative values are what most extensions report for a chapter with no number (a
     * one-shot, an extra, a "thanks for reading" page), so they mean "unknown", not "-1".
     */
    fun fromTitle(title: String): Double? {
        if (title.isBlank()) return null
        val prefixed = NUMBER_PREFIX.find(title)
            ?.groupValues?.getOrNull(1)?.toDoubleOrNull()
        if (prefixed != null && prefixed >= 0.0) return prefixed
        val leading = LEADING_NUMBER.find(title)
            ?.groupValues?.getOrNull(1)?.toDoubleOrNull()
        if (leading != null && leading >= 0.0) return leading
        return null
    }

    /**
     * The number to trust for [episode]: the provider's own field when it is a real number,
     * otherwise one recovered from the title, otherwise the stored value unchanged.
     *
     * The stored value is kept as the last resort rather than replaced with null so a source
     * that publishes nothing parseable keeps whatever allfun already sorted by, and a
     * re-sort cannot reshuffle a list that had no numbers to begin with.
     */
    fun of(episode: EpisodeEntity): Double =
        of(episode.number, episode.title)

    /**
     * The same rule for a unit that has not been stored yet. [number] is the provider's
     * field, which may be `-1`.
     */
    fun of(number: Double, title: String): Double {
        if (number.isFinite() && number >= 0.0 && number != 0.0) return number
        val parsed = fromTitle(title)
        if (parsed != null) return parsed
        // Number 0 is the convention for specials, so it survives as 0 when the title adds
        // nothing; a negative field is replaced by 0 rather than leaking through.
        return if (number.isFinite() && number > 0.0) number else 0.0
    }
}
