package com.lorebox.app.data

/** Lightweight, dependency-free HTML-to-text conversion for EPUB chapters. */
object HtmlText {
    private val commentRegex = Regex("(?is)<!--.*?-->")
    private val ignoredBlockRegex = Regex("(?is)<(script|style|head|title|svg|noscript)\\b[^>]*>.*?</\\1\\s*>")
    private val brRegex = Regex("(?i)<br\\s*/?>")
    private val blockBoundaryRegex = Regex(
        "(?i)</?(?:p|div|section|article|li|ul|ol|tr|table|blockquote|h[1-6]|figure|figcaption|header|footer|aside|nav|hr|pre|dt|dd)\\b[^>]*>"
    )
    private val anyTagRegex = Regex("<[^>]+>")
    private val entityRegex = Regex("&(#x[0-9a-fA-F]+|#\\d+|[a-zA-Z][a-zA-Z0-9]+);")
    private val horizontalSpaceRegex = Regex("[\\s\\u00A0]+")

    private val namedEntities = mapOf(
        "amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "apos" to "'",
        "nbsp" to " ", "ndash" to "–", "mdash" to "—", "hellip" to "…",
        "lsquo" to "‘", "rsquo" to "’", "ldquo" to "“", "rdquo" to "”",
        "bull" to "•", "middot" to "·", "copy" to "©", "reg" to "®", "trade" to "™",
        "deg" to "°", "times" to "×", "divide" to "÷", "laquo" to "«", "raquo" to "»",
        "eacute" to "é", "egrave" to "è", "agrave" to "à", "ccedil" to "ç",
        "uuml" to "ü", "ouml" to "ö", "auml" to "ä", "szlig" to "ß", "ntilde" to "ñ",
    )

    fun firstHeading(html: String): String? {
        val headingRegex = Regex("(?is)<h[1-3]\\b[^>]*>(.*?)</h[1-3]\\s*>")
        val raw = headingRegex.find(html)?.groupValues?.getOrNull(1) ?: return null
        return cleanInline(decodeEntities(raw.replace(anyTagRegex, " "))).take(90).ifBlank { null }
    }

    fun toParagraphs(html: String): List<String> {
        var working = commentRegex.replace(html, " ")
        working = ignoredBlockRegex.replace(working, " ")
        working = brRegex.replace(working, "\n")
        working = blockBoundaryRegex.replace(working, "\n\n")
        working = anyTagRegex.replace(working, "")
        working = decodeEntities(working)

        return working.split('\n')
            .map { cleanInline(it) }
            .filter { it.isNotEmpty() }
    }

    private fun cleanInline(value: String): String =
        horizontalSpaceRegex.replace(value, " ").trim()

    fun decodeEntities(input: String): String {
        if ('&' !in input) return input
        return entityRegex.replace(input) { match ->
            val token = match.groupValues[1]
            when {
                token.startsWith("#x", ignoreCase = true) -> {
                    val code = token.substring(2).toIntOrNull(16)
                    codePointToString(code) ?: match.value
                }

                token.startsWith("#") -> {
                    val code = token.substring(1).toIntOrNull()
                    codePointToString(code) ?: match.value
                }

                else -> namedEntities[token.lowercase()] ?: match.value
            }
        }
    }

    private fun codePointToString(codePoint: Int?): String? {
        if (codePoint == null || codePoint <= 0 || codePoint > 0x10FFFF) return null
        if (codePoint in 0xD800..0xDFFF) return null
        return String(Character.toChars(codePoint))
    }
}
