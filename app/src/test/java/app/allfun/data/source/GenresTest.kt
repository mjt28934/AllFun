package app.allfun.data.source

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Extensions on extensions-lib 1.6 set `SManga.genres` and leave `genre` null; older ones
 * only set the comma separated string. Both must reach the detail screen.
 */
class GenresTest {

    @Test
    fun `the list from a 1_6 extension is used as is`() {
        assertEquals(
            listOf("Action", "Romance"),
            Genres.merge(listOf("Action", "Romance"), null)
        )
    }

    @Test
    fun `an older single string is split`() {
        assertEquals(
            listOf("Action", "Comedy", "Drama"),
            Genres.merge(emptyList(), "Action, Comedy; Drama")
        )
    }

    @Test
    fun `the list wins when it holds anything`() {
        assertEquals(
            listOf("Isekai"),
            Genres.merge(listOf("Isekai"), "Action, Comedy")
        )
    }

    @Test
    fun `a list of blank values falls back to the string`() {
        assertEquals(
            listOf("Action"),
            Genres.merge(listOf(" ", ""), "Action")
        )
    }

    @Test
    fun `values are trimmed and blanks dropped`() {
        assertEquals(
            listOf("Action", "Comedy"),
            Genres.merge(listOf(" Action ", "", "Comedy"), null)
        )
    }

    @Test
    fun `the same tag in two cases is shown once`() {
        assertEquals(
            listOf("Action", "Romance"),
            Genres.merge(listOf("Action", "action", "Romance"), null)
        )
    }

    @Test
    fun `no genres at all is an empty list`() {
        assertEquals(emptyList<String>(), Genres.merge(emptyList(), null))
    }
}
