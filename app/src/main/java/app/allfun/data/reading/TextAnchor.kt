package app.allfun.data.reading

/**
 * Bookmarks store a permille position, which drifts when a provider re-publishes a
 * chapter with an extra paragraph or a changed header. The saved quote is the stable
 * part: on open, search for it in the current chapter text and use its real position.
 *
 * When the quote is missing or no longer present, the stored position is the fallback —
 * never zero, because "jump to the top" loses the reader's place.
 */
object TextAnchor {

    /**
     * Returns where [quote] now starts in [chapterText], as permille (0..1000), or null
     * when the quote is blank or absent.
     */
    fun locate(quote: String?, chapterText: String): Int? {
        val needle = normalize(quote.orEmpty())
        if (needle.isEmpty() || chapterText.isEmpty()) return null
        val haystack = normalize(chapterText)
        if (haystack.length < needle.length) return null
        val index = haystack.indexOf(needle)
        if (index < 0) return null
        if (haystack.length == needle.length) return 0
        return (index * 1000 / haystack.length).coerceIn(0, 1000)
    }

    /**
     * The position to actually scroll to: the live location of the saved quote when it
     * can be found, otherwise the position recorded when the bookmark was created.
     */
    fun resolve(quote: String?, chapterText: String, storedPermille: Int): Int {
        val stored = storedPermille.coerceIn(0, 1000)
        return locate(quote, chapterText) ?: stored
    }

    /** Collapses runs of whitespace so reflowed HTML still matches the stored quote. */
    private fun normalize(value: String): String =
        value.replace(Regex("\\s+"), " ").trim()

    /**
     * Chapter markup reduced to the text a reader sees, for matching a quote against a
     * provider's HTML. Script/style bodies are dropped so their contents never match.
     */
    fun plainText(html: String): String {
        if (html.isEmpty()) return ""
        val withoutBlocks = html
            .replace(Regex("(?is)<(script|style)\\b[^>]*>.*?</\\1>"), " ")
            .replace(Regex("(?i)<br\\s*/?>"), " ")
            .replace(Regex("(?i)</(p|div|h[1-6]|li|blockquote|tr)>"), " ")
        return normalize(withoutBlocks.replace(Regex("<[^>]*>"), " "))
    }
}
