package app.allfun.data.download

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.documentfile.provider.DocumentFile
import app.allfun.data.model.MediaKind
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

/**
 * Where new downloads are written. [Private] is the app's own external folder, which is
 * removed with the app; [Shared] is the tree the user picked with the system folder
 * picker, so chapters and films stay on the phone after AllFun is uninstalled.
 *
 * Reads do not depend on this choice: every row stores the full URI of what it wrote, so
 * an old private download keeps working after the user switches to a shared folder.
 */
sealed interface DownloadBase {
    val label: String

    data class Private(val root: File) : DownloadBase {
        override val label: String get() = "App storage"
    }

    data class Shared(val tree: Uri, override val label: String) : DownloadBase

    /** The persisted folder grant is gone; do not silently write somewhere else. */
    data object Unavailable : DownloadBase {
        override val label: String get() = "Downloads folder unavailable"
    }
}

/**
 * A thin filesystem over `File` and the Storage Access Framework. Both sides speak URIs:
 * `file://` for app storage and `content://` for a picked folder, which is also what the
 * image loader and the video player accept without a special case.
 *
 * The picked folder gets one `AllFun` directory inside it, then `Movies`, `Books` and
 * `Manga`, so nothing is scattered across a folder the user shares with other apps.
 */
class DownloadStorage(private val context: Context) {

    private val resolver = context.contentResolver

    /** App-private storage: removed with the app and needs no storage permission. */
    val privateRoot: File =
        File(context.getExternalFilesDir(null) ?: context.filesDir, "downloads")

    private val directoryCache = ConcurrentHashMap<String, Uri>()

    fun parse(raw: String?): Uri? {
        if (raw.isNullOrBlank()) return null
        return if (raw.contains("://")) runCatching { Uri.parse(raw) }.getOrNull()
        else Uri.fromFile(File(raw))
    }

    /**
     * The last path segment of a file URI, used to find a document's siblings by name.
     * Documents have a `name`, but a `file://` URI that no longer exists cannot be wrapped
     * in one, and a sibling lookup still needs to know what to look for.
     */
    fun fileName(uri: Uri): String? = when (uri.scheme) {
        "file" -> uri.path?.let { File(it).name }?.takeIf { it.isNotBlank() }
        else -> doc(uri)?.name?.takeIf { it.isNotBlank() }
            ?: uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
    }

    /**
     * Resolves the current destination. A persisted grant is checked every time, because
     * the user can revoke it from Android settings and the app must not keep writing.
     */
    fun base(treeUri: String?, label: String?): DownloadBase {
        val tree = treeUri?.takeIf { it.isNotBlank() }
            ?.let { runCatching { Uri.parse(it) }.getOrNull() }
            ?: return DownloadBase.Private(privateRoot)
        val granted = resolver.persistedUriPermissions.any {
            it.uri == tree && it.isWritePermission
        }
        if (!granted) return DownloadBase.Unavailable
        return DownloadBase.Shared(tree, label?.takeIf { it.isNotBlank() } ?: "Chosen folder")
    }

    /**
     * Keeps a tree the user just picked across restarts. Android only allows this while
     * the result of the folder picker is still fresh, so it happens immediately.
     */
    fun adopt(tree: Uri): Boolean = runCatching {
        resolver.takePersistableUriPermission(
            tree,
            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        )
        true
    }.getOrDefault(false)

    fun displayName(tree: Uri): String =
        runCatching { DocumentFile.fromTreeUri(context, tree)?.name }.getOrNull()
            ?.takeIf { it.isNotBlank() }
            ?: "Chosen folder"

    /** Creates every missing directory in [segments] under the base's `AllFun` folder. */
    fun createDir(base: DownloadBase, segments: List<String>): Uri? = when (base) {
        is DownloadBase.Private -> {
            val root = runCatching { base.root.canonicalFile }.getOrNull() ?: return null
            val dir = runCatching {
                File(root, segments.joinToString(File.separator)).canonicalFile
            }.getOrNull() ?: return null
            // Defense in depth: a provider name must never escape the downloads root even if
            // a future caller forgets to sanitise a segment.
            if (dir != root && !dir.path.startsWith(root.path + File.separator)) return null
            dir.mkdirs()
            Uri.fromFile(dir)
        }
        is DownloadBase.Shared -> createSharedDir(base, segments)
        DownloadBase.Unavailable -> null
    }

