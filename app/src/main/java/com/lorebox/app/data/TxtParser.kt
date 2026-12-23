package com.lorebox.app.data

import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

data class BookChapter(val title: String, val text: String)

/**
 * Decodes plain text books and splits them into readable chapters.
 * Pure JVM code so it can be exercised by local unit tests.
 */
object TxtParser {
    private const val DEFAULT_CHUNK_SIZE = 4500

    private val headingRegex = Regex(
        pattern = """(?im)^[ \t]{0,6}(?:""" +
            """(?:chapter|chap\.?|ch\.?|episode|ep\.?|part|book|volume|vol\.?)\s+(?:\d+|[ivxlcdm]+|one|two|three|four|five|six|seven|eight|nine|ten)(?:\s*[:.\-–—].*)?""" +
            """|(?:prologue|epilogue)(?:\s*[:.\-–—].*)?""" +
            """|第\s*[0-9零一二三四五六七八九十百千万两]+\s*[话話章回卷节節部集篇].*""" +
            """|(?:序章|楔子|尾声|尾聲|後記|后记|番外)(?:\s*[:：].*)?""" +
            """)[ \t]*$"""
    )

    fun decode(bytes: ByteArray): String {
        if (bytes.isEmpty()) return ""
        if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) {
            return String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
        }
        if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
            return String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
        }
        if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
            return String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
        }

        decodeStrict(bytes, Charsets.UTF_8)?.let { return it }
        runCatching { decodeStrict(bytes, Charset.forName("GB18030")) }.getOrNull()?.let { return it }
        return String(bytes, Charset.forName("windows-1252"))
    }

    private fun decodeStrict(bytes: ByteArray, charset: Charset): String? {
        return runCatching {
            val decoder = charset.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
            decoder.decode(ByteBuffer.wrap(bytes)).toString()
        }.getOrNull()
    }

    fun parse(rawText: String, chunkSize: Int = DEFAULT_CHUNK_SIZE): List<BookChapter> {
        val text = rawText.replace("\r\n", "\n").replace('\r', '\n').trimStart('\uFEFF')
        if (text.isBlank()) return emptyList()

        val matches = headingRegex.findAll(text).toList()
        if (matches.isNotEmpty()) {
            val chapters = mutableListOf<BookChapter>()
            val intro = text.substring(0, matches.first().range.first).trim()
            if (intro.isNotBlank()) chapters += BookChapter("Opening", intro)

            matches.forEachIndexed { index, match ->
                val title = match.value.trim().take(90).ifBlank { "Chapter ${chapters.size + 1}" }
                val contentStart = match.range.last + 1
                val contentEnd = if (index + 1 < matches.size) matches[index + 1].range.first else text.length
                val content = text.substring(contentStart, contentEnd).trim()
                if (content.isNotBlank()) chapters += BookChapter(title, content)
            }
            if (chapters.isNotEmpty()) return chapters
        }

        return chunk(text, chunkSize.coerceAtLeast(200))
    }

    private fun chunk(text: String, chunkSize: Int): List<BookChapter> {
        val paragraphs = text.split(Regex("\\n\\s*\\n"))
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        if (paragraphs.isEmpty()) return listOf(BookChapter("Part 1", text.trim()))

        val chapters = mutableListOf<BookChapter>()
        val current = StringBuilder()
        fun flush() {
            if (current.isNotBlank()) {
                chapters += BookChapter("Part ${chapters.size + 1}", current.toString().trim())
                current.clear()
            }
        }
        for (paragraph in paragraphs) {
            if (current.isNotEmpty() && current.length + paragraph.length + 2 > chunkSize) flush()
            if (current.isNotEmpty()) current.append("\n\n")
            current.append(paragraph)
        }
        flush()
        return chapters
    }
}
