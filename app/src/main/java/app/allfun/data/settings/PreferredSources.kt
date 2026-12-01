package app.allfun.data.settings

/**
 * Encoding for the "which provider did I pick for this title" preference.
 *
 * The key is `<CATEGORY>|<normalised title>` and the value is a source id, stored one
 * entry per line. [titleKey] strips punctuation from titles, so the key contains exactly
 * one `|`; the value is everything after the last one. Splitting on every separator and
 * taking `parts[0]` as the key collapsed every title to just the category name, which made
 * a second pick overwrite the first and no title ever found its preference again.
 *
 * Entries written by that older build decode correctly here: `MOVIES|one piece|stremio`
 * reads back as key `MOVIES|one piece`. The occasional malformed `MOVIES|stremio` line
 * from that bug decays into a key that never matches a lookup, so it is harmless.
 */
internal object PreferredSources {

    fun decode(raw: String?): Map<String, String> {
        if (raw.isNullOrBlank()) return emptyMap()
        return buildMap {
            raw.lineSequence().forEach { line ->
                val trimmed = line.trim()
                if (trimmed.isEmpty()) return@forEach
                val separator = trimmed.lastIndexOf('|')
                // A key always has a category prefix, so the first separator is required.
                if (separator <= 0 || trimmed.indexOf('|') == separator) return@forEach
                val key = trimmed.substring(0, separator).trim()
                val sourceId = trimmed.substring(separator + 1).trim()
                if (key.isBlank() || sourceId.isBlank()) return@forEach
                put(key, sourceId)
            }
        }
    }

    fun encode(values: Map<String, String>): String =
        values.entries
            .filter { it.key.contains('|') && it.key.isNotBlank() && it.value.isNotBlank() }
            .distinctBy { it.key }
            .joinToString("\n") { entry -> "${entry.key}|${entry.value}" }

    /**
     * Merges a restored map into the choices already on the device.
     *
     * An empty [restored] map is what a backup written before this preference was carried
     * in backups looks like, so it means "the file has no opinion" and must leave [current]
     * alone. Otherwise restoring a backup would look like a deliberate reset and throw away
     * every per-title choice on the device.
     */
    fun restored(current: Map<String, String>, restored: Map<String, String>): Map<String, String> =
        if (restored.isEmpty()) current else current + restored
}
