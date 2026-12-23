package com.lorebox.app.data

import java.math.BigInteger

/** Ordering and filtering rules for pages inside a comic archive. */
object ComicArchive {
    val imageExtensions = setOf("jpg", "jpeg", "png", "webp")

    fun isImageEntry(name: String): Boolean {
        if (name.endsWith("/")) return false
        val normalized = name.replace('\\', '/')
        val segments = normalized.split('/')
        if (segments.any { it.equals("__MACOSX", ignoreCase = true) }) return false
        val base = segments.lastOrNull()?.takeIf { it.isNotEmpty() } ?: return false
        if (base.startsWith(".")) return false
        val dot = base.lastIndexOf('.')
        if (dot <= 0 || dot == base.length - 1) return false
        return base.substring(dot + 1).lowercase() in imageExtensions
    }

    fun pageEntries(names: Iterable<String>): List<String> =
        names.filter(::isImageEntry).sortedWith { a, b -> compareNatural(a, b) }

    /**
     * Case-insensitive natural ordering so "page2" comes before "page10".
     * Number runs are compared numerically; ties fall back to a stable text compare.
     */
    fun compareNatural(a: String, b: String): Int {
        var i = 0
        var j = 0
        while (i < a.length && j < b.length) {
            val ca = a[i]
            val cb = b[j]
            if (ca.isDigit() && cb.isDigit()) {
                var ei = i
                while (ei < a.length && a[ei].isDigit()) ei++
                var ej = j
                while (ej < b.length && b[ej].isDigit()) ej++
                val na = BigInteger(a.substring(i, ei))
                val nb = BigInteger(b.substring(j, ej))
                val cmp = na.compareTo(nb)
                if (cmp != 0) return cmp
                // Equal numeric value: fewer leading zeros sorts first.
                val lengthCmp = (ei - i).compareTo(ej - j)
                if (lengthCmp != 0) return lengthCmp
                i = ei
                j = ej
            } else {
                val lowerA = ca.lowercaseChar()
                val lowerB = cb.lowercaseChar()
                if (lowerA != lowerB) return lowerA.compareTo(lowerB)
                i++
                j++
            }
        }
        val remaining = (a.length - i).compareTo(b.length - j)
        return if (remaining != 0) remaining else a.compareTo(b)
    }
}
