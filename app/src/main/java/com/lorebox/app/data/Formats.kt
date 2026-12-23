package com.lorebox.app.data

enum class ImportType {
    COMIC_ARCHIVE,
    PDF,
    IMAGE,
    EPUB,
    TEXT,
    VIDEO,
    UNSUPPORTED,
}

data class FormatInfo(
    val extension: String,
    val type: ImportType,
    val formatLabel: String,
)

object Formats {
    val comicArchives = setOf("cbz", "zip")
    val images = setOf("jpg", "jpeg", "png", "webp")
    val videos = setOf("mp4", "m4v", "mkv", "webm", "mov", "ts", "m2ts", "flv")
    val supportedExtensions: Set<String> = comicArchives + images + videos + setOf("pdf", "epub", "txt")

    const val SUPPORTED_SUMMARY = "CBZ · PDF · EPUB · TXT · MP4 · MKV · WebM · JPG/PNG"

    fun extensionOf(fileName: String): String {
        val clean = fileName.substringBefore('?').substringBefore('#').trim()
        val dot = clean.lastIndexOf('.')
        if (dot < 0 || dot == clean.length - 1) return ""
        return clean.substring(dot + 1).lowercase()
    }

    fun classify(fileName: String): FormatInfo {
        val ext = extensionOf(fileName)
        return when {
            ext in comicArchives -> FormatInfo(ext, ImportType.COMIC_ARCHIVE, if (ext == "cbz") "CBZ" else "ZIP")
            ext == "pdf" -> FormatInfo(ext, ImportType.PDF, "PDF")
            ext in images -> FormatInfo(ext, ImportType.IMAGE, ext.uppercase())
            ext == "epub" -> FormatInfo(ext, ImportType.EPUB, "EPUB")
            ext == "txt" -> FormatInfo(ext, ImportType.TEXT, "TXT")
            ext in videos -> FormatInfo(ext, ImportType.VIDEO, ext.uppercase())
            else -> FormatInfo(ext, ImportType.UNSUPPORTED, ext.uppercase())
        }
    }

    fun isSupported(fileName: String): Boolean = classify(fileName).type != ImportType.UNSUPPORTED

    /** A friendly reason + next step for files we can't open yet. */
    fun unsupportedMessage(fileName: String): String {
        val ext = extensionOf(fileName)
        return when (ext) {
            "cbr", "rar" -> "CBR/RAR comics aren't supported yet. Repack the pages as a CBZ and import again."
            "mobi", "azw", "azw3", "kfx" -> "Kindle files aren't supported. Convert the book to EPUB first."
            "avi", "wmv", "mpg", "mpeg", "vob", "rmvb" -> "That video format isn't supported yet. Convert it to MP4 or MKV first."
            "doc", "docx", "rtf", "odt" -> "Documents aren't supported yet. Save the text as TXT or EPUB first."
            "7z", "tar", "gz" -> "That archive type isn't supported. Repack the pages as a CBZ."
            else -> if (ext.isBlank()) "That file has no recognizable extension." else ".$ext files aren't supported yet."
        }
    }

    /** Turns "My_Cool_Manga [v2].cbz" into "My Cool Manga [v2]". */
    fun titleFromFileName(fileName: String): String {
        val base = fileName.substringBeforeLast('.', fileName)
        val cleaned = base
            .replace('_', ' ')
            .replace(Regex("\\s+"), " ")
            .trim()
        return cleaned.ifBlank { "Untitled" }
    }
}
