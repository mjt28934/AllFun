package app.allfun.data.importer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class BookPathsTest {

    @get:Rule
    val temp = TemporaryFolder()

    private fun book(): Pair<File, File> {
        val books = temp.newFolder("books")
        val root = File(books, "media-1").apply { mkdirs() }
        File(root, "chapter1.xhtml").writeText("<html/>")
        File(root, "images").mkdirs()
        File(root, "images/page.png").writeBytes(byteArrayOf(1, 2, 3))
        return books to root
    }

    @Test
    fun acceptsIdsThatCannotEscapeTheBooksRoot() {
        assertTrue(BookPaths.isSafeMediaId("local-novel-abc_123"))
        assertFalse(BookPaths.isSafeMediaId(".."))
        assertFalse(BookPaths.isSafeMediaId("."))
        assertFalse(BookPaths.isSafeMediaId("../other"))
        assertFalse(BookPaths.isSafeMediaId("a/b"))
        assertFalse(BookPaths.isSafeMediaId("a\\b"))
        assertFalse(BookPaths.isSafeMediaId(""))
    }

    @Test
    fun bookDirectoryMustBeADirectChildOfTheBooksRoot() {
        val books = temp.newFolder("books")
        val dir = BookPaths.bookDir(books, "media-1")
        assertEquals(File(books, "media-1").canonicalFile, dir)
    }

    @Test
    fun traversalAndAbsolutePathsAreRejected() {
        val (_, root) = book()
        assertNull(BookPaths.resolve(root, "../secret.txt"))
        assertNull(BookPaths.resolve(root, "images/../../secret.txt"))
        assertNull(BookPaths.resolve(root, "/etc/passwd"))
        assertNull(BookPaths.resolve(root, "..\\secret.txt"))
        assertNull(BookPaths.resolve(root, "images\u0000/page.png"))
    }

    @Test
    fun ordinaryResourcesResolve() {
        val (_, root) = book()
        assertNotNull(BookPaths.resolve(root, "chapter1.xhtml"))
        assertNotNull(BookPaths.resolve(root, "images/page.png"))
        assertNull(BookPaths.resolve(root, "missing.xhtml"))
    }

    @Test
    fun symlinkPointingOutsideTheBookIsRejected() {
        val (_, root) = book()
        val secret = File(temp.root, "secret.txt").apply { writeText("private") }
        val link = File(root, "leak.txt")
        val created = runCatching { java.nio.file.Files.createSymbolicLink(link.toPath(), secret.toPath()) }
        if (created.isFailure) return // Filesystem without symlink support; nothing to assert.
        assertNull(BookPaths.resolve(root, "leak.txt"))
    }
}
