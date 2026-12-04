package app.allfun.data.download

import android.content.Context
import android.net.Uri
import android.os.Environment
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * A picked downloads folder is a `content://` tree, and writing into one goes through
 * `DocumentFile`. Two things there were wrong in a way that only showed up on manga
 * chapters (the one path that stages every page before renaming it into place) and on
 * subtitle sidecars (the one path that lists a folder to find them):
 *
 * - a document created inside a picked folder has a `/tree/<root>/document/<id>` URI, and
 *   wrapping that with `fromSingleUri` yields a document whose `renameTo` throws
 *   `UnsupportedOperationException`. Every page write failed, so a manhwa chapter could
 *   never finish, while films (which write a single file with no rename) worked.
 * - `DocumentFile.parentFile` is null for anything made from a tree root, so listing the
 *   video's neighbours found nothing and a downloaded film offered no subtitles.
 *
 * These cases pin the decisions that failed, not just the symptoms.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class PickedFolderWriteTest {

    @get:Rule
    val temp = TemporaryFolder()

    private val context: Context = ApplicationProvider.getApplicationContext()

    /**
     * The tree URI shape a picked folder produces. The real provider is not involved here;
     * only the URI's structure decides which document type is used, which is the part that
     * was wrong.
     */
    private fun treeDocument(parent: String, id: String): Uri = Uri.parse(
        "content://com.android.externalstorage.documents/tree/$parent/document/$id"
    )

    @Test
    fun aPageInsideAPickedFolderIsWrittenThroughATreeDocument() {
        val storage = DownloadStorage(context)
        val part = treeDocument("primary:Downloads", "primary:Downloads/AllFun/Manga/T/page_001.jpg.part")

        // This is the exact decision that failed. A standalone document's renameTo throws
        // UnsupportedOperationException, so the page write must be wrapped as a tree
        // document or the chapter can never be completed.
        val document = storage.documentFor(part)

        assertEquals("androidx.documentfile.provider.TreeDocumentFile", document!!.javaClass.name)
        assertTrue(storage.isTreeDocument(part))
    }

    @Test
    fun aDocumentOutsideATreeStillUsesTheSingleDocumentWrapper() {
        val storage = DownloadStorage(context)
        val single = Uri.parse(
            "content://com.android.providers.downloads.documents/document/42"
        )

        val document = storage.documentFor(single)

        assertEquals(
            "androidx.documentfile.provider.SingleDocumentFile",
            document!!.javaClass.name
        )
        assertFalse(storage.isTreeDocument(single))
    }

    @Test
    fun aStagedPageIsRenamedIntoPlaceInAppStorage() {
        val storage = DownloadStorage(context)
        val dir = Uri.fromFile(temp.newFolder("Manga", "Chapter 1"))

        val written = storage.writeStaged(dir, "page_001.jpg", "image/jpeg", byteArrayOf(1, 2, 3))

        assertEquals("page_001.jpg", File(written!!.path!!).name)
        assertEquals(3, File(dir.path!!, "page_001.jpg").length())
        // The staging file must not survive the rename.
        assertFalse(File(dir.path!!, "page_001.jpg.part").exists())
    }

    @Test
    fun aRewrittenPageIsNotLeftBehindWhenTheTargetAlreadyExists() {
        val storage = DownloadStorage(context)
        val dir = Uri.fromFile(temp.newFolder("Manga", "Chapter 2"))
        File(dir.path!!, "page_001.jpg").writeBytes(byteArrayOf(9, 9, 9, 9, 9))

        val written = storage.writeStaged(dir, "page_001.jpg", "image/jpeg", byteArrayOf(1, 2, 3))

        assertEquals("page_001.jpg", File(written!!.path!!).name)
        // The new bytes win; the old, larger file must not be the one kept.
        assertEquals(3, File(dir.path!!, "page_001.jpg").length())
    }

    @Test
    fun aFolderIsListedForSidecarsInAppStorage() {
        val storage = DownloadStorage(context)
        val dir = temp.newFolder("Movies", "Film")
        File(dir, "Film.mp4").writeBytes(ByteArray(10))
        File(dir, "Film.en.vtt").writeText("WEBVTT")

        val siblings = storage.siblings(Uri.fromFile(File(dir, "Film.mp4")))

        assertTrue(siblings.any { it.name == "Film.en.vtt" })
    }

    /**
     * A chapter page list is resolved from one listing, not from a query per page. The
     * listing must therefore carry the real name and size of each page, because those are
     * also what a resumed download uses to skip pages it already has.
     */
    @Test
    fun aChapterFolderIsListedOnceWithRealNamesAndSizes() {
        val storage = DownloadStorage(context)
        val dir = temp.newFolder("Manga", "Title", "Chapter 1")
        File(dir, "page_001.jpg").writeBytes(ByteArray(11))
        File(dir, "page_002.png").writeBytes(ByteArray(22))
        File(dir, "pages.json").writeText("[]")

        val listing = storage.listing(Uri.fromFile(dir))

        assertEquals(
            mapOf("page_001.jpg" to 11L, "page_002.png" to 22L),
            listing.filter { it.name.startsWith("page_") }
                .associate { it.name to it.size }
        )
        // The manifest is not a page, but listing it costs nothing and callers filter by
        // name; what matters is that every entry has a usable URI.
        assertTrue(listing.all { it.url.startsWith("file://") })
    }

    @Test
    fun listingAMissingFolderReturnsNothingInsteadOfThrowing() {
        val storage = DownloadStorage(context)
        val missing = Uri.fromFile(File(temp.root, "Manga/Not there"))

        assertTrue(storage.listing(missing).isEmpty())
    }

    /**
     * A chapter is a folder of images, so the gallery would add every page unless the
     * folder carries the marker Komikku and Mihon use. The marker must be empty: Android
     * only looks at the name, and anything inside would be read by nobody.
     */
    @Test
    fun aChapterFolderGetsAnEmptyNoMediaMarker() {
        val storage = DownloadStorage(context)
        val dir = temp.newFolder("Manga", "Title", "Chapter 1")
        File(dir, "page_001.jpg").writeBytes(ByteArray(11))

        assertTrue(storage.ensureNoMedia(Uri.fromFile(dir)))

        val marker = File(dir, ".nomedia")
        assertTrue(marker.exists())
        assertEquals(0L, marker.length())
    }

    @Test
    fun anExistingMarkerIsLeftAlone() {
        val storage = DownloadStorage(context)
        val dir = temp.newFolder("Manga", "Title", "Chapter 2")
        val marker = File(dir, ".nomedia")
        // A marker another app wrote must not be rewritten on every chapter download.
        marker.writeBytes(byteArrayOf(1, 2, 3))
        val touched = marker.lastModified()

        // False means "already marked": only a folder that just gained a marker needs the
        // media rescan, so this return value drives startup rather than being cosmetic.
        assertFalse(storage.ensureNoMedia(Uri.fromFile(dir)))

        assertEquals(3L, marker.length())
        assertEquals(touched, marker.lastModified())
    }

    /**
     * Startup marks the title folder as well as the chapter folder. The parent must come
     * from the real filesystem, not from cutting the path string, or a folder name with a
     * space or an encoded character would resolve to the wrong place.
     */
    @Test
    fun theParentOfAChapterFolderIsTheTitleFolder() {
        val storage = DownloadStorage(context)
        val dir = temp.newFolder("Manga", "One Piece", "Chapter 7")

        val parent = storage.parent(Uri.fromFile(dir))

        assertEquals(File(temp.root, "Manga/One Piece"), File(requireNotNull(parent).path!!))
        // Walking further must reach the kind folder, and then the picked/app root.
        val grandparent = storage.parent(parent)
        assertEquals(File(temp.root, "Manga"), File(requireNotNull(grandparent).path!!))
    }

    /**
     * The media scanner only walks real paths, and a picked downloads folder is a SAF tree.
     * Turning the tree back into a directory is what lets startup rescan a public folder and
     * drop pages that were indexed before the marker existed.
     */
    @Test
    fun aPickedTreeMapsBackToARealDirectoryForTheMediaScanner() {
        val storage = DownloadStorage(context)
        val tree = Uri.parse(
            "content://com.android.externalstorage.documents/tree/primary%3ADownload%2FAllFun%2FManga"
        )

        val path = storage.localPath(tree)

        assertEquals(
            File(Environment.getExternalStorageDirectory(), "Download/AllFun/Manga"),
            path
        )
    }

    @Test
    fun aRemovableCardTreeMapsToItsMountPoint() {
        val storage = DownloadStorage(context)
        val tree = Uri.parse(
            "content://com.android.externalstorage.documents/tree/1234-ABCD%3AComics%2FManga"
        )

        assertEquals(File("/storage/1234-ABCD/Comics/Manga"), storage.localPath(tree))
    }

    @Test
    fun aForeignProviderIsLeftAloneInsteadOfGuessed() {
        val storage = DownloadStorage(context)
        // A cloud provider's ids are opaque; scanning a guessed path would be worse than
        // not scanning at all.
        val cloud = Uri.parse("content://com.google.android.apps.docs.storage/tree/abc%3Axyz")

        assertNull(storage.localPath(cloud))
        assertNull(storage.localPath(Uri.parse("content://com.android.externalstorage.documents/tree/nocolon")))
    }

    @Test
    fun theMarkerIsNotMistakenForAChapterPage() {
        val storage = DownloadStorage(context)
        val dir = temp.newFolder("Manga", "Title", "Chapter 3")
        File(dir, "page_001.jpg").writeBytes(ByteArray(11))
        storage.ensureNoMedia(Uri.fromFile(dir))

        val listing = storage.listing(Uri.fromFile(dir))

        // The listing includes the marker, but the reader resolves pages by the manifest's
        // names, so it can never be handed to the image loader as a page.
        assertEquals(listOf("page_001.jpg"), listing.map { it.name }.filter { it != ".nomedia" })
        assertTrue(listing.any { it.name == ".nomedia" })
    }

    @Test
    fun theParentOfADocumentIsDerivedFromItsId() {
        // Providers compose child ids as `<parent>/<name>`, so the folder of a page is
        // everything before the last separator. The tree root itself has no parent.
        assertEquals(
            "primary:Downloads/AllFun/Manga/Title",
            DownloadStorage.parentDocumentId(
                "primary:Downloads",
                "primary:Downloads/AllFun/Manga/Title/page_001.jpg"
            )
        )
        assertEquals(
            "primary:Downloads",
            DownloadStorage.parentDocumentId("primary:Downloads", "primary:Downloads/AllFun")
        )
        assertNull(DownloadStorage.parentDocumentId("primary:Downloads", "primary:Downloads"))
        // Some providers put a separator in the root id itself; it must not be split.
        assertEquals(
            "root:folder",
            DownloadStorage.parentDocumentId("root:folder", "root:folder/AllFun")
        )
    }
}
