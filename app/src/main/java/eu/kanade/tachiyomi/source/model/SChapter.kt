package eu.kanade.tachiyomi.source.model

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject

@Suppress("UNUSED", "PropertyName")
interface SChapter {

    var url: String

    var name: String

    var chapter_number: Float

    /**
     * Deprecated single scanlator. Kept because extensions built against lib 1.5 still set it.
     */
    var scanlator: String?

    /**
     * Every scanlation group that released this chapter.
     *
     * lib 1.6 extensions fill this instead of [scanlator] when the host exposes it, so the
     * setter must exist or the extension's reflection guard falls back to the joined string.
     */
    var scanlators: List<String>

    /**
     * Optional chapter thumbnail, used by sources that show one per release.
     */
    var thumbnail: Thumbnail?

    var date_upload: Long

    /**
     * Extra metadata associated with the chapter.
     *
     * The JSON object is not visible to users and intended for internal or source-specific
     * purposes. Apps may define their own namespaced keys (e.g., `"mihon.*"`) for sources to populate.
     */
    var memo: JsonObject

    /**
     * A chapter image that is not page 1, e.g. a release cover.
     *
     * The JVM name (`SChapter$Thumbnail`) and the `(String, double)` constructor are part
     * of the lib 1.6 extension surface, so the shape is fixed.
     */
    class Thumbnail(val url: String, val aspectRatio: Double)

    companion object {
        fun create(): SChapter = SChapterImpl()
    }
}

private class SChapterImpl : SChapter {
    override var url: String = ""
    override var name: String = ""
    override var chapter_number: Float = -1f
    override var scanlator: String? = null
    override var scanlators: List<String> = emptyList()
    override var thumbnail: SChapter.Thumbnail? = null
    override var date_upload: Long = 0L
    override var memo: JsonObject = buildJsonObject { }
}