    private fun createSharedDir(base: DownloadBase.Shared, segments: List<String>): Uri? {
        var current = DocumentFile.fromTreeUri(context, base.tree) ?: return null
        // The key includes the tree: switching folders in Settings must not reuse a cached
        // URI from the previous provider.
        var path = base.tree.toString()
        for (name in listOf("AllFun") + segments) {
            path = "$path|$name"
            val cached = directoryCache[path]
            if (cached != null) {
                // The user can delete a downloaded chapter from another app or from the
                // Downloads screen. A cached URI is only reusable while the folder still
                // exists; otherwise a re-download of the same chapter fails until restart.
                val document = doc(cached)
                if (document?.exists() == true && document.isDirectory) {
                    current = document
                    continue
                }
                directoryCache.remove(path)
            }
            val child = current.findFile(name)
                ?.takeIf { it.isDirectory }
                ?: current.createDirectory(name)
                ?: return null
            if (directoryCache.size >= MAX_CACHED_DIRECTORIES) directoryCache.clear()
            directoryCache[path] = child.uri
            current = child
        }
        return current.uri
    }

    fun createFile(dir: Uri, name: String, mime: String): Uri? = when (dir.scheme) {
        "file" -> {
            val parent = dir.path?.let(::File) ?: return null
            parent.mkdirs()
            Uri.fromFile(File(parent, name))
        }
        else -> {
            val document = doc(dir) ?: return null
            document.findFile(name)?.uri ?: document.createFile(mime, name)?.uri
        }
    }

    /**
     * Creates [name] without first asking the provider whether it already exists.
     *
     * [createFile] resolves an existing document first, which costs one provider query per
     * call. The staging writer creates a `name.part` document that is almost never already
     * there, so on a picked folder that query was pure overhead on every manga page.
     */
    fun createFileUnchecked(dir: Uri, name: String, mime: String): Uri? = when (dir.scheme) {
        "file" -> createFile(dir, name, mime)
        else -> {
            val document = doc(dir) ?: return null
            val created = runCatching { document.createFile(mime, name) }.getOrNull()
                ?: return document.findFile(name)?.uri
            val createdName = created.name
            // A name the provider could not report is not evidence of a rename, so it is
            // used as it came back rather than being deleted on a guess.
            if (createdName == null || createdName == name) return created.uri
            // A provider that will not overwrite does not fail the create, it appends
            // " (1)" to the name. Keeping that document would leave the part from an
            // interrupted run behind and rename the wrong one, so the duplicate is dropped
            // and the existing part is taken over instead.
            runCatching { DocumentsContract.deleteDocument(resolver, created.uri) }
            document.findFile(name)?.uri ?: created.uri
        }
    }

    fun child(dir: Uri, name: String): Uri? = when (dir.scheme) {
        "file" -> dir.path?.let { Uri.fromFile(File(it, name)) }
        else -> doc(dir)?.findFile(name)?.uri
    }

    /**
     * Files sitting in the same folder as [uri], with their names and sizes.
     *
     * Subtitle sidecars live next to the video, so finding them needs a directory listing
     * rather than a fixed name. A user-picked downloads folder is a `content://` tree and
     * an app-private one is a real directory; both are handled here so callers never have
     * to know which kind of storage the row used.
     */
    fun siblings(uri: Uri): List<Sibling> = runCatching {
        when (uri.scheme) {
            "file" -> uri.path?.let(::File)?.parentFile?.listFiles()?.map { file ->
                Sibling(file.name, file.length(), Uri.fromFile(file).toString())
            }.orEmpty()
            else -> {
                // A document created through a picked folder has no parent object attached,
                // so `parentFile` is null there. The folder is still derivable from the
                // document id that the tree URI already carries.
                val parent = doc(uri)?.parentFile ?: parentOf(uri)
                parent?.let(::listingFilesIn).orEmpty()
            }
        }
    }.getOrDefault(emptyList())

    /** [listing] for a folder already resolved to a [DocumentFile]. */
    private fun listingFilesIn(parent: DocumentFile): List<Sibling> = contentListing(parent.uri)

    /** One query for the file rows of a `content://` folder, or the per-child fallback. */
    private fun contentListing(dir: Uri): List<Sibling> =
        queryChildren(dir)?.filterNot { it.isDirectory }?.map { it.toSibling() }
            ?: doc(dir)?.listFiles()
                ?.filter { it.isFile && it.name != null }?.map { child ->
                    Sibling(child.name.orEmpty(), child.length(), child.uri.toString())
                }.orEmpty()

