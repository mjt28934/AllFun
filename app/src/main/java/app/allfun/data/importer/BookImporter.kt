package app.allfun.data.importer

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import app.allfun.data.Ids
import app.allfun.data.db.AppDatabase
import app.allfun.data.db.EpisodeEntity
import app.allfun.data.db.MediaEntity
import app.allfun.data.epub.EpubParser
import app.allfun.data.model.MediaKind
import app.allfun.data.source.SourceIds
import org.jsoup.Jsoup
import org.jsoup.nodes.Entities
import org.jsoup.parser.Parser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.room.withTransaction
import java.io.File

/** Imports a user-selected EPUB into private storage and adds it to the Library. */
class BookImporter(
    private val context: Context,
    private val database: AppDatabase
) {
    private val mediaDao = database.mediaDao()
    private val episodeDao = database.episodeDao()

    suspend fun importUri(uri: Uri): String = withContext(Dispatchers.IO) {
        val name = runCatching {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val column = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (column >= 0 && cursor.moveToFirst()) cursor.getString(column) else null
            }
        }.getOrNull() ?: "imported.epub"
        val input = context.contentResolver.openInputStream(uri)
            ?: error("Could not open the selected EPUB file")
        val sourceKey = Ids.fresh()
        val id = Ids.media(SourceIds.LOCAL_NOVEL, sourceKey)
        val temp = File(context.cacheDir, "import-$id.epub")
        try {
            input.use { source ->
                temp.outputStream().use { output ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    var copied = 0L
                    while (true) {
                        val count = source.read(buffer)
                        if (count < 0) break
                        copied += count
                        if (copied > MAX_COMPRESSED_BYTES) {
                            error("This EPUB is larger than the 256 MB import limit")
                        }
                        output.write(buffer, 0, count)
                    }
                }
            }
        } catch (error: Throwable) {
            temp.delete()
            throw error
        }
        try {
            val book = EpubParser.extract(temp, bookDir(id))
            sanitizeChapters(id, book.chapters.map { it.href })
            database.withTransaction {
                mediaDao.upsert(
                    MediaEntity(
                        id = id,
                        kind = MediaKind.NOVEL,
                        sourceId = SourceIds.LOCAL_NOVEL,
                        sourceKey = sourceKey,
                        title = book.title.ifBlank { name.substringBeforeLast('.') },
                        author = book.author,
                        coverUrl = book.coverFile?.let { Uri.fromFile(it).toString() },
                        status = "Imported",
                        totalUnits = book.chapters.size,
                        unitLabel = "Chapter",
                        inLibrary = true
                    )
                )
                episodeDao.upsertAll(
                    book.chapters.mapIndexed { index, chapter ->
                        EpisodeEntity(
                            mediaId = id,
                            id = Ids.episode(id, chapter.id),
                            orderIndex = index,
                            title = chapter.title,
                            number = (index + 1).toDouble(),
                            url = chapter.href,
                            sourceUnitId = chapter.id
                        )
                    }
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

    fun chapterUri(mediaId: String, href: String): String {
        require(BookPaths.isSafeMediaId(mediaId)) { "Invalid book id" }
        return "https://allfun.local/books/${Uri.encode(mediaId)}/${Uri.encode(href, "/")}"
    }

    /**
     * The sanitised XHTML of one chapter, read from the imported book's own folder.
     *
     * Suspending and off the main thread on purpose: the reader calls this while it is
     * building the screen, and a chapter is up to 32 MB of text on the same disk the
     * device is busy with.
     */
    suspend fun chapterHtml(mediaId: String, href: String): String =
        withContext(Dispatchers.IO) {
            val file = chapterFile(mediaId, href)
            if (file.length() > MAX_CHAPTER_BYTES) {
                error("That chapter is larger than the 32 MB reading limit")
            }
            file.readText(Charsets.UTF_8)
        }

    /**
     * Serves one file for the open book. The id is checked against the same strict
     * pattern used at import time, so a crafted URL cannot walk out of `filesDir/books`.
     */
    fun resource(mediaId: String, relativePath: String): File? {
        if (!BookPaths.isSafeMediaId(mediaId)) return null
        val dir = runCatching { BookPaths.bookDir(booksRoot, mediaId) }.getOrNull() ?: return null
        return BookPaths.resolve(dir, relativePath)
    }

    private val booksRoot: File
        get() = File(context.filesDir, "books")

    private fun bookDir(mediaId: String) = BookPaths.bookDir(booksRoot, mediaId)

    private fun chapterFile(mediaId: String, href: String): File =
        BookPaths.resolve(bookDir(mediaId), href) ?: error("Invalid EPUB resource path")

    private companion object {
        const val MAX_COMPRESSED_BYTES = 256L * 1024 * 1024
        const val MAX_CHAPTER_BYTES = 32L * 1024 * 1024
    }

    private fun sanitizeChapters(mediaId: String, hrefs: List<String>) {
        val root = bookDir(mediaId)
        hrefs.forEach { href ->
            val file = BookPaths.resolve(root, href)
                ?: error("This EPUB contains an invalid chapter path")
            if (file.length() > MAX_CHAPTER_BYTES) {
                error("This EPUB contains a chapter larger than the 32 MB limit")
            }
            val document = Jsoup.parse(file, "UTF-8", file.toURI().toString(), Parser.xmlParser())
            document.select("script, iframe, frame, object, embed, form, base").remove()
            document.allElements.forEach { element ->
                element.attributes().asList().forEach { attribute ->
                    val key = attribute.key.lowercase()
                    val value = attribute.value.trim().lowercase()
                    if (key.startsWith("on") ||
                        ((key == "href" || key == "src" || key == "xlink:href") &&
                            (value.startsWith("javascript:") || value.startsWith("data:text/html")))
                    ) element.removeAttr(attribute.key)
                }
            }
            document.outputSettings().syntax(org.jsoup.nodes.Document.OutputSettings.Syntax.xml)
                .escapeMode(Entities.EscapeMode.xhtml)
            file.writeText(document.outerHtml())
        }
    }
}
