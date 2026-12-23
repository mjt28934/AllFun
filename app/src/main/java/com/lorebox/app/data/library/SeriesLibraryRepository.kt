package com.lorebox.app.data.library

import android.content.Context
import com.lorebox.app.data.ChapterSummary
import com.lorebox.app.data.SeriesDetail
import com.lorebox.app.data.SourceKind
import com.lorebox.app.data.seriesKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

data class ChapterState(
    val id: String,
    val title: String,
    val number: String = "",
    val group: String = "",
    val pages: Int = 0,
    val durationSec: Long = 0L,
    val publishedAt: Long = 0L,
    val read: Boolean = false,
    val started: Boolean = false,
    /** Progress inside this chapter, 0..1. */
    val progress: Float = 0f,
    val lastReadAt: Long = 0L,
    val downloaded: Boolean = false,
) {
    val hasStarted: Boolean get() = started || read || progress > 0f || lastReadAt > 0L

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("title", title)
        put("number", number)
        put("group", group)
        put("pages", pages)
        put("durationSec", durationSec)
        put("publishedAt", publishedAt)
        put("read", read)
        put("started", started)
        put("progress", progress.toDouble())
        put("lastReadAt", lastReadAt)
        put("downloaded", downloaded)
    }

    companion object {
        fun fromJson(obj: JSONObject) = ChapterState(
            id = obj.optString("id"),
            title = obj.optString("title"),
            number = obj.optString("number", ""),
            group = obj.optString("group", ""),
            pages = obj.optInt("pages", 0),
            durationSec = obj.optLong("durationSec", 0L),
            publishedAt = obj.optLong("publishedAt", 0L),
            read = obj.optBoolean("read", false),
            started = obj.optBoolean("started", false),
            progress = obj.optDouble("progress", 0.0).toFloat().coerceIn(0f, 1f),
            lastReadAt = obj.optLong("lastReadAt", 0L),
            downloaded = obj.optBoolean("downloaded", false),
        )

        fun fromSummary(summary: ChapterSummary): ChapterState = ChapterState(
            id = summary.id,
            title = summary.title,
            number = summary.number,
            group = summary.group,
            pages = summary.pages,
            durationSec = summary.durationSec,
            publishedAt = summary.publishedAt,
        )
    }
}

data class SeriesEntry(
    val sourceId: String,
    val seriesId: String,
    val kind: SourceKind,
    val title: String,
    val coverUrl: String? = null,
    val author: String = "",
    val description: String = "",
    val status: String = "",
    val year: String = "",
    val genres: List<String> = emptyList(),
    val followed: Boolean = false,
    val addedAt: Long = 0L,
    val lastReadAt: Long = 0L,
    val chapters: List<ChapterState> = emptyList(),
) {
    val key: String get() = seriesKey(sourceId, seriesId)

    val totalCount: Int get() = chapters.size
    val readCount: Int get() = chapters.count { it.read }
    val unreadCount: Int get() = chapters.count { !it.read }
    val hasStarted: Boolean get() = chapters.any { it.hasStarted }

    /** Share of chapters marked read, 0..1. */
    val progress: Float get() = if (chapters.isEmpty()) 0f else readCount.toFloat() / chapters.size

    val lastChapter: ChapterState? get() = chapters.filter { it.lastReadAt > 0L }.maxByOrNull { it.lastReadAt }

    /** The chapter "Continue" should open: the first unread chapter after the last read one. */
    val nextChapter: ChapterState?
        get() {
            if (chapters.isEmpty()) return null
            val lastRead = chapters.indexOfLast { it.read }
            if (lastRead >= 0) {
                for (i in lastRead + 1 until chapters.size) if (!chapters[i].read) return chapters[i]
            }
            return chapters.firstOrNull { !it.read }
        }

    /**
     * The chapter "Continue" should open: a chapter the user is part-way through first,
     * otherwise the next unread chapter. Null once everything is read.
     */
    val resumeChapter: ChapterState?
        get() = lastChapter?.takeIf { it.hasStarted && !it.read } ?: nextChapter

    /** Most recent chapter release time, used to order the Updates shelf. */
    val latestChapterAt: Long get() = chapters.maxOfOrNull { it.publishedAt } ?: 0L

    fun chapter(id: String?): ChapterState? = chapters.firstOrNull { it.id == id }

    fun toJson(): JSONObject = JSONObject().apply {
        put("sourceId", sourceId)
        put("seriesId", seriesId)
        put("kind", kind.key)
        put("title", title)
        put("coverUrl", coverUrl ?: "")
        put("author", author)
        put("description", description)
        put("status", status)
        put("year", year)
        put("genres", JSONArray().apply { genres.forEach { put(it) } })
        put("followed", followed)
        put("addedAt", addedAt)
        put("lastReadAt", lastReadAt)
        put("chapters", JSONArray().apply { chapters.forEach { put(it.toJson()) } })
    }

    companion object {
        fun fromJson(obj: JSONObject): SeriesEntry = SeriesEntry(
            sourceId = obj.optString("sourceId"),
            seriesId = obj.optString("seriesId"),
            kind = SourceKind.fromKey(obj.optString("kind")),
            title = obj.optString("title"),
            coverUrl = obj.optString("coverUrl", "").takeIf { it.isNotBlank() },
            author = obj.optString("author", ""),
            description = obj.optString("description", ""),
            status = obj.optString("status", ""),
            year = obj.optString("year", ""),
            genres = obj.optJSONArray("genres")?.let { array -> (0 until array.length()).map { array.optString(it) } }.orEmpty(),
            followed = obj.optBoolean("followed", false),
            addedAt = obj.optLong("addedAt", 0L),
            lastReadAt = obj.optLong("lastReadAt", 0L),
            chapters = obj.optJSONArray("chapters")?.let { array ->
                buildList { for (i in 0 until array.length()) array.optJSONObject(i)?.let { add(ChapterState.fromJson(it)) } }
            }.orEmpty(),
        )
    }
}

