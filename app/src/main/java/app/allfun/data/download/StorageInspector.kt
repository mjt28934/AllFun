package app.allfun.data.download

import app.allfun.data.db.DownloadEntity
import app.allfun.data.db.DownloadStatus
import app.allfun.data.model.MediaKind
import java.io.File
import java.net.URLDecoder

/** One title's real footprint under the downloads directory. */
data class StorageEntry(
    val mediaId: String,
    val title: String,
    val bytes: Long,
    val files: Int,
    val partial: Boolean
)

/**
 * What the downloads directory actually contains, reconciled against the queue rows.
 * Files no row owns are orphans (a crash between writing and committing, a removed
 * database, or a path that was changed); failed/cancelled rows can leave partial bytes.
 */
data class StorageReport(
    val entries: List<StorageEntry> = emptyList(),
    val totalBytes: Long = 0L,
    val orphanBytes: Long = 0L,
    val orphanFiles: Int = 0,
    val partialBytes: Long = 0L,
    val partialFiles: Int = 0,
    val unsafeRows: Int = 0
) {
    val hasCleanup: Boolean get() = orphanFiles > 0 || partialFiles > 0
}

object StorageInspector {

    fun inspect(root: File, rows: List<DownloadEntity>): StorageReport {
        val rootDir = runCatching { root.canonicalFile }.getOrNull() ?: return StorageReport()
        if (!rootDir.exists()) return StorageReport()
        val allFiles = rootDir.walkTopDown().filter { it.isFile }.toList()
        val owned = HashSet<String>()
        val partialOwned = HashSet<String>()
        var unsafe = 0

        val entries = rows.groupBy { it.mediaId }.mapNotNull { (mediaId, group) ->
            var bytes = 0L
            var files = 0
            var partial = false
            group.forEach { row ->
                val path = localPath(row.path)?.let(::canonicalOrNull) ?: return@forEach
                if (!isInside(rootDir, path)) {
                    unsafe++
                    return@forEach
                }
                val contents = claimedBy(row, path)
                contents.forEach { file ->
                    owned += file.canonicalPath
                    if (row.status != DownloadStatus.COMPLETED) partialOwned += file.canonicalPath
                }
                bytes += contents.sumOf { it.length() }
                files += contents.size
                if (row.status != DownloadStatus.COMPLETED) partial = true
                // A paused film's bytes are in the `.part-download` fragment beside the final
                // name, which the row never points at. Counting it here makes the reported
                // size match what the folder really holds, and lets cleanup leave it alone.
                partialOf(path)?.takeIf { row.kind.isVideo && it.isFile }?.let { fragment ->
                    owned += fragment.canonicalPath
                    if (row.status != DownloadStatus.COMPLETED) {
                        partialOwned += fragment.canonicalPath
                    }
                    bytes += fragment.length()
                    files += 1
                }
            }
            if (bytes == 0L) null else StorageEntry(
                mediaId = mediaId,
                title = group.first().mediaTitle,
                bytes = bytes,
                files = files,
                partial = partial
            )
        }.sortedByDescending { it.bytes }

        val orphans = allFiles.filter { it.canonicalPath !in owned && !isMarker(it) }
        val partialFiles = allFiles.filter { it.canonicalPath in partialOwned }

        return StorageReport(
            entries = entries,
            totalBytes = allFiles.sumOf { it.length() },
            orphanBytes = orphans.sumOf { it.length() },
            orphanFiles = orphans.size,
            partialBytes = partialFiles.sumOf { it.length() },
            partialFiles = partialFiles.size,
            unsafeRows = unsafe
        )
    }

    /** Files that no queue row owns; only files inside [root] are ever returned. */
    fun orphanFiles(root: File, rows: List<DownloadEntity>): List<File> {
        val rootDir = runCatching { root.canonicalFile }.getOrNull() ?: return emptyList()
        if (!rootDir.exists()) return emptyList()
        val owned = HashSet<String>()
        rows.forEach { row ->
            val path = localPath(row.path)?.let(::canonicalOrNull) ?: return@forEach
            if (!isInside(rootDir, path)) return@forEach
            filesUnder(path).forEach { owned += it.canonicalPath }
            // A video row points at the file, but the subtitles written beside it belong to
            // the same download and no row names them. Without this, "Clean orphaned files"
            // deleted every downloaded subtitle.
            claimedSidecars(row, path).forEach { owned += it.canonicalPath }
            // A film that has not finished stores its bytes in `name.part-download`, and the
            // row still points at the final name. Without this the fragment looked like an
            // orphan and "Clean orphaned files" deleted the progress a resume needed.
            if (row.kind.isVideo && row.status != DownloadStatus.COMPLETED) {
                partialOf(path)?.let { owned += it.canonicalPath }
            }
        }
        return rootDir.walkTopDown()
            .filter { it.isFile && it.canonicalPath !in owned && !isMarker(it) }
            .toList()
    }

