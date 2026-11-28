package app.allfun.data.epub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class EpubParserTest {
    @Test
    fun extractsSpineAndSkipsZipSlipEntries() {
        val root = Files.createTempDirectory("epub-test").toFile()
        val archive = File(root, "book.epub")
        val output = File(root, "extracted")
        ZipOutputStream(archive.outputStream()).use { zip ->
            zipEntry(zip, "META-INF/container.xml", """
                <container><rootfiles><rootfile full-path="OPS/book.opf"/></rootfiles></container>
            """.trimIndent())
            zipEntry(zip, "OPS/book.opf", """
                <package><metadata><title>Test Book</title><creator>A. Reader</creator></metadata>
                <manifest><item id="chapter" href="chapter.xhtml" media-type="application/xhtml+xml"/></manifest>
                <spine><itemref idref="chapter"/></spine></package>
            """.trimIndent())
            zipEntry(zip, "OPS/chapter.xhtml", "<html><body><p>Chapter text</p></body></html>")
            zipEntry(zip, "../../escape.txt", "outside")
        }

        try {
            val parsed = EpubParser.extract(archive, output)
            assertEquals("Test Book", parsed.title)
            assertEquals("A. Reader", parsed.author)
            assertEquals(1, parsed.chapters.size)
            assertTrue(File(output, parsed.chapters.single().href).isFile)
            assertFalse(File(root, "escape.txt").exists())
        } finally {
            root.deleteRecursively()
        }
    }

    private fun zipEntry(zip: ZipOutputStream, name: String, content: String) {
        zip.putNextEntry(ZipEntry(name))
        zip.write(content.toByteArray(Charsets.UTF_8))
        zip.closeEntry()
    }
}
