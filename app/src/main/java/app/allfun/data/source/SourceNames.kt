package app.allfun.data.source

import java.util.Locale

/**
 * Display names for the sources one extension exposes, in the order it exposes them.
 *
 * A Tachiyomi/Komikku extension may publish the same [Pair.first] more than once and rely
 * on its language to tell the copies apart: MangaDex ships one source per language, every
 * one of them named "MangaDex". Registering those rows by name alone produces dozens of
 * identical lines in the Sources sheet and in the Browse source filter, with no way to
 * choose the one that carries the chapters a reader wants.
 *
 * The language is therefore appended only where it is needed to disambiguate, so an
 * extension with one source keeps its plain name and nothing already-unique changes.
 * Two entries that also share a language are numbered, because repeating the same label
 * would leave the list ambiguous again. Feeding already-tagged names back in changes
 * nothing, so a repair pass settles after it has run once.
 */
fun sourceDisplayNames(sources: List<Pair<String, String?>>): List<String> {
    if (sources.isEmpty()) return emptyList()
    val keys = sources.map { it.first.trim() }
    val occurrences = keys.groupingBy { it }.eachCount()
    val seen = HashMap<String, Int>()
    return sources.mapIndexed { index, (rawName, rawLang) ->
        val base = keys[index]
        if (occurrences.getValue(base) <= 1) return@mapIndexed rawName
        val tag = rawLang?.trim().orEmpty().uppercase(Locale.ROOT).ifBlank { "?" }
        val plain = "$base ($tag)"
        val repeat = (seen[plain] ?: 0) + 1
        seen[plain] = repeat
        if (repeat == 1) plain else "$base ($tag $repeat)"
    }
}
