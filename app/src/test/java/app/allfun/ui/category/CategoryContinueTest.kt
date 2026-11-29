package app.allfun.ui.category

import app.allfun.data.content.ContentCategory
import app.allfun.data.db.ContinueRow
import app.allfun.data.db.MediaEntity
import app.allfun.data.model.MediaKind
import org.junit.Assert.assertEquals
import org.junit.Test

class CategoryContinueTest {

    private fun row(id: String, kind: MediaKind, inLibrary: Boolean = true) = ContinueRow(
        media = MediaEntity(
            id = id,
            kind = kind,
            sourceId = "source",
            sourceKey = id,
            title = id,
            inLibrary = inLibrary
        ),
        progressEpisodeId = "$id-e",
        progressPosition = 50,
        progressTotal = 100,
        progressUpdatedAt = 0
    )

    @Test
    fun continueIsScopedToTheCategoryAndToTheShelf() {
        val rows = listOf(
            row("movie", MediaKind.MOVIE),
            row("book", MediaKind.NOVEL),
            row("manga", MediaKind.MANGA),
            row("preview", MediaKind.NOVEL, inLibrary = false)
        )

        assertEquals(listOf("book"), rows.continueFor(ContentCategory.BOOKS).map { it.media.id })
        assertEquals(listOf("manga"), rows.continueFor(ContentCategory.MANGA).map { it.media.id })
        assertEquals(listOf("movie"), rows.continueFor(ContentCategory.MOVIES).map { it.media.id })
    }
}
