package com.lorebox.app.data.source

import com.lorebox.app.data.SectionInfo
import com.lorebox.app.data.SourceInfo
import com.lorebox.app.data.SourceKind
import com.lorebox.app.data.SourceOrigin

/** One row of titles on Home: one section of one source, shown as a horizontal shelf. */
data class ShelfSpec(
    val source: Source,
    val section: SectionInfo,
    /** Shelf key, "sourceId::sectionId". Also the key of its [ShelfState] in [CatalogFeed]. */
    val key: String,
) {
    val sourceId: String get() = source.info.id
    val sectionId: String get() = section.id
    val title: String get() = section.label
    val sourceName: String get() = source.info.name
    val kind: SourceKind get() = source.info.kind
    val origin: SourceOrigin get() = source.info.origin
}

/**
 * Decides which catalog shelves Home's feed shows.
 *
 * Installed add-ons come first — what you installed is at the top — then the built-in catalogs.
 * One add-on never floods the feed:
 * - a Stremio addon, Lorebox plugin or built-in catalog shows up to [SECTIONS_PER_SOURCE] of its sections;
 * - a Komikku extension, which can expose dozens of language sources as separate [Source]s, counts
 *   once: only its first source contributes its sections. The rest stay one tap away under
 *   "All sources".
 *
 * [forKind] powers the Movies & shows / Comics & manhwa / Books & novels tabs and [forYou] is a
 * lighter mix of one shelf per add-on across every kind.
 */
object HomeShelves {
    const val SECTIONS_PER_SOURCE = 2
    const val MAX_PER_KIND = 16
    const val MAX_FOR_YOU = 8

    fun forKind(sources: List<Source>, kind: SourceKind): List<ShelfSpec> =
        pick(sources.filter { it.info.kind == kind }, max = MAX_PER_KIND, perSource = SECTIONS_PER_SOURCE)

    fun forYou(sources: List<Source>): List<ShelfSpec> =
        pick(sources, max = MAX_FOR_YOU, perSource = 1)

    /** The unit an add-on contributes: one per Stremio addon / plugin / built-in source, one per Komikku extension. */
    fun groupKey(info: SourceInfo): String {
        if (info.origin != SourceOrigin.KOMIKKU) return info.id
        // Komikku ids look like "komikku:<package>:<sourceId>"; every language source of one
        // extension shares the package, so the package is what identifies the extension.
        val rest = info.id.removePrefix("komikku:")
        return rest.substringBeforeLast(':', missingDelimiterValue = rest)
    }

    private fun pick(sources: List<Source>, max: Int, perSource: Int): List<ShelfSpec> {
        // Installed add-ons first, built-ins after; sortedBy is stable so each keeps its own order.
        val ordered = sources.sortedBy { if (it.info.origin == SourceOrigin.BUILTIN) 1 else 0 }
        val seenGroups = HashSet<String>()
        val shelves = ArrayList<ShelfSpec>()
        for (source in ordered) {
            if (shelves.size >= max) break
            if (!seenGroups.add(groupKey(source.info))) continue
            val sections = runCatching { source.sections }.getOrDefault(emptyList()).take(perSource)
            for (section in sections) {
                if (shelves.size >= max) break
                shelves += ShelfSpec(source = source, section = section, key = "${source.info.id}::${section.id}")
            }
        }
        return shelves
    }
}