/**
 * Tracks every series the user follows, has started, or downloaded: followed series,
 * per-chapter read state and progress, reading/watching history and downloaded flags.
 * Persisted to filesDir/series_library.json. Download files themselves are managed by
 * DownloadManager.
 */
class SeriesLibraryRepository(context: Context) {
    private val appContext = context.applicationContext
    private val file = File(appContext.filesDir, "series_library.json")
    private val persistScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val persistMutex = Mutex()

    private val _entries = MutableStateFlow<List<SeriesEntry>>(emptyList())
    val entries: StateFlow<List<SeriesEntry>> = _entries.asStateFlow()

    init {
        load()
    }

    fun find(sourceId: String?, seriesId: String?): SeriesEntry? {
        if (sourceId == null || seriesId == null) return null
        val key = seriesKey(sourceId, seriesId)
        return _entries.value.firstOrNull { it.key == key }
    }

    fun isFollowing(sourceId: String, seriesId: String): Boolean = find(sourceId, seriesId)?.followed == true

    private fun load() {
        if (!file.exists()) return
        val loaded = runCatching {
            val root = JSONObject(file.readText(Charsets.UTF_8))
            val array = root.optJSONArray("entries") ?: JSONArray()
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    runCatching { add(SeriesEntry.fromJson(obj)) }
                }
            }
        }.getOrNull()
        if (loaded != null) {
            _entries.value = loaded
        } else {
            runCatching { file.copyTo(File(appContext.filesDir, "series_library.corrupt.${System.currentTimeMillis()}.json"), overwrite = true) }
        }
    }

    private fun mutate(transform: (List<SeriesEntry>) -> List<SeriesEntry>) {
        _entries.value = transform(_entries.value)
        val snapshot = _entries.value
        persistScope.launch { persistMutex.withLock { persistNow(snapshot) } }
    }

    private fun persistNow(snapshot: List<SeriesEntry>) {
        runCatching {
            val root = JSONObject().apply {
                put("version", 1)
                put("entries", JSONArray().apply { snapshot.forEach { put(it.toJson()) } })
            }
            val temp = File(appContext.filesDir, "series_library.json.tmp")
            temp.writeText(root.toString(), Charsets.UTF_8)
            Files.move(temp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    }

    /** Merges fresh detail into the stored entry (preserving read state), creating it if needed. */
    private fun merge(entry: SeriesEntry?, detail: SeriesDetail): SeriesEntry {
        val summary = detail.summary
        val existing = entry?.chapters.orEmpty().associateBy { it.id }
        val chapters = detail.chapters.map { summaryChapter ->
            val old = existing[summaryChapter.id]
            if (old != null) {
                old.copy(
                    title = summaryChapter.title,
                    number = summaryChapter.number,
                    group = summaryChapter.group,
                    pages = summaryChapter.pages,
                    durationSec = summaryChapter.durationSec,
                    publishedAt = summaryChapter.publishedAt,
                )
            } else {
                ChapterState.fromSummary(summaryChapter)
            }
        }
        return (entry ?: SeriesEntry(
            sourceId = summary.sourceId,
            seriesId = summary.id,
            kind = summary.kind,
            title = summary.title,
            addedAt = System.currentTimeMillis(),
        )).copy(
            title = summary.title,
            coverUrl = summary.coverUrl?.takeIf { it.isNotBlank() } ?: entry?.coverUrl,
            author = detail.author.ifBlank { summary.author },
            description = detail.description.ifBlank { summary.description },
            status = detail.status,
            year = detail.year,
            genres = detail.genres,
            chapters = chapters,
        )
    }

    private fun upsert(entry: SeriesEntry): List<SeriesEntry> {
        val others = _entries.value.filterNot { it.key == entry.key }
        return listOf(entry) + others
    }

    /** Stores fresh series details without changing follow state. */
    fun cacheDetail(detail: SeriesDetail) {
        mutate { list ->
            val key = seriesKey(detail.summary.sourceId, detail.summary.id)
            val entry = merge(list.firstOrNull { it.key == key }, detail)
            upsert(entry)
        }
    }

    /**
     * Adds or removes a series from "Following". Unfollowing keeps the entry while it has
     * reading history or downloads; an untouched entry is dropped.
     */
    fun toggleFollow(detail: SeriesDetail): Boolean {
        val key = seriesKey(detail.summary.sourceId, detail.summary.id)
        val existing = _entries.value.firstOrNull { it.key == key }
        val following = existing?.followed == true
        if (following) {
            val keep = existing != null && (existing.hasStarted || existing.chapters.any { it.downloaded })
            mutate { list ->
                if (keep && existing != null) upsert(existing.copy(followed = false)) else list.filterNot { it.key == key }
            }
            return false
        }
        mutate { list ->
            val entry = merge(list.firstOrNull { it.key == key }, detail).copy(followed = true)
            upsert(entry)
        }
        return true
    }

    private fun updateChapter(
        sourceId: String,
        seriesId: String,
        chapterId: String,
        change: (SeriesEntry, ChapterState) -> Pair<SeriesEntry, ChapterState>,
    ) {
        val key = seriesKey(sourceId, seriesId)
        mutate { list ->
            val entry = list.firstOrNull { it.key == key } ?: return@mutate list
            val chapter = entry.chapter(chapterId) ?: return@mutate list
            val (newEntry, newChapter) = change(entry, chapter)
            upsert(
                newEntry.copy(chapters = newEntry.chapters.map { if (it.id == chapterId) newChapter else it }),
            )
        }
    }

    fun markChapterOpened(sourceId: String, seriesId: String, chapterId: String) {
        val now = System.currentTimeMillis()
        val key = seriesKey(sourceId, seriesId)
        mutate { list ->
            val entry = list.firstOrNull { it.key == key } ?: return@mutate list
            upsert(
                entry.copy(
                    lastReadAt = now,
                    chapters = entry.chapters.map { if (it.id == chapterId) it.copy(started = true, lastReadAt = now) else it },
                ),
            )
        }
    }

    /**
     * Saves progress inside a chapter. [finished] marks the chapter as read (e.g. the
     * reader reached the last page or the end of the text).
     */
    fun updateChapterProgress(
        sourceId: String,
        seriesId: String,
        chapterId: String,
        fraction: Float,
        finished: Boolean = false,
    ) {
        val now = System.currentTimeMillis()
        val clamped = if (finished) 1f else fraction.coerceIn(0f, 1f)
        val key = seriesKey(sourceId, seriesId)
        mutate { list ->
            val entry = list.firstOrNull { it.key == key } ?: return@mutate list
            upsert(
                entry.copy(
                    lastReadAt = now,
                    chapters = entry.chapters.map { ch ->
                        if (ch.id != chapterId) ch
                        else ch.copy(
                            started = true,
                            progress = maxOf(ch.progress, clamped),
                            read = ch.read || finished,
                            lastReadAt = now,
                        )
                    },
                ),
            )
        }
    }

    fun setChapterRead(sourceId: String, seriesId: String, chapterId: String, read: Boolean) {
        updateChapter(sourceId, seriesId, chapterId) { entry, chapter ->
            entry to chapter.copy(
                read = read,
                started = if (read) true else chapter.started,
                progress = if (read) 1f else if (chapter.progress >= 1f) 0f else chapter.progress,
            )
        }
    }

    fun setChapterDownloaded(sourceId: String, seriesId: String, chapterId: String, downloaded: Boolean) {
        updateChapter(sourceId, seriesId, chapterId) { entry, chapter ->
            entry to chapter.copy(downloaded = downloaded)
        }
    }

    fun markAllRead(sourceId: String, seriesId: String) {
        val key = seriesKey(sourceId, seriesId)
        mutate { list ->
            list.map { entry ->
                if (entry.key != key) entry
                else entry.copy(chapters = entry.chapters.map { it.copy(read = true, started = true) })
            }
        }
    }

    fun removeEntry(key: String) {
        mutate { list -> list.filterNot { it.key == key } }
    }

    fun entriesOfKind(kind: SourceKind): List<SeriesEntry> = _entries.value.filter { it.kind == kind }
}