    /** The resumable fragment beside [path], whether or not it exists yet. */
    private fun partialOf(path: File): File? =
        path.parentFile?.let { File(it, DownloadStorage.partialName(path.name)) }

    /**
     * Deletes the directories that were emptied by removing [deleted], and nothing else.
     *
     * Cleanup used to sweep every empty directory under the downloads root. A manga
     * download creates its chapter folder before the first page arrives, so running
     * "Clean orphaned files" in that window deleted a folder the running download was
     * about to write into - on a picked folder the next page then failed with "could not
     * be saved". Walking up from what was actually removed only ever touches a folder this
     * pass emptied, so a folder that was already empty for another reason, and a folder a
     * transfer has just created, are both left alone.
     */
    fun pruneEmptyAncestors(root: File, deleted: Collection<File>): List<File> {
        val rootDir = runCatching { root.canonicalFile }.getOrNull() ?: return emptyList()
        val removed = mutableListOf<File>()
        deleted.forEach { gone ->
            var dir = runCatching { gone.absoluteFile.parentFile?.canonicalFile }.getOrNull()
                ?: return@forEach
            while (dir != rootDir && isInside(rootDir, dir)) {
                if (dir.listFiles()?.isEmpty() != true) break
                if (!runCatching { dir.delete() }.getOrDefault(false)) break
                removed += dir
                dir = dir.parentFile?.let { runCatching { it.canonicalFile }.getOrNull() } ?: break
            }
        }
        return removed
    }

    /** Canonical path only when it stays inside [root]; null otherwise. */
    fun ownedPath(root: File, raw: String?): File? {
        val rootDir = runCatching { root.canonicalFile }.getOrNull() ?: return null
        val path = raw?.let { localPath(it) }?.let(::canonicalOrNull) ?: return null
        return path.takeIf { isInside(rootDir, path) }
    }

    /**
     * Turns a stored row path into a local file path, or null when it is not app storage.
     *
     * Rows are written as `Uri.toString()`, so an app-storage download is stored as
     * `file:///data/...` while a user-picked folder is `content://...`. Treating that string
     * as a plain path was a real bug: `file:///...` is not absolute, so every stored
     * download fell outside the downloads folder, counted as an orphan, and was deleted by
     * "Clean orphaned files". `content://` rows live in a folder the app must never prune,
     * so they are reported as not-inspected instead of being guessed at.
     */
    internal fun localPath(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        if (!raw.contains("://")) return raw
        val scheme = raw.substringBefore("://").lowercase()
        if (scheme != "file") return null
        // `file:///C:/x` and `file://server/share` both keep their leading slash, which is
        // what makes the result absolute on both Windows and POSIX.
        val withoutScheme = raw.substring("file://".length)
        val decoded = runCatching { URLDecoder.decode(withoutScheme, "UTF-8") }
            .getOrDefault(withoutScheme)
        return if (decoded.startsWith("/") && decoded.length > 2 && decoded[2] == ':') {
            // Windows drive letter: drop the leading slash so `File` sees `C:/x` as absolute.
            decoded.substring(1)
        } else {
            decoded
        }
    }

    fun isInside(root: File, path: File): Boolean {
        val rootPath = root.canonicalPath
        val child = path.canonicalPath
        return child == rootPath || child.startsWith(rootPath + File.separator)
    }

    private fun canonicalOrNull(path: String): File? =
        runCatching { File(path).canonicalFile }.getOrNull()

    private fun filesUnder(path: File): List<File> = when {
        path.isFile -> listOf(path)
        path.isDirectory -> path.walkTopDown().filter { it.isFile }.toList()
        else -> emptyList()
    }

    /** Everything [row] owns at [path], including the sidecars a video was saved with. */
    private fun claimedBy(row: DownloadEntity, path: File): List<File> =
        filesUnder(path) + claimedSidecars(row, path)

    private fun claimedSidecars(row: DownloadEntity, path: File): List<File> {
        if (!row.kind.isVideo || !path.isFile) return emptyList()
        val siblings = path.parentFile?.listFiles() ?: return emptyList()
        return siblings.filter { it.isFile && DownloadLayout.isSidecar(path.name, it.name) }
    }

    /**
     * `.nomedia` is a deliberate marker, not content. Deleting it is not harmless: the
     * folder would be indexed by the gallery again, and the upgrade sweep that wrote the
     * markers only runs once per install, so it would never be written back.
     */
    private fun isMarker(file: File): Boolean = file.name == DownloadStorage.NO_MEDIA_FILE
}
