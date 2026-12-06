package app.allfun.data.repo

import app.allfun.data.db.EpisodeEntity

/**
 * Chapters the reader does not want to see, by the rules Komikku's "skip chapters" setting
 * offers.
 *
 * Every long-running title eventually grows entries nobody reads: a scan group's credit
 * page, a "Chapter 12.5 - bonus" that repeats 12, an announcement disguised as a chapter.
 * Komikku lets a user exclude them by pattern. This is the same idea as a small, pure rule
 * set so it can be pinned by tests instead of living inside a screen.
 *
 * Two things are deliberate:
 *
 * - A blank rule matches nothing. An empty list must not filter the whole chapter list,
 *   which is what a naive `contains("")` would do.
 * - A pattern is plain text unless it is wrapped in slashes. That is the one thing a user
 *   needs to know, and it avoids the trap of every tag being read as a regex: `[scan]` is a
 *   valid character class, so a "regex by default" rule would silently hide every chapter
 *   whose title contains an s, c, a or n.
 */
data class ChapterSkipRules(
    /** Chapter numbers to hide, e.g. the filler volume. */
    val numbers: Set<Double> = emptySet(),
    /** Titles containing any of these, case-insensitive. Plain text or a regex. */
    val titlePatterns: List<String> = emptyList()
) {

    val isEmpty: Boolean get() = numbers.isEmpty() && titlePatterns.isEmpty()

    /**
     * True when [episode] should be hidden.
     *
     * [number] is passed in because the number that matters is the recognised one
     * ([ChapterNumbers.of]), not necessarily the stored field.
     */
    fun skips(episode: EpisodeEntity, number: Double = ChapterNumbers.of(episode)): Boolean {
        if (isEmpty) return false
        // 0.0 means "no number" for specials, so a rule set listing 0 must not swallow every
        // one-shot in the library. Only an explicitly numbered chapter can match.
        if (number != 0.0 && numbers.contains(number)) return true
        return matchers.any { it.matches(episode.title) }
    }

    /** Applies the rules while keeping the caller's order. */
    fun visible(chapters: List<EpisodeEntity>): List<EpisodeEntity> =
        if (isEmpty) chapters else chapters.filterNot { skips(it) }

    /**
     * One pattern against one title.
     *
     * Plain text is a case-insensitive substring, which is what a user typing a tag expects.
     * A regex is written between slashes (`/chapter \d+\.5/`), the usual convention; without
     * the slashes `[scan]` would be a character class and match almost every title. A regex
     * that fails to compile falls back to the substring, slashes and all, so a half-typed
     * pattern never hides the whole chapter list or throws.
     *
     * Patterns are compiled once per rules instance instead of once per chapter; a long
     * series used to recompile every regex for every title in the list.
     */
    private class TitleMatcher(val regex: Regex?, val text: String) {
        fun matches(title: String): Boolean =
            regex?.containsMatchIn(title) ?: title.contains(text, ignoreCase = true)
    }

    private val matchers: List<TitleMatcher> by lazy {
        titlePatterns.mapNotNull { pattern ->
            val body = pattern.trim()
            if (body.isEmpty()) return@mapNotNull null
            val regex = if (body.length > 2 && body.startsWith('/') && body.endsWith('/')) {
                runCatching {
                    Regex(body.substring(1, body.length - 1), RegexOption.IGNORE_CASE)
                }.getOrNull()
            } else {
                null
            }
            TitleMatcher(regex, body)
        }
    }

    companion object {
        /** Rules as stored in settings: `numbers` are comma separated, one pattern per line. */
        fun decode(numbers: String?, patterns: String?): ChapterSkipRules {
            val parsedNumbers = numbers.orEmpty()
                .split(',')
                .mapNotNull { it.trim().toDoubleOrNull() }
                .filter { it > 0.0 }
                .toSet()
            val parsedPatterns = patterns.orEmpty()
                .lineSequence()
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .toList()
            return ChapterSkipRules(parsedNumbers, parsedPatterns)
        }

        fun encodeNumbers(numbers: Set<Double>): String =
            numbers.sorted().joinToString(",") { format(it) }

        fun encodePatterns(patterns: List<String>): String =
            patterns.map { it.trim() }.filter { it.isNotEmpty() }.joinToString("\n")

        /** Trailing `.0` is dropped so `12` and `12.0` write the same text. */
        private fun format(value: Double): String =
            if (value == value.toLong().toDouble()) value.toLong().toString() else value.toString()
    }
}
