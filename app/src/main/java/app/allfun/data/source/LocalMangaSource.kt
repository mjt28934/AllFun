package app.allfun.data.source

import app.allfun.data.db.EpisodeDao
import app.allfun.data.db.MediaDao
import app.allfun.data.importer.BookPaths
import app.allfun.data.importer.ComicArchive
import app.allfun.data.model.SourceType
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Imported CBZ/ZIP comics, read from AllFun's private book directory.
 *
 * The title, chapter and page count live in the database like every other source; only the
 * page *list* is read from disk, because the files on disk are the authority and a stored copy
 * would go stale if the folder were moved or cleaned. Listing the directory is one call, and
 * [ComicArchive] gives the same order the import used, so a page list is never out of order
 * after a restart.
 *
 * The result is a `file://` URI, which Coil already loads without a network client. Pages are
 * `Uri.fromFile`-encoded rather than string-concatenated so a filename with a space or `#` in it
 * still opens.
 */
class LocalMangaSource(
    mediaDao: MediaDao,
    episodeDao: EpisodeDao,
    private val booksRoot: File
) : DbBackedSource(mediaDao, episodeDao) {

    override val id = SourceIds.LOCAL_MANGA
    override val name = "Imported comics"
    override val type = SourceType.MANGA
    override val supportsDownloads get() = false

    override suspend fun pages(key: String, unitId: String): List<String> = withContext(Dispatchers.IO) {
        val row = row(key) ?: return@withContext emptyList()
        val dir = runCatching { BookPaths.bookDir(booksRoot, row.id) }.getOrNull()
            ?: return@withContext emptyList()
        if (!dir.isDirectory) return@withContext emptyList()
        val names = dir.walkTopDown()
            .filter { it.isFile }
            .map { it.relativeTo(dir).invariantSeparatorsPath }
            .toList()
        ComicArchive.pages(names).mapNotNull { relative ->
            BookPaths.resolve(dir, relative)?.let { Uri.fromFile(it).toString() }
        }
    }
}
