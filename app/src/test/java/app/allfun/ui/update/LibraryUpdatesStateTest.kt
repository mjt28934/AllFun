package app.allfun.ui.update

import app.allfun.data.db.MediaEntity
import app.allfun.data.model.MediaKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Wording and layout rules for the Library updates screen's header. */
class LibraryUpdatesStateTest {

    private fun title(id: String, newChapters: Int) = MediaEntity(
        id = id,
        kind = MediaKind.MANGA,
        sourceId = "src",
        sourceKey = "manga:test",
        title = "Title $id",
        newChapterCount = newChapters
    )

    @Test
    fun summaryCountsNewChaptersWithTheRightWord() {
        val one = LibraryUpdatesViewModel.State(updated = listOf(title("a", 1)))
        assertEquals("1 new chapter", one.summary)

        val many = LibraryUpdatesViewModel.State(updated = listOf(title("a", 2), title("b", 3)))
        assertEquals("5 new chapters", many.summary)
    }

    @Test
    fun theCheckLineWaitsForTheFirstCheck() {
        assertFalse(LibraryUpdatesViewModel.State(everChecked = false).showCheckInfo)
        assertTrue(LibraryUpdatesViewModel.State(everChecked = true).showCheckInfo)
    }
}
