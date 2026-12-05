package app.allfun.data.importer

/**
 * The rules for reading a CBZ/ZIP comic archive, separated from the zip handling so the part
 * that decides page order is unit tested.
 *
 * A CBZ is a zip of images in filename order, and filename order is the whole problem. Sorted
 * as text, `page10.jpg` comes before `page2.jpg` and a 200-page chapter is shuffled. Sorting by
 * the numeric runs inside each name is what every comic reader does, and getting it wrong is
 * silent: the pages still open, just in the wrong order.
 *
 * Two smaller rules matter as much. Only image entries count (a zip may carry `Thumbs.db`,
 * `ComicInfo.xml` or a `__MACOSX/` tree), and directory entries are not pages. Both are checked
 * here by name, before any file is written, so an archive full of thumbnails fails with a clear
 * message instead of importing a one-page title.
 */
object ComicArchive {

    /** Extensions a page can plausibly have. Checked case-insensitively. */
    private val IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp", "gif", "avif", "bmp")

    /** True for an entry that should be read as a page. */
    fun isPage(name: String): Boolean {
        if (name.endsWith("/") || name.endsWith("\\")) return false
        // Archive tooling on macOS leaves AppleDouble resource forks (`._page1.jpg`) and a
        // `__MACOSX/` tree beside the real files. They are images by name, so an extension
        // check alone would show every page twice on a Mac-made CBZ.
        if (name.startsWith("__MACOSX/")) return false
        if (name.substringAfterLast('/').startsWith("._")) return false
        // A dot-file such as .DS_Store has no extension and is not a page.
        val extension = name.substringAfterLast('.', "")
        if (extension.isEmpty()) return false
        return extension.lowercase() in IMAGE_EXTENSIONS
    }

    /**
     * The archive's page entries in reading order.
     *
     * An entry is kept only when [isPage] accepts it, so callers never have to filter the
     * result again; the order is [naturalCompare] over the full entry path, which keeps pages
     * of different subdirectories from interleaving wrongly (`ch1/2.jpg` before `ch1/10.jpg`).
     */
    fun pages(entries: List<String>): List<String> =
        entries.filter(::isPage).sortedWith(::naturalCompare)

    /**
     * Compares two names by their numeric runs, then by text.
     *
     * `page2` sorts before `page10`, and `chapter 2/page1` before `chapter 10/page1`. Digits are
     * compared as numbers, everything else character by character with case folded, so a name
     * that differs only in case keeps a stable order.
     *
     * A very long digit run would overflow an `Int`; those are compared by length first, which
     * is correct for any run too large to hold and cheap for all the real ones.
     */
    fun naturalCompare(a: String, b: String): Int {
        var i = 0
        var j = 0
        while (i < a.length && j < b.length) {
            val ca = a[i]
            val cb = b[j]
            if (ca.isDigit() && cb.isDigit()) {
                val startA = i
                while (i < a.length && a[i].isDigit()) i++
                val startB = j
                while (j < b.length && b[j].isDigit()) j++
                val runA = a.substring(startA, i).trimStart('0').ifEmpty { "0" }
                val runB = b.substring(startB, j).trimStart('0').ifEmpty { "0" }
                if (runA.length != runB.length) return runA.length - runB.length
                val byDigits = runA.compareTo(runB)
                if (byDigits != 0) return byDigits
                // Equal numbers: a longer run of leading zeroes wins, so `01` and `1` still
                // order the same way on every device instead of comparing equal.
                val widthA = i - startA
                val widthB = j - startB
                if (widthA != widthB) return widthA - widthB
            } else {
                val la = ca.lowercaseChar()
                val lb = cb.lowercaseChar()
                if (la != lb) return la.compareTo(lb)
                i++
                j++
            }
        }
        return (a.length - i) - (b.length - j)
    }
}
