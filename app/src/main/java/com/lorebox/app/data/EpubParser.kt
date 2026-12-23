package com.lorebox.app.data

import org.w3c.dom.Document
import org.w3c.dom.Element
import org.w3c.dom.NodeList
import java.io.ByteArrayInputStream
import java.io.File
import java.net.URLDecoder
import java.util.zip.ZipFile
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Minimal EPUB 2/3 text extractor: reads the OPF spine, converts each XHTML
 * document into paragraphs, and writes nothing itself. Images and styling are
 * intentionally ignored so the reader can focus on clean, reflowable text.
 */
object EpubParser {
    data class ParsedBook(
        val title: String,
        val creator: String,
        val chapters: List<BookChapter>,
    )

    private data class ManifestItem(
        val id: String,
        val href: String,
        val mediaType: String,
        val properties: String,
    )

    fun parse(file: File, fallbackTitle: String): ParsedBook {
        try {
            ZipFile(file).use { zip ->
                val containerXml = readEntryBytes(zip, "META-INF/container.xml")
                    ?.let { String(it, Charsets.UTF_8) }
                    ?: throw ImportException("This EPUB is missing its container file, so it may be damaged.")
                val container = parseXml(containerXml.toByteArray(Charsets.UTF_8))
                val rootfile = elementsByLocalName(container, "rootfile").firstOrNull()
                    ?: throw ImportException("This EPUB doesn't contain a package document.")
                val opfPath = rootfile.getAttribute("full-path").trim().trimStart('/')
                if (opfPath.isBlank()) throw ImportException("This EPUB's package path is invalid.")

                val opfBytes = readEntryBytes(zip, opfPath)
                    ?: throw ImportException("This EPUB is missing its package document.")
                val opf = parseXml(opfBytes)
                val baseDir = opfPath.substringBeforeLast('/', "")

                val manifest = mutableMapOf<String, ManifestItem>()
                for (item in elementsByLocalName(opf, "item")) {
                    val id = item.getAttribute("id")
                    val href = item.getAttribute("href")
                    if (id.isNotBlank() && href.isNotBlank()) {
                        manifest[id] = ManifestItem(
                            id = id,
                            href = href,
                            mediaType = item.getAttribute("media-type").lowercase(),
                            properties = item.getAttribute("properties").lowercase(),
                        )
                    }
                }

                val chapters = mutableListOf<BookChapter>()
                for (itemRef in elementsByLocalName(opf, "itemref")) {
                    if (itemRef.getAttribute("linear").equals("no", ignoreCase = true)) continue
                    val item = manifest[itemRef.getAttribute("idref")] ?: continue
                    if ("nav" in item.properties.split(' ')) continue
                    val isHtml = item.mediaType.contains("html") || item.mediaType.contains("xml") ||
                        item.href.substringBefore('#').substringBefore('?').lowercase()
                            .let { it.endsWith(".xhtml") || it.endsWith(".html") || it.endsWith(".htm") }
                    if (!isHtml) continue

                    val path = resolvePath(baseDir, item.href)
                    val bytes = readEntryBytes(zip, path) ?: readEntryBytes(zip, baseDir + "/" + item.href.trimStart('/'))
                    if (bytes == null) continue
                    val html = decodeHtml(bytes)
                    val paragraphs = HtmlText.toParagraphs(html)
                    if (paragraphs.isEmpty()) continue
                    val title = HtmlText.firstHeading(html)
                        ?: "Chapter ${chapters.size + 1}"
                    chapters += BookChapter(title, paragraphs.joinToString("\n\n"))
                }

                if (chapters.isEmpty()) {
                    throw ImportException("No readable chapters were found in this EPUB. It may use scripts or DRM that Lorebox can't open.")
                }

                val title = elementsByLocalName(opf, "title").firstOrNull()?.textContent?.trim().orEmpty()
                    .ifBlank { fallbackTitle }
                    .replace(Regex("\\s+"), " ")
                val creator = elementsByLocalName(opf, "creator").firstOrNull()?.textContent
                    ?.replace(Regex("\\s+"), " ")?.trim().orEmpty()

                return ParsedBook(title, creator, chapters)
            }
        } catch (e: ImportException) {
            throw e
        } catch (e: Exception) {
            throw ImportException("Couldn't open this EPUB. It may be damaged or use DRM protection.")
        }
    }

    private fun decodeHtml(bytes: ByteArray): String {
        if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) {
            return String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
        }
        return String(bytes, Charsets.UTF_8)
    }

    private fun readEntryBytes(zip: ZipFile, path: String): ByteArray? {
        val entry = zip.getEntry(path) ?: return null
        if (entry.isDirectory) return null
        return zip.getInputStream(entry).use { it.readBytes() }
    }

    private fun parseXml(bytes: ByteArray): Document {
        val factory = DocumentBuilderFactory.newInstance()
        factory.isNamespaceAware = true
        runCatching { factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
        runCatching { factory.setFeature("http://xml.org/sax/features/external-general-entities", false) }
        runCatching { factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
        runCatching { factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false) }
        runCatching { factory.isXIncludeAware = false }
        runCatching { factory.isExpandEntityReferences = false }
        return factory.newDocumentBuilder().parse(ByteArrayInputStream(bytes))
    }

    private fun elementsByLocalName(doc: Document, localName: String): List<Element> {
        var nodes: NodeList = doc.getElementsByTagNameNS("*", localName)
        if (nodes.length == 0) nodes = doc.getElementsByTagName(localName)
        val result = ArrayList<Element>(nodes.length)
        for (i in 0 until nodes.length) {
            (nodes.item(i) as? Element)?.let { result += it }
        }
        return result
    }

    /** Resolves an OPF-relative href into a ZIP entry path, collapsing "." and "..". */
    fun resolvePath(baseDir: String, href: String): String {
        val raw = href.substringBefore('#').substringBefore('?').replace('\\', '/')
        val decoded = runCatching {
            URLDecoder.decode(raw.replace("+", "%2B"), "UTF-8")
        }.getOrDefault(raw)
        val combined = when {
            decoded.startsWith("/") -> decoded.trimStart('/')
            baseDir.isBlank() -> decoded
            else -> "$baseDir/$decoded"
        }
        val parts = ArrayDeque<String>()
        for (segment in combined.split('/')) {
            when (segment) {
                "", "." -> Unit
                ".." -> if (parts.isNotEmpty()) parts.removeLast()
                else -> parts.addLast(segment)
            }
        }
        return parts.joinToString("/")
    }
}
