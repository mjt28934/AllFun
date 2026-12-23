package com.lorebox.app.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import java.util.zip.ZipFile
import kotlin.math.abs

/**
 * Copies a user-selected document into app-private storage and normalizes it
 * into something the reader/player can open quickly and reliably.
 */
class ImportManager(private val context: Context) {
    private val resolver = context.contentResolver
    private val filesDir: File = context.filesDir
    private val itemsDir = File(filesDir, "items").apply { mkdirs() }
    private val coversDir = File(filesDir, "covers").apply { mkdirs() }
    private val tempDir = File(context.cacheDir, "imports").apply { mkdirs() }

    private companion object {
        const val MAX_COMIC_PAGES = 2500
        const val MAX_TEXT_BYTES = 40L * 1024L * 1024L
    }

    fun importUri(uri: Uri): LibraryItem {
        val id = UUID.randomUUID().toString().replace("-", "").take(12)
        val sourceName = resolveDisplayName(uri)
        val info = Formats.classify(sourceName)
        val fallbackTitle = Formats.titleFromFileName(sourceName)

        if (info.type == ImportType.UNSUPPORTED) {
            throw ImportException(Formats.unsupportedMessage(sourceName))
        }

        var createdPayload: File? = null
        var createdCover: File? = null
        var tempFile: File? = null
        val now = System.currentTimeMillis()

        try {
            return when (info.type) {
                ImportType.PDF -> {
                    val dest = File(itemsDir, "pdf_$id.pdf")
                    createdPayload = dest
                    copyUriToFile(uri, dest)
                    val pageCount = CoverFactory.pdfPageCount(dest)
                    if (pageCount <= 0) throw ImportException("This PDF doesn't contain any pages.")
                    val cover = File(coversDir, "$id.jpg")
                    if (CoverFactory.createPdfCover(dest, cover)) createdCover = cover
                    LibraryItem(
                        id = id,
                        title = fallbackTitle,
                        kind = MediaKind.COMIC,
                        format = "PDF",
                        sourceName = sourceName,
                        payload = "items/pdf_$id.pdf",
                        pageCount = pageCount,
                        addedAt = now,
                        accent = accentFor(fallbackTitle),
                        bytes = dest.length(),
                    )
                }

                ImportType.COMIC_ARCHIVE -> {
                    val temp = File(tempDir, "import_$id.${info.extension}")
                    tempFile = temp
                    copyUriToFile(uri, temp)
                    val dir = File(itemsDir, "comic_$id")
                    createdPayload = dir
                    val pageCount = extractComicArchive(temp, dir)
                    val firstPage = listPageFiles(dir).first()
                    val cover = File(coversDir, "$id.jpg")
                    if (CoverFactory.createComicCover(firstPage, cover)) createdCover = cover
                    LibraryItem(
                        id = id,
                        title = fallbackTitle,
                        kind = MediaKind.COMIC,
                        format = info.formatLabel,
                        sourceName = sourceName,
                        payload = "items/comic_$id",
                        pageCount = pageCount,
                        addedAt = now,
                        accent = accentFor(fallbackTitle),
                        bytes = dirSize(dir),
                    )
                }

                ImportType.IMAGE -> {
                    val dir = File(itemsDir, "comic_$id")
                    createdPayload = dir
                    if (!dir.mkdirs()) throw ImportException("Lorebox couldn't prepare storage for this image.")
                    val extension = if (info.extension == "jpeg") "jpg" else info.extension
                    val page = File(dir, "page_0001.$extension")
                    copyUriToFile(uri, page)
                    val cover = File(coversDir, "$id.jpg")
                    if (CoverFactory.createComicCover(page, cover)) createdCover = cover
                    LibraryItem(
                        id = id,
                        title = fallbackTitle,
                        kind = MediaKind.COMIC,
                        format = info.formatLabel,
                        sourceName = sourceName,
                        payload = "items/comic_$id",
                        pageCount = 1,
                        addedAt = now,
                        accent = accentFor(fallbackTitle),
                        bytes = page.length(),
                    )
                }

                ImportType.EPUB -> {
                    val temp = File(tempDir, "import_$id.epub")
                    tempFile = temp
                    copyUriToFile(uri, temp)
                    val parsed = EpubParser.parse(temp, fallbackTitle)
                    bookItem(
                        id = id, title = parsed.title, creator = parsed.creator, format = "EPUB",
                        sourceName = sourceName, chapters = parsed.chapters, now = now,
                        registerPayload = { createdPayload = it },
                    )
                }

                ImportType.TEXT -> {
                    val bytes = readUriBytes(uri, MAX_TEXT_BYTES)
                    val chapters = TxtParser.parse(TxtParser.decode(bytes))
                    if (chapters.isEmpty()) throw ImportException("No readable text was found in this file.")
                    bookItem(
                        id = id, title = fallbackTitle, creator = "", format = "TXT",
                        sourceName = sourceName, chapters = chapters, now = now,
                        registerPayload = { createdPayload = it },
                    )
                }

                ImportType.VIDEO -> {
                    val dest = File(itemsDir, "video_$id.${info.extension}")
                    createdPayload = dest
                    copyUriToFile(uri, dest)
                    if (dest.length() <= 0L) throw ImportException("That video file is empty.")
                    val cover = File(coversDir, "$id.jpg")
                    val durationMs = CoverFactory.createVideoCover(dest, cover)
                    if (cover.exists() && cover.length() > 0L) createdCover = cover else cover.delete()
                    LibraryItem(
                        id = id,
                        title = fallbackTitle,
                        kind = MediaKind.VIDEO,
                        format = info.formatLabel,
                        sourceName = sourceName,
                        payload = "items/video_$id.${info.extension}",
                        durationMs = durationMs,
                        addedAt = now,
                        accent = accentFor(fallbackTitle),
                        bytes = dest.length(),
                    )
                }

                ImportType.UNSUPPORTED -> throw ImportException(Formats.unsupportedMessage(sourceName))
            }
        } catch (e: ImportException) {
            cleanup(createdPayload, createdCover, tempFile)
            throw e
        } catch (e: SecurityException) {
            cleanup(createdPayload, createdCover, tempFile)
            throw ImportException("Lorebox could only access this file during the import. Pick it again from the file picker.")
        } catch (e: Exception) {
            cleanup(createdPayload, createdCover, tempFile)
            throw ImportException(friendlyFailure(sourceName, info, e))
        } finally {
            tempFile?.delete()
        }
    }