    /**
     * Everything directly inside the folder [dir], with names, sizes and URIs.
     *
     * A chapter is dozens of pages, and asking the provider about each page one at a time
     * costs a content query per page: checking, then sizing, then finding it again. One
     * listing answers all of them at once, which is what makes a saved chapter open at
     * once instead of after a visible pause.
     *
     * That only held for names before. `DocumentFile.length()` is a separate query per
     * child, so a 200-page chapter still cost about 200 of them and the pause came back
     * the moment the caller wanted sizes. The provider is asked once for a cursor that
     * carries `DISPLAY_NAME`, `SIZE` and `DOCUMENT_ID` together, and a provider that
     * refuses that projection falls back to the per-child read instead of an empty list.
     */
    fun listing(dir: Uri): List<Sibling> = runCatching {
        when (dir.scheme) {
            "file" -> dir.path?.let(::File)?.listFiles()?.filter { it.isFile }?.map { file ->
                Sibling(file.name, file.length(), Uri.fromFile(file).toString())
            }.orEmpty()
            else -> contentListing(dir)
        }
    }.getOrDefault(emptyList())

    /** One row of a folder listing, before the callers decide which kinds they want. */
    private class ChildRow(
        val name: String,
        val size: Long,
        val uri: String,
        val isDirectory: Boolean
    ) {
        fun toSibling(): Sibling = Sibling(name, size, uri)
    }

    /**
     * One round trip for a whole folder, or null when the provider will not answer
     * `DISPLAY_NAME`/`SIZE`/`DOCUMENT_ID` and the caller should fall back.
     *
     * Directories are included so a size walk can see them; [listing] keeps only files,
     * because a folder inside a chapter folder is not a page, a subtitle or the manifest.
     */
    private fun queryChildren(dir: Uri): List<ChildRow>? {
        val childrenUri = runCatching {
            DocumentsContract.buildChildDocumentsUriUsingTree(
                dir,
                DocumentsContract.getDocumentId(dir)
            )
        }.getOrNull() ?: return null
        // Explicit try/finally rather than `?.use`: the cursor is the one resource here
        // that a provider can fail to hand back, and closing it on every path (including
        // the two early returns below) is easier to check than a safe-call chain.
        val cursor = runCatching {
            resolver.query(childrenUri, CHILD_PROJECTION, null, null, null)
        }.getOrNull() ?: return null
        // A provider that fails halfway through the rows is treated the same as one that
        // refuses the projection: the caller falls back to per-child reads.
        return runCatching {
            try {
                val nameAt = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val sizeAt = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                val idAt = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val mimeAt = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                if (nameAt < 0 || idAt < 0) return@runCatching null
                val rows = ArrayList<ChildRow>(cursor.count)
                while (cursor.moveToNext()) {
                    val id = cursor.getString(idAt) ?: continue
                    rows += ChildRow(
                        name = cursor.getString(nameAt).orEmpty(),
                        // A size the provider does not keep is reported as -1; a page with
                        // no known size is 0 bytes as far as a caller is concerned.
                        size = if (sizeAt >= 0 && !cursor.isNull(sizeAt)) {
                            cursor.getLong(sizeAt).coerceAtLeast(0L)
                        } else {
                            0L
                        },
                        uri = DocumentsContract.buildDocumentUriUsingTree(dir, id).toString(),
                        isDirectory = mimeAt >= 0 &&
                            cursor.getString(mimeAt) == DocumentsContract.Document.MIME_TYPE_DIR
                    )
                }
                rows
            } finally {
                cursor.close()
            }
        }.getOrNull()
    }

    /**
     * The folder that contains [uri], or null when it is the tree root or not a folder.
     *
     * A chapter folder's markers have to reach the title folder above it, and a picked
     * folder's document id cannot be split on `/`: it is an opaque, percent-encoded string.
     * The tree API knows the real parent, so the walk asks it instead of guessing.
     */
    fun parent(uri: Uri?): Uri? {
        if (uri == null) return null
        if (uri.scheme == "file") {
            val file = uri.path?.let(::File)?.parentFile ?: return null
            return Uri.fromFile(file)
        }
        return parentOf(uri)?.uri
    }

    /** The containing folder of a document inside a picked tree, or null at the root. */
    private fun parentOf(uri: Uri): DocumentFile? {
        if (!DocumentsContract.isTreeUri(uri)) return null
        val id = runCatching { DocumentsContract.getDocumentId(uri) }.getOrNull() ?: return null
        val rootId = runCatching { DocumentsContract.getTreeDocumentId(uri) }.getOrNull()
            ?: return null
        val parentId = parentDocumentId(rootId, id) ?: return null
        val parentUri = runCatching {
            DocumentsContract.buildDocumentUriUsingTree(uri, parentId)
        }.getOrNull() ?: return null
        return doc(parentUri)
    }

