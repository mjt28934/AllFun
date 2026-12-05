package app.allfun.data.importer

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.room.withTransaction
import app.allfun.data.Ids
import app.allfun.data.db.AppDatabase
import app.allfun.data.db.EpisodeEntity
import app.allfun.data.db.MediaEntity
import app.allfun.data.model.MediaKind
import app.allfun.data.source.SourceIds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.zip.ZipException
import java.util.zip.ZipFile

/**
 * Imports a CBZ (or plain ZIP of images) into private storage and adds it to the Library.
 *
 * This is deliberately the same shape as [BookImporter]: copy the picked stream to a temp file,
 * unpack it into `filesDir/books/<mediaId>/`, write the media and chapter rows, delete the temp
 * file. The rename stays the only difference between a book and a comic, so one fix in the
 * path rules or the reader serves both.
 *
 * One archive is one title with one chapter. A CBZ is how a single chapter is distributed, and
 * a ZIP that contains several chapters as directories is not something a comic reader can tell
 * apart from a chapter with subfolders, so guessing would produce a wrong split. The pages of
 * that one chapter are the archive's images in [ComicArchive] order.
 */
class ComicImporter(
    private val context: Context,
    private val database: AppDatabase
) {
    private val mediaDao = database.mediaDao()
    private val episodeDao = database.episodeDao()

    /** Thrown for a file that is a valid zip but has nothing in it that can be shown. */
    class NoPages(val archiveName: String) : Exception("No images in $archiveName")

    suspend fun importUri(uri: Uri): String = withContext(Dispatchers.IO) {
        val name = displayName(uri) ?: "imported.cbz"
        val sourceKey = Ids.fresh()
        val id = Ids.media(SourceIds.LOCAL_MANGA, sourceKey)
        val temp = File(context.cacheDir, "import-$id.cbz")
        try {
            copyTo(uri, temp)
            val pages = unpack(temp, bookDir(id))
            if (pages.isEmpty()) {
                bookDir(id).deleteRecursively()
                throw NoPages(name)
            }
            database.withTransaction {
                mediaDao.upsert(
                    MediaEntity(
                        id = id,
                        kind = MediaKind.MANGA,
                        sourceId = SourceIds.LOCAL_MANGA,
                        sourceKey = sourceKey,
                        title = name.substringBeforeLast('.').ifBlank { "Imported comic" },
                        status = "Imported",
                        totalUnits = 1,
                        unitLabel = "Chapter",
                        inLibrary = true
                    )
                )
                episodeDao.upsertAll(
                    listOf(
                        EpisodeEntity(
                            mediaId = id,
                            id = Ids.episode(id, CHAPTER_ID),
                            orderIndex = 0,
                            title = "Chapter 1",
                            number = 1.0,
                            // No url: the local manga source lists the book directory and
                            // orders it with [ComicArchive], so the archive's own order is
                            // recovered from the files rather than copied into a second
                            // place that a restore or a re-import could leave stale.
                            pageCount = pages.size,
                            sourceUnitId = CHAPTER_ID
                        )
                    )
                )
            }
            id
        } catch (error: Throwable) {
            bookDir(id).deleteRecursively()
            throw error
        } finally {
            temp.delete()
        }
    }

    /**
     * Expands the archive into [targetDir] and returns the page paths that were written.
     *
     * The limits and the traversal check mirror [app.allfun.data.epub.EpubParser]: a zip is
     * untrusted input, so an entry named `../../databases/allfun` must not be written, and a
     * small archive that expands to gigabytes must be refused rather than fill the phone.
     *
     * Only [ComicArchive] pages are written. A comic zip routinely carries `ComicInfo.xml`,
     * `Thumbs.db` and a `__MACOSX/` tree; expanding those would leave files nothing reads and
     * make the page count wrong.
     */
    private fun unpack(archive: File, targetDir: File): List<String> {
        targetDir.deleteRecursively()
        targetDir.mkdirs()
        val root = targetDir.canonicalPath + File.separator
        val written = mutableListOf<String>()

        val zip = try {
            ZipFile(archive)
        } catch (e: ZipException) {
            error("Not a CBZ: this file is not a zip archive")
        }
        zip.use {
            var expandedBytes = 0L
            var entryCount = 0
            for (entry in zip.entries()) {
                entryCount++
                if (entryCount > MAX_ARCHIVE_ENTRIES) error("This archive contains too many files")
                if (entry.isDirectory) continue
                val name = entry.name.replace('\\', '/')
                if (name.contains("..")) continue
                if (!ComicArchive.isPage(name)) continue
                val out = File(targetDir, name)
                if (!out.canonicalPath.startsWith(root)) continue
                out.parentFile?.mkdirs()
                zip.getInputStream(entry).use { input ->
                    out.outputStream().use { output ->
                        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            expandedBytes += count
                            if (expandedBytes > MAX_EXPANDED_BYTES) {
                                error("This archive expands beyond the 512 MB import limit")
                            }
                            output.write(buffer, 0, count)
                        }
                    }
                }
                written += name
            }
        }

        // The page list is the archive's order, not the filesystem's: [ComicArchive.pages]
        // sorts the names it was given, which is the same order the files were written in.
        // Re-deriving it here rather than returning [written] means a name the sort would
        // reject cannot become a page just because it was written.
        return ComicArchive.pages(written)
    }

    private fun displayName(uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val column = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (column >= 0 && cursor.moveToFirst()) cursor.getString(column) else null
        }
    }.getOrNull()?.takeIf { it.isNotBlank() }

    private fun copyTo(uri: Uri, target: File) {
        val input = context.contentResolver.openInputStream(uri)
            ?: error("Could not open the selected file")
        input.use { source ->
            target.outputStream().use { output ->
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                var copied = 0L
                while (true) {
                    val count = source.read(buffer)
                    if (count < 0) break
                    copied += count
                    if (copied > MAX_COMPRESSED_BYTES) {
                        error("This archive is larger than the 256 MB import limit")
                    }
                    output.write(buffer, 0, count)
                }
            }
        }
    }

    /**
     * One file from the open comic, for the reader's image loader.
     *
     * The id is checked against the same strict pattern the EPUB path uses, so a crafted path
     * cannot walk out of `filesDir/books`.
     */
    fun page(mediaId: String, relativePath: String): File? {
        if (!BookPaths.isSafeMediaId(mediaId)) return null
        val dir = runCatching { bookDir(mediaId) }.getOrNull() ?: return null
        return BookPaths.resolve(dir, relativePath)
    }

    private val booksRoot: File
        get() = File(context.filesDir, "books")

    private fun bookDir(mediaId: String) = BookPaths.bookDir(booksRoot, mediaId)

    companion object {
        /** The single chapter every imported comic has; also its stored unit id. */
        const val CHAPTER_ID = "pages"

        private const val MAX_COMPRESSED_BYTES = 256L * 1024 * 1024
        private const val MAX_EXPANDED_BYTES = 512L * 1024 * 1024
        private const val MAX_ARCHIVE_ENTRIES = 20_000
    }
}