    private fun bookItem(
        id: String,
        title: String,
        creator: String,
        format: String,
        sourceName: String,
        chapters: List<BookChapter>,
        now: Long,
        registerPayload: (File) -> Unit,
    ): LibraryItem {
        val dir = File(itemsDir, "book_$id")
        registerPayload(dir)
        if (!dir.mkdirs()) throw ImportException("Lorebox couldn't prepare storage for this book.")
        var totalBytes = 0L
        chapters.forEachIndexed { index, chapter ->
            val file = File(dir, "ch_%04d.txt".format(index))
            file.writeText(chapter.text, Charsets.UTF_8)
            totalBytes += file.length()
        }
        val cleanTitle = title.trim().ifBlank { "Untitled" }
        return LibraryItem(
            id = id,
            title = cleanTitle,
            creator = creator.trim(),
            kind = MediaKind.BOOK,
            format = format,
            sourceName = sourceName,
            payload = "items/book_$id",
            chapterTitles = chapters.map { it.title },
            addedAt = now,
            accent = accentFor(cleanTitle),
            bytes = totalBytes,
        )
    }

    private fun extractComicArchive(zipFile: File, outDir: File): Int {
        val entries: List<Pair<java.util.zip.ZipEntry, String>> = try {
            ZipFile(zipFile).use { zip ->
                zip.entries().asSequence()
                    .filter { !it.isDirectory && ComicArchive.isImageEntry(it.name) }
                    .map { it to it.name }
                    .sortedWith { a, b -> ComicArchive.compareNatural(a.second, b.second) }
                    .toList()
            }
        } catch (e: Exception) {
            throw ImportException("Couldn't open this archive. It may be damaged or password-protected.")
        }

        if (entries.isEmpty()) {
            throw ImportException("No JPG, PNG, or WebP pages were found in this archive.")
        }
        if (entries.size > MAX_COMIC_PAGES) {
            throw ImportException("This archive has ${entries.size} pages. Lorebox supports up to $MAX_COMIC_PAGES pages per comic.")
        }
        if (!outDir.mkdirs()) throw ImportException("Lorebox couldn't prepare storage for this comic.")

        ZipFile(zipFile).use { zip ->
            entries.forEachIndexed { index, (entry, name) ->
                val rawExtension = Formats.extensionOf(name)
                val extension = if (rawExtension == "jpeg") "jpg" else rawExtension
                val pageFile = File(outDir, "page_%04d.%s".format(index + 1, extension))
                zip.getInputStream(entry).use { input ->
                    FileOutputStream(pageFile).use { output -> input.copyTo(output, 64 * 1024) }
                }
                if (pageFile.length() <= 0L) {
                    throw ImportException("Page ${index + 1} in this archive is empty, so the file may be damaged.")
                }
            }
        }
        val written = listPageFiles(outDir)
        if (written.isEmpty()) throw ImportException("No comic pages could be extracted from this archive.")
        return written.size
    }