    /** Writes in one pass through a `name.part` document, then renames it into place. */
    fun writeStaged(dir: Uri, name: String, mime: String, bytes: ByteArray): Uri? {
        if (dir.scheme == "file") {
            val parent = dir.path?.let(::File) ?: return null
            parent.mkdirs()
            val target = File(parent, name)
            val part = File(parent, "$name$PART_SUFFIX")
            part.writeBytes(bytes)
            if (part.renameTo(target)) return Uri.fromFile(target)
            if (target.exists()) target.delete()
            part.copyTo(target, overwrite = true)
            part.delete()
            return Uri.fromFile(target)
        }
        val part = createFileUnchecked(dir, name + PART_SUFFIX, mime) ?: return null
        write(part, bytes)
        // The rename has to go through a tree-scoped document. A document created inside a
        // picked folder has a `/tree/<root>/document/<id>` URI, and wrapping one from
        // `fromSingleUri` produces a SingleDocumentFile whose renameTo throws
        // UnsupportedOperationException rather than failing. That exception used to escape
        // writeStaged and fail every manga page written to a chosen folder, while films
        // (written with no rename) worked. The copy below stays as the fallback for
        // providers that refuse to rename.
        val staged = documentFor(part)
        val renamed = runCatching { staged?.renameTo(name) }.getOrNull() == true
        // After a successful rename the document object holds the new URI, which is exact
        // even when the provider does not list the folder back immediately.
        if (renamed) return staged?.uri ?: child(dir, name) ?: part
        val target = createFile(dir, name, mime) ?: run {
            delete(part)
            return null
        }
        copy(part, target)
        delete(part)
        return target
    }

    fun write(uri: Uri, bytes: ByteArray) {
        resolver.openOutputStream(uri, "wt")?.use { it.write(bytes) }
            ?: throw IOException("The downloads folder refused a file.")
    }

    fun writeText(uri: Uri, text: String) = write(uri, text.toByteArray(Charsets.UTF_8))

    fun openOutput(uri: Uri) =
        resolver.openOutputStream(uri, "wt")
            ?: throw IOException("The downloads folder refused a file.")

    /**
     * Opens [uri] for appending. `"wa"` is append rather than `"rwt"`, which would truncate
     * the bytes a resumed download is meant to keep.
     */
    fun openAppend(uri: Uri): java.io.OutputStream =
        resolver.openOutputStream(uri, "wa")
            ?: throw IOException("The downloads folder refused a file.")

    /**
     * A partially downloaded video, written beside its final name and renamed when complete.
     *
     * It deliberately does not end in `.part`: that suffix is how the storage report finds
     * files abandoned by a failed transfer, and a paused download is not abandoned. Deleting
     * a user's half-finished film on a cleanup pass would defeat the point of resuming it.
     */
    fun createPartial(dir: Uri, name: String, mime: String): Uri? =
        createFile(dir, partialName(name), mime)

    /**
     * The partial file for [name], from a folder listing. Returns it whether or not it still
     * has bytes, because a zero-byte partial is merely the first attempt's starting point.
     */
    fun partialIn(listing: List<Sibling>, name: String): Sibling? =
        listing.firstOrNull { it.name == partialName(name) }

    fun sizeOf(uri: Uri?): Long = if (uri == null) 0L else size(uri)

    /**
     * Renames a finished partial to [name]. The rename is attempted first, then a copy, for
     * the same provider reasons as [writeStaged]: some picked folders refuse to rename.
     */
    fun finishPartial(partial: Uri, dir: Uri, name: String, mime: String): Uri? {
        if (partial.scheme == "file") {
            val from = partial.path?.let(::File) ?: return null
            val to = dir.path?.let { File(it, name) } ?: return null
            if (to.exists()) to.delete()
            if (from.renameTo(to)) return Uri.fromFile(to)
            from.copyTo(to, overwrite = true)
            from.delete()
            return Uri.fromFile(to)
        }
        val staged = documentFor(partial)
        if (runCatching { staged?.renameTo(name) }.getOrNull() == true) {
            return staged?.uri ?: child(dir, name)
        }
        val target = createFile(dir, name, mime) ?: return null
        copy(partial, target)
        delete(partial)
        return target
    }

