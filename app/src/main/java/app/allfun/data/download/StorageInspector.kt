package app.allfun.data.download

import app.allfun.data.db.DownloadEntity
import app.allfun.data.db.DownloadStatus
import java.io.File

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
                val path = row.path?.let { canonicalOrNull(it) } ?: return@forEach
                if (!isInside(rootDir, path)) {
                    unsafe++
                    return@forEach
                }
                val contents = filesUnder(path)
                contents.forEach { file ->
                    owned += file.canonicalPath
                    if (row.status != DownloadStatus.COMPLETED) partialOwned += file.canonicalPath
                }
                bytes += contents.sumOf { it.length() }
                files += contents.size
                if (row.status != DownloadStatus.COMPLETED) partial = true
            }
            if (bytes == 0L) null else StorageEntry(
                mediaId = mediaId,
                title = group.first().mediaTitle,
                bytes = bytes,
                files = files,
                partial = partial
            )
        }.sortedByDescending { it.bytes }

        val orphans = allFiles.filter { it.canonicalPath !in owned }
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
            val path = row.path?.let { canonicalOrNull(it) } ?: return@forEach
            if (!isInside(rootDir, path)) return@forEach
            filesUnder(path).forEach { owned += it.canonicalPath }
        }
        return rootDir.walkTopDown()
            .filter { it.isFile && it.canonicalPath !in owned }
            .toList()
    }

    /** Canonical path only when it stays inside [root]; null otherwise. */
    fun ownedPath(root: File, raw: String?): File? {
        val rootDir = runCatching { root.canonicalFile }.getOrNull() ?: return null
        val path = raw?.let { canonicalOrNull(it) } ?: return null
        return path.takeIf { isInside(rootDir, path) }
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
}