    private fun listPageFiles(dir: File): List<File> =
        dir.listFiles { file -> file.isFile && file.name.startsWith("page_") }
            ?.sortedBy { it.name }
            .orEmpty()

    private fun readUriBytes(uri: Uri, maxBytes: Long): ByteArray {
        val input = resolver.openInputStream(uri) ?: throw ImportException("Couldn't open the selected file.")
        input.use { stream ->
            val output = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(64 * 1024)
            var total = 0L
            while (true) {
                val read = stream.read(buffer)
                if (read < 0) break
                total += read
                if (total > maxBytes) {
                    throw ImportException("That text file is larger than ${maxBytes / (1024 * 1024)} MB, which is too big to import.")
                }
                output.write(buffer, 0, read)
            }
            return output.toByteArray()
        }
    }

    private fun copyUriToFile(uri: Uri, dest: File) {
        dest.parentFile?.mkdirs()
        val input = resolver.openInputStream(uri) ?: throw ImportException("Couldn't open the selected file.")
        input.use { source ->
            FileOutputStream(dest).use { target -> source.copyTo(target, 64 * 1024) }
        }
        if (dest.length() <= 0L) throw ImportException("That file is empty.")
    }

    private fun resolveDisplayName(uri: Uri): String {
        var name: String? = null
        runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (index >= 0) name = cursor.getString(index)
                }
            }
        }
        var candidate = name?.trim().orEmpty()
        if (candidate.isBlank()) {
            candidate = uri.lastPathSegment?.substringAfterLast('/')?.trim().orEmpty()
        }
        if (candidate.isBlank()) candidate = "Untitled"

        if (Formats.extensionOf(candidate).isBlank()) {
            val mime = runCatching { resolver.getType(uri) }.getOrNull()?.lowercase().orEmpty()
            val extension = when (mime) {
                "application/pdf" -> "pdf"
                "application/epub+zip" -> "epub"
                "text/plain" -> "txt"
                "application/zip", "application/x-cbz", "application/vnd.comicbook+zip" -> "cbz"
                "video/mp4" -> "mp4"
                "video/x-matroska" -> "mkv"
                "video/webm" -> "webm"
                "video/quicktime" -> "mov"
                "image/jpeg" -> "jpg"
                "image/png" -> "png"
                "image/webp" -> "webp"
                else -> null
            }
            if (extension != null) candidate = "$candidate.$extension"
        }
        return candidate
    }

    private fun dirSize(dir: File): Long =
        dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }

    private fun accentFor(title: String): Int = abs(title.hashCode()) % 6

    private fun cleanup(payload: File?, cover: File?, temp: File?) {
        runCatching { payload?.let { if (it.isDirectory) it.deleteRecursively() else it.delete() } }
        runCatching { cover?.delete() }
        runCatching { temp?.delete() }
    }

    private fun friendlyFailure(sourceName: String, info: FormatInfo, error: Exception): String {
        val name = sourceName.take(60)
        return when (info.type) {
            ImportType.PDF -> "Couldn't read \"$name\". It may be password-protected or damaged."
            ImportType.EPUB -> "Couldn't read \"$name\". It may be damaged or protected."
            ImportType.VIDEO -> "Couldn't import \"$name\". The file may be damaged or use an unsupported codec."
            else -> "Couldn't import \"$name\". The file may be damaged. (${error.javaClass.simpleName})"
        }
    }
}