    fun readText(uri: Uri, limit: Long = MAX_TEXT_BYTES): String? = runCatching {
        // Hoisted for the same reason as [queryChildren]: a `?.use` leaves the null branch
        // invisible, so a missed close looks identical to a handled one.
        val input = resolver.openInputStream(uri) ?: return@runCatching null
        input.use {
            val output = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(16 * 1024)
            var total = 0L
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                total += read
                if (total > limit) throw IOException("That file is too large to read")
                output.write(buffer, 0, read)
            }
            output.toByteArray().toString(Charsets.UTF_8)
        }
    }.getOrNull()

    /**
     * Marks [dir] as not-a-gallery-folder, the same way Komikku and Mihon do.
     *
     * Android's media indexer walks a shared folder and adds every image it finds there to
     * the gallery. An empty `.nomedia` file tells the indexer to skip the folder and
     * everything under it, so a saved chapter stops appearing among the user's photos
     * without anything being hidden from the app itself: the pages are still plain files,
     * and a broken or removed marker only affects the gallery.
     *
     * The file is only created when it is missing. Repeated chapter downloads used to
     * rewrite it on every run, which is harmless but pointless.
     *
     * @return true when this call created the marker, false when the folder already had
     * one (or could not be marked). The startup pass uses this to rescan only the folders
     * whose pages were indexed before the marker existed; a folder that already had one was
     * never indexed, so asking the media scanner about it would be a wasted query.
     */
    fun ensureNoMedia(dir: Uri?, name: String = NO_MEDIA_FILE): Boolean {
        if (dir == null) return false
        return runCatching {
            val existing = child(dir, name)
            if (existing != null && exists(existing)) return@runCatching false
            val created = createFile(dir, name, "application/octet-stream")
                ?: return@runCatching false
            // An empty file is what every gallery app expects; some pickers refuse to
            // create a file without a writer, so the stream is opened and closed once.
            openOutput(created).close()
            true
        }.getOrDefault(false)
    }

    /**
     * Asks the media indexer to look at [dir] again, so pages that were already added to
     * the gallery before the `.nomedia` marker existed are dropped from it.
     *
     * The scanner only understands real filesystem paths. A picked folder arrives as a
     * `content://com.android.externalstorage.documents` tree, so [localPath] turns its
     * document id back into the directory the scanner can walk; without that step the
     * marker would stop new pages from being indexed but leave the old ones in the gallery.
     */
    fun rescan(dir: Uri?) {
        val target = localPath(dir) ?: return
        runCatching {
            android.media.MediaScannerConnection.scanFile(
                context,
                arrayOf(target.absolutePath),
                null,
                null
            )
        }
    }

    /**
     * The real directory behind [uri], or null when it has none (another provider's tree,
     * a cloud document, or a grant we only see through SAF).
     *
     * External-storage document ids are `volume:path` (`primary:Download/AllFun/...`), which
     * is the one SAF shape that maps back to an ordinary directory. Anything else is left
     * alone rather than guessed at: scanning the wrong path would be worse than not scanning.
     */
    fun localPath(uri: Uri?): File? {
        if (uri == null) return null
        if (uri.scheme == "file") return uri.path?.let(::File)
        if (uri.authority != EXTERNAL_STORAGE_AUTHORITY) return null
        val id = runCatching {
            if (DocumentsContract.isTreeUri(uri)) {
                DocumentsContract.getTreeDocumentId(uri)
            } else {
                DocumentsContract.getDocumentId(uri)
            }
        }.getOrNull() ?: return null
        val volume = id.substringBefore(':', "").ifEmpty { return null }
        val path = id.substringAfter(':', "")
        val root = when (volume) {
            "primary" -> android.os.Environment.getExternalStorageDirectory()
            // A removable card's id is its UUID, and that is also its mount folder name.
            else -> File("/storage", volume)
        }
        return File(root, path)
    }

    fun exists(uri: Uri?): Boolean {
        if (uri == null) return false
        return when (uri.scheme) {
            "content" -> doc(uri)?.exists() == true
            else -> uri.path?.let { File(it).exists() } == true
        }
    }

    fun size(uri: Uri?): Long {
        if (uri == null) return 0L
        return when (uri.scheme) {
            "content" -> sizeOfDocument(uri)
            else -> {
                val file = uri.path?.let(::File) ?: return 0L
                if (file.isDirectory) {
                    file.walkTopDown().filter { it.isFile }.sumOf { it.length() }
                } else {
                    file.length()
                }
            }
        }
    }

    /**
     * Sums a document tree from the listings, not from [DocumentFile].
     *
     * The old version called `listFiles()` and then recursed through `size(child.uri)`,
     * which re-wrapped every child and asked the provider about it again one at a time.
     * A saved chapter is one flat folder of pages, so the common case needs exactly one
     * query and no recursion at all; a nested folder costs one listing per level instead
     * of one query per entry. Symlink-like loops cannot happen in a tree, but a depth cap
     * keeps a pathological provider from recursing forever.
     */
    private fun sizeOfDocument(uri: Uri, depth: Int = 0): Long {
        val document = doc(uri) ?: return 0L
        if (!document.isDirectory) return document.length().coerceAtLeast(0L)
        if (depth >= MAX_TREE_DEPTH) return 0L
        // A listing gives every child's size in the same query, so only real subfolders
        // need another round trip.
        val children = queryChildren(uri) ?: document.listFiles().map { child ->
            ChildRow(
                name = child.name.orEmpty(),
                size = child.length(),
                uri = child.uri.toString(),
                isDirectory = child.isDirectory
            )
        }
        var total = 0L
        for (child in children) {
            if (!child.isDirectory) {
                total += child.size
            } else {
                val childUri = parse(child.uri) ?: continue
                total += sizeOfDocument(childUri, depth + 1)
            }
        }
        return total
    }

    fun nonEmpty(uri: Uri?): Boolean = hasContent(uri)

    /** Whether [uri] is a folder. Used to refuse deleting a title's shelf as one download. */
    fun isDirectory(uri: Uri?): Boolean {
        if (uri == null) return false
        return when (uri.scheme) {
            "content" -> doc(uri)?.isDirectory == true
            else -> uri.path?.let { File(it).isDirectory } == true
        }
    }

    /**
     * Whether [uri] is a file or folder with something in it, without walking it.
     *
     * Startup used to call [size] on every saved chapter, which sums the length of every
     * page: a library of a few hundred chapters meant reading thousands of file records
     * before the app was usable. One listing is enough to answer "is this still here".
     */
    fun hasContent(uri: Uri?): Boolean {
        if (uri == null) return false
        return when (uri.scheme) {
            "content" -> {
                val document = doc(uri) ?: return false
                if (!document.isDirectory) return document.length() > 0L
                // The folder listing already carries every child's size, so "is anything
                // in here" costs one query instead of one per page.
                queryChildren(uri)?.any { !it.isDirectory && it.size > 0L }
                    ?: document.listFiles().any { it.isFile && it.length() > 0L }
            }
            else -> {
                val file = uri.path?.let(::File) ?: return false
                if (!file.isDirectory) return file.length() > 0L
                file.listFiles()?.any { it.isFile && it.length() > 0L } == true
            }
        }
    }

    /**
     * Whether the folder holding [uri] answers at all.
     *
     * [hasContent] asks the file itself, and `DocumentsContractApi19` answers "nothing" for
     * both a document that is gone and a volume that is not mounted: it turns every provider
     * error into a default value. Querying the tree root is the call that still throws when
     * the card is out, so the startup check can tell "the user deleted the file" from "the
     * folder is not there right now".
     */
    internal fun folderAnswers(uri: Uri): Boolean = treeRoot(uri)?.let(::answers) == true

    /**
     * Whether the provider behind [uri] answered a query.
     *
     * Same shape as [queryChildren]: a provider that refuses to hand back a cursor is
     * exactly the case being tested for, and the cursor is closed on every path.
     */
    internal fun answers(uri: Uri): Boolean {
        val cursor = runCatching {
            resolver.query(uri, arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID), null, null, null)
        }.getOrNull() ?: return false
        return try {
            cursor.moveToFirst()
            true
        } finally {
            cursor.close()
        }
    }

    /** Deletes a file, or a directory with everything under it. */
    fun delete(uri: Uri?) {
        if (uri == null) return
        if (!owns(uri)) return
        runCatching {
            when (uri.scheme) {
                "content" -> {
                    val document = doc(uri)
                    if (document?.isDirectory == true) {
                        document.listFiles().forEach { delete(it.uri) }
                    }
                    DocumentsContract.deleteDocument(resolver, uri)
                }
                else -> uri.path?.let { File(it).deleteRecursively() }
            }
        }
        // A deleted folder must not stay in the directory cache: the next download of the
        // same chapter would otherwise reuse a document that no longer exists.
        directoryCache.entries.removeIf { (_, cached) ->
            cached == uri || cached.toString().startsWith(uri.toString())
        }
    }

    /** Copies [source] into [dir], used when a torrent finishes in private staging. */
    fun importFile(dir: Uri, name: String, mime: String, source: File): Uri? {
        if (dir.scheme == "file" && dir.path?.let { File(it).canonicalPath } ==
            source.parentFile?.canonicalPath
        ) {
            return Uri.fromFile(source)
        }
        // `createFile` hands back a document that already has this name, and a film's name
        // is its title: a second attempt would otherwise truncate the first copy before the
        // new bytes arrive.
        val existed = exists(dir, name)
        val target = createFile(dir, name, mime) ?: return null
        try {
            // Kept as one expression: a stream held in a local is what the Recycle check
            // reports on, and a `?.use` chain is what the rest of this file uses.
            val wrote = source.inputStream().use { input ->
                resolver.openOutputStream(target, "wt")?.use { out ->
                    input.copyTo(out, 512 * 1024)
                    true
                } == true
            }
            if (!wrote) throw IOException("Could not copy a file inside the downloads folder.")
            return target
        } catch (error: Throwable) {
            // A copy that dies half way left a film-sized fragment under the film's real
            // name. The row never learns its path, so nothing owns the fragment, and it
            // plays as a corrupt video until "Clean orphaned files" finds it. Only a
            // document this call created is removed; one that was already there is not
            // ours to delete.
            if (!existed) runCatching { delete(target) }
            throw error
        }
    }

    /** Whether [dir] already holds a document called [name]. */
    private fun exists(dir: Uri, name: String): Boolean = when (dir.scheme) {
        "file" -> dir.path?.let { File(it, name).exists() } == true
        else -> doc(dir)?.findFile(name) != null
    }

    private fun copy(from: Uri, to: Uri) {
        resolver.openInputStream(from)?.use { input ->
            resolver.openOutputStream(to, "wt")?.use { output ->
                input.copyTo(output, 256 * 1024)
            }
        } ?: throw IOException("Could not copy a file inside the downloads folder.")
    }

    /**
     * A row's path is data, not a trust boundary: only documents that live under one of
     * the folders this app has a persisted grant for may be deleted.
     */
    fun owns(uri: Uri): Boolean = when (uri.scheme) {
        "file" -> {
            val root = runCatching { privateRoot.canonicalFile }.getOrNull() ?: return false
            val file = uri.path?.let { runCatching { File(it).canonicalFile }.getOrNull() }
                ?: return false
            file == root || file.path.startsWith(root.path + File.separator)
        }
        "content" -> treeRoot(uri) != null
        else -> false
    }

    /**
     * The persisted tree that contains [uri], or null when this app holds no grant for it.
     *
     * [owns] only needs the yes/no; the startup check also needs the tree itself, because
     * asking a *file* whether it is there answers "no" both for a deleted file and for a
     * card that is not mounted. Asking the folder tells those apart.
     */
    internal fun treeRoot(uri: Uri): Uri? = when (uri.scheme) {
        "content" -> {
            val id = runCatching { DocumentsContract.getDocumentId(uri) }.getOrNull()
                ?: return null
            resolver.persistedUriPermissions.firstOrNull { permission ->
                val tree = permission.uri
                if (!DocumentsContract.isTreeUri(tree)) return@firstOrNull false
                val treeId = runCatching { DocumentsContract.getTreeDocumentId(tree) }
                    .getOrNull() ?: return@firstOrNull false
                ownsDocumentId(treeId, id)
            }?.uri
        }
        else -> null
    }

    /** The path of [file] relative to app storage, for moving old downloads into a tree. */
    fun relativeToPrivate(file: File): List<String>? {
        val root = runCatching { privateRoot.canonicalFile }.getOrNull() ?: return null
        val target = runCatching { file.canonicalFile }.getOrNull() ?: return null
        if (!target.path.startsWith(root.path + File.separator)) return null
        return target.relativeTo(root).invariantSeparatorsPath
            .split('/')
            .filter { it.isNotBlank() }
    }

    private fun doc(uri: Uri): DocumentFile? = runCatching { documentFor(uri) }.getOrNull()

    /**
     * Wraps [uri] in the document type that can actually mutate it.
     *
     * A file created under a picked folder has a `/tree/<root>/document/<id>` URI. That is
     * a tree URI, so it needs [DocumentFile.fromTreeUri]; `fromSingleUri` would wrap it in
     * a SingleDocumentFile, whose `renameTo`, `createFile` and `listFiles` all throw
     * `UnsupportedOperationException`. The fallback keeps a plain `/document/<id>` URI
     * (as produced by providers outside a tree) working.
     */
    internal fun documentFor(uri: Uri): DocumentFile? {
        if (uri.scheme != "content") return null
        return if (DocumentsContract.isTreeUri(uri)) {
            DocumentFile.fromTreeUri(context, uri)
        } else {
            DocumentFile.fromSingleUri(context, uri)
        }
    }

    /** True when [uri] points at a document inside a picked tree, not a standalone one. */
    internal fun isTreeDocument(uri: Uri): Boolean =
        uri.scheme == "content" && DocumentsContract.isTreeUri(uri)

    companion object {
        private const val PART_SUFFIX = ".part"

        /** Columns that answer a folder listing in one query instead of one per child. */
        private val CHILD_PROJECTION = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE
        )

        /**
         * Suffix for a resumable single-file download. Distinct from [PART_SUFFIX] so the
         * storage report does not treat a paused film as garbage and delete it.
         */
        const val PARTIAL_SUFFIX = ".part-download"

        fun partialName(name: String): String = name + PARTIAL_SUFFIX

        /**
         * Whether [documentId] sits inside the tree whose document id is [treeId].
         *
         * A picked folder's grant covers its children, whose ids continue the tree's id
         * after a slash: `primary:Download/AllFun` owns `primary:Download/AllFun/Manga/…`.
         * A tree that is a storage root is the exception: its id is just the volume
         * (`primary:`), and its children's ids continue it without a slash. Comparing only
         * against `"$treeId/"` made every document under a root-picked folder look foreign:
         * `delete` refused to touch it, cleanup skipped it, and a genuinely deleted file
         * was reported as a revoked folder grant instead of as missing.
         */
        internal fun ownsDocumentId(treeId: String, documentId: String): Boolean {
            if (treeId.isEmpty() || documentId.isEmpty()) return false
            if (documentId == treeId) return true
            if (treeId.endsWith(":")) return documentId.startsWith(treeId)
            return documentId.startsWith("$treeId/")
        }

        /** Marker that keeps a downloads folder out of the device gallery. */
        const val NO_MEDIA_FILE = ".nomedia"

        /** Upper bound for a text document read through [readText] (pages.json, a chapter). */
        const val MAX_TEXT_BYTES = 32L * 1024 * 1024

        /** Directory URIs remembered per process; cleared wholesale when it grows too large. */
        private const val MAX_CACHED_DIRECTORIES = 512

        /**
         * Depth cap for [sizeOfDocument]. A picked tree is a tree, so this only stops a
         * broken provider that lists itself as its own child.
         */
        private const val MAX_TREE_DEPTH = 16

        /** The SAF provider whose document ids map back to real external-storage paths. */
        private const val EXTERNAL_STORAGE_AUTHORITY = "com.android.externalstorage.documents"

        fun folderFor(kind: MediaKind): String = when (kind) {
            MediaKind.MANGA -> "Manga"
            MediaKind.NOVEL -> "Books"
            MediaKind.MOVIE, MediaKind.SERIES -> "Movies"
        }

        fun safeName(name: String): String {
            val cleaned = name.replace(Regex("""[\\/:*?"<>|]"""), "_")
                .trim()
                .take(60)
            // `.` and `..` are valid single path segments but mean "this folder" and "parent
            // folder"; a provider title or chapter named `..` would otherwise write outside
            // the downloads root. They are the only dot-only names that can escape.
            return cleaned.takeUnless { it.isEmpty() || it == "." || it == ".." } ?: "item"
        }

        /**
         * The document id of the folder that contains [id], given the tree's root id.
         *
         * Storage providers compose child ids as `<parent>/<name>`, so the parent is
         * everything before the last separator. The tree root has no parent, and a root id
         * that happens to contain a separator (some providers use `root:folder`) must not
         * be truncated into a different document.
         */
        fun parentDocumentId(rootId: String, id: String): String? {
            if (id == rootId) return null
            val cut = id.lastIndexOf('/')
            if (cut <= 0) return null
            val parent = id.substring(0, cut)
            return parent.takeIf { it.isNotEmpty() }
        }
    }
}

/**
 * One entry in a downloads folder: enough to spot sidecars without opening them. [url] is
 * the string form, so matching testable plain data without an Android `Uri`.
 */
data class Sibling(val name: String, val size: Long, val url: String)
