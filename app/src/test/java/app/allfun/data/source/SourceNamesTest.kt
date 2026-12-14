package app.allfun.data.source

import org.junit.Assert.assertEquals
import org.junit.Test

class SourceNamesTest {

    @Test
    fun `an extension with one source keeps its plain name`() {
        val names = sourceDisplayNames(listOf("Asura Scans" to "en"))
        assertEquals(listOf("Asura Scans"), names)
    }

    @Test
    fun `sources that share a name are tagged with their language`() {
        val names = sourceDisplayNames(
            listOf("MangaDex" to "en", "MangaDex" to "es", "MangaDex" to "pt-br")
        )
        assertEquals(listOf("MangaDex (EN)", "MangaDex (ES)", "MangaDex (PT-BR)"), names)
    }

    @Test
    fun `only the repeated name is tagged in a mixed extension`() {
        val names = sourceDisplayNames(
            listOf("MangaDex" to "en", "MangaDex" to "fr", "Batoto" to "en")
        )
        assertEquals(listOf("MangaDex (EN)", "MangaDex (FR)", "Batoto"), names)
    }

    @Test
    fun `two sources sharing a name and language are numbered`() {
        val names = sourceDisplayNames(
            listOf("MangaDex" to "en", "MangaDex" to "en", "MangaDex" to "en")
        )
        assertEquals(
            listOf("MangaDex (EN)", "MangaDex (EN 2)", "MangaDex (EN 3)"),
            names
        )
    }

    @Test
    fun `a source without a language is still distinguishable`() {
        val names = sourceDisplayNames(listOf("Local" to "", "Local" to " "))
        assertEquals(listOf("Local (?)", "Local (? 2)"), names)
    }

    @Test
    fun `names and order are preserved for a single normal extension`() {
        val sources = listOf("Alpha" to "en", "Beta" to "ja", "Gamma" to "es")
        assertEquals(listOf("Alpha", "Beta", "Gamma"), sourceDisplayNames(sources))
    }

    @Test
    fun `already tagged names are left alone`() {
        val once = sourceDisplayNames(listOf("MangaDex" to "en", "MangaDex" to "es"))
        val twice = sourceDisplayNames(once.map { it to "" })
        assertEquals(once, twice)
    }

    @Test
    fun `tagging ignores surrounding whitespace in the name`() {
        val names = sourceDisplayNames(listOf("MangaDex " to "en", " MangaDex" to "es"))
        assertEquals(listOf("MangaDex (EN)", "MangaDex (ES)"), names)
    }

    @Test
    fun `an empty extension has no names`() {
        assertEquals(emptyList<String>(), sourceDisplayNames(emptyList()))
    }
}
