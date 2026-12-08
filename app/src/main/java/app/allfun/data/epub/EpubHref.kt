package app.allfun.data.epub

import java.io.ByteArrayOutputStream

/**
 * Turns an EPUB href into the path of the file it names.
 *
 * An href is a URL, so a chapter called `Chapter 1.xhtml` is written `Chapter%201.xhtml`
 * in the OPF, the nav document and the NCX, while the archive entry keeps the literal
 * name. The spine used to keep the escaped form, so every book with a space, an accent or
 * a `#` in a file name failed the import: `BookPaths.resolve` looks for the literal name
 * and the escaped one does not exist. Decoding belongs here, once, at the point the
 * manifest is read.
 *
 * `java.net.URLDecoder` is the obvious tool and the wrong one: it is for
 * `application/x-www-form-urlencoded`, where `+` means a space. A file named
 * `Chapter 1+2.xhtml` is a legitimate name, so a plus must survive as a plus.
 *
 * Only `%XX` sequences are decoded, as UTF-8, because that is what makes `%C3%A9` an `é`
 * instead of two characters. A stray `%` that is not followed by two hex digits is kept
 * literally rather than rejected: a publisher's typo should cost the title of one chapter,
 * not the whole book.
 */
object EpubHref {

    fun decode(href: String): String {
        if (href.indexOf('%') < 0) return href
        val out = StringBuilder(href.length)
        val pending = ByteArrayOutputStream()
        fun flush() {
            if (pending.size() > 0) {
                out.append(String(pending.toByteArray(), Charsets.UTF_8))
                pending.reset()
            }
        }
        var index = 0
        while (index < href.length) {
            val char = href[index]
            if (char == '%' && index + 2 < href.length) {
                val high = hex(href[index + 1])
                val low = hex(href[index + 2])
                if (high >= 0 && low >= 0) {
                    pending.write(high * 16 + low)
                    index += 3
                    continue
                }
            }
            flush()
            out.append(char)
            index++
        }
        flush()
        return out.toString()
    }

    private fun hex(char: Char): Int = when (char) {
        in '0'..'9' -> char - '0'
        in 'a'..'f' -> char - 'a' + 10
        in 'A'..'F' -> char - 'A' + 10
        else -> -1
    }
}
