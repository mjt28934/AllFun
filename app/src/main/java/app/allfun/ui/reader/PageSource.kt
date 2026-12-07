package app.allfun.ui.reader

/**
 * Where a page's bytes come from, decided from the string the source produced.
 *
 * A page list is just strings, and they arrive in three shapes: an HTTP URL, a `content://`
 * URI from the download folder, or a plain filesystem path written by an importer. Telling
 * them apart sounds trivial and is not, because a URI parser treats `C:\Comics\1.jpg` as a
 * URI with the scheme "c". Sending that to the network would make every imported page blank
 * on Windows-authored files, so a one-character scheme is deliberately read as a drive
 * letter.
 *
 * Deliberately built from string inspection rather than `android.net.Uri`: that class is an
 * unmocked stub in a plain JVM test, so using it here would make the one rule that decides
 * whether a page can be read at all the one rule that cannot be tested.
 */
internal data class PageSource(val kind: Kind, val path: String?) {

    enum class Kind { HTTP, CONTENT, FILE }

    companion object {
        fun of(raw: String): PageSource {
            val trimmed = raw.trim()
            val scheme = schemeOf(trimmed)
            return when (scheme) {
                "http", "https" -> PageSource(Kind.HTTP, null)
                "content" -> PageSource(Kind.CONTENT, null)
                // A file URI's path is what follows the authority. `file:///a/b` and
                // `file://localhost/a/b` both mean /a/b; the part after "file://" up to the
                // next slash is a host, and is empty in the common case.
                "file" -> PageSource(Kind.FILE, fileUriPath(trimmed))
                // No scheme at all: a bare path, as written by an importer.
                null -> PageSource(Kind.FILE, trimmed)
                // Some other protocol is not something a page can be; fall back to the
                // network, which will fail cleanly and let the ordinary image path try.
                else -> PageSource(Kind.HTTP, null)
            }
        }

        /**
         * The scheme in [raw], or null when it is a plain path.
         *
         * A scheme is letters before a colon. A single letter is a Windows drive, not a
         * protocol, and a colon later in the string (as in `C:\a` or a path containing
         * `chapter:1`) is not a scheme at all. Android paths and URLs both only need
         * [a-zA-Z0-9+.-], so anything else means "this is a path".
         */
        private fun schemeOf(raw: String): String? {
            val colon = raw.indexOf(':')
            if (colon <= 1) return null
            val candidate = raw.substring(0, colon)
            if (!candidate.first().isLetter()) return null
            if (!candidate.all { it.isLetterOrDigit() || it == '+' || it == '-' || it == '.' }) {
                return null
            }
            return candidate.lowercase()
        }

        /** The filesystem path a `file:` URI points at. */
        private fun fileUriPath(raw: String): String {
            // Strip "file://" (or "file:" on its own), then any host component.
            val rest = raw.substringAfter(':', "").removePrefix("//")
            val path = if (raw.substringAfter(':', "").startsWith("//")) {
                // "//host/path" or "///path"; anything before the first slash is a host.
                val slash = rest.indexOf('/')
                if (slash == -1) "/" else rest.substring(slash)
            } else {
                rest
            }
            return path.ifEmpty { "/" }
        }
    }
}
