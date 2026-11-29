package app.allfun.data.importer

import java.io.File

/**
 * Path rules for imported EPUBs. Imported books are untrusted input: their manifest can
 * contain `../`, absolute paths, encoded separators or a symlink that points outside the
 * book directory. Every read goes through [resolve], which canonicalises the result and
 * requires it to stay below the book root.
 *
 * Kept free of Android types so the adversarial cases are unit-tested directly.
 */
object BookPaths {

    private val SAFE_ID = Regex("^[A-Za-z0-9][A-Za-z0-9._-]{0,127}$")

    fun isSafeMediaId(mediaId: String): Boolean =
        mediaId != "." && mediaId != ".." && SAFE_ID.matches(mediaId)

    /** The canonical directory for one book, guaranteed to be a direct child of [booksRoot]. */
    fun bookDir(booksRoot: File, mediaId: String): File {
        require(isSafeMediaId(mediaId)) { "Invalid book id" }
        val root = booksRoot.canonicalFile
        val dir = File(root, mediaId).canonicalFile
        require(dir.parentFile == root) { "Invalid book directory" }
        return dir
    }

    /**
     * Resolves [relativePath] inside [bookDir], or returns null when it is absolute,
     * contains a backslash/NUL, escapes the directory, or does not exist as a regular
     * file. Symlinks are resolved by [File.canonicalFile] and therefore rejected when
     * they point outside the book.
     */
    fun resolve(bookDir: File, relativePath: String): File? {
        if (relativePath.isBlank()) return null
        if (relativePath.startsWith("/") || relativePath.startsWith("\\")) return null
        if (relativePath.contains('\u0000') || relativePath.contains('\\')) return null
        val root = bookDir.canonicalFile
        val file = runCatching { File(root, relativePath).canonicalFile }.getOrNull() ?: return null
        if (file.path != root.path && !file.path.startsWith(root.path + File.separator)) {
            return null
        }
        return file.takeIf { it.isFile }
    }
}
