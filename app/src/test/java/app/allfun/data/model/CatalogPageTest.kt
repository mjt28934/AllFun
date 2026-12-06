package app.allfun.data.model

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The catalogue's "is there another page?" answer.
 *
 * It used to be `items.isNotEmpty()`, which is true forever: a provider that returns the
 * same twenty rows for every page number kept the Load more button alive indefinitely and
 * every tap fetched rows the list already had.
 */
class CatalogPageTest {

    private fun stubs(count: Int) = List(count) { MediaStub(key = "k$it", title = "T$it") }

    @Test
    fun `a full page from a fixed-size provider probably has another one`() {
        assertTrue(CatalogPage.of(stubs(40), pageSize = 40).hasMore)
    }

    @Test
    fun `a short page is the end even when rows arrived`() {
        // This is the case the old rule got wrong: rows came back, so it said "more".
        assertFalse(CatalogPage.of(stubs(3), pageSize = 40).hasMore)
    }

    @Test
    fun `an empty page is the end`() {
        assertFalse(CatalogPage.of(emptyList(), pageSize = 40).hasMore)
    }

    @Test
    fun `a provider of unknown page size is never assumed to be finished`() {
        // pageSize 0 means the source does not publish its size, so a short page carries
        // no information; ending the list there could hide the rest of a catalogue.
        assertFalse(CatalogPage.of(stubs(5), pageSize = 0).hasMore)
    }

    @Test
    fun `an over-full page still counts as more`() {
        // Providers pad or ignore the limit; that is not evidence of the end.
        assertTrue(CatalogPage.of(stubs(45), pageSize = 40).hasMore)
    }

    @Test
    fun `the empty constant reports no more`() {
        assertFalse(CatalogPage.Empty.hasMore)
        assertTrue(CatalogPage.Empty.items.isEmpty())
    }
}
