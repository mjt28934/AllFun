package com.lorebox.app.data.library

import android.content.Context
import com.lorebox.app.data.BookChapter
import com.lorebox.app.data.ChapterContent
import com.lorebox.app.data.RemotePage
import com.lorebox.app.data.net.Http
import com.lorebox.app.data.source.Source
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

enum class DownloadState { QUEUED, RUNNING, FAILED }

data class DownloadTask(
    val key: String,
    val sourceId: String,
    val seriesId: String,
    val chapterId: String,
    val seriesTitle: String,
    val title: String,
    val total: Int = 0,
    val done: Int = 0,
    val state: DownloadState = DownloadState.QUEUED,
    val message: String = "",
)

/**
 * Offline downloads for comics (page images) and novels (chapter text).
 * Files live under filesDir/downloads/{source}/{series}/{chapter}. Video is streamed
 * only, never downloaded.
 */
class DownloadManager(
    context: Context,
    private val seriesRepo: SeriesLibraryRepository,
    private val sourceLookup: (String) -> Source?,
) {
    private val root = File(context.applicationContext.filesDir, "downloads")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val queue = Mutex()

    private val _tasks = MutableStateFlow<Map<String, DownloadTask>>(emptyMap())
    val tasks: StateFlow<Map<String, DownloadTask>> = _tasks.asStateFlow()

    private fun taskKey(sourceId: String, seriesId: String, chapterId: String) = "$sourceId\u0000$seriesId\u0000$chapterId"

    fun chapterDir(sourceId: String, seriesId: String, chapterId: String): File =
        File(File(File(root, safe(sourceId)), safe(seriesId)), safe(chapterId))

    fun enqueue(sourceId: String, seriesId: String, seriesTitle: String, chapter: ChapterState) {
        val key = taskKey(sourceId, seriesId, chapter.id)
        val existing = _tasks.value[key]
        if (existing != null && existing.state != DownloadState.FAILED) return
        val task = DownloadTask(
            key = key,
            sourceId = sourceId,
            seriesId = seriesId,
            chapterId = chapter.id,
            seriesTitle = seriesTitle,
            title = chapter.title,
            state = DownloadState.QUEUED,
        )
        _tasks.update { it + (key to task) }
        scope.launch {
            queue.withLock { run(task) }
        }
    }

    fun retry(task: DownloadTask) {
        val chapter = seriesRepo.find(task.sourceId, task.seriesId)?.chapter(task.chapterId) ?: return
        enqueue(task.sourceId, task.seriesId, task.seriesTitle, chapter)
    }

    fun dismiss(key: String) {
        _tasks.update { it - key }
    }

    private suspend fun run(initial: DownloadTask) {
        val key = initial.key
        fun current(): DownloadTask = _tasks.value[key] ?: initial
        fun set(transform: (DownloadTask) -> DownloadTask) {
            _tasks.update { map -> val t = map[key] ?: return@update map; map + (key to transform(t)) }
        }
        fun fail(message: String) = set { it.copy(state = DownloadState.FAILED, message = message) }

        set { it.copy(state = DownloadState.RUNNING, message = "") }
        val source = sourceLookup(initial.sourceId)
        if (source == null) {
            fail("This source isn't available anymore. Reinstall its add-on and try again.")
            return
        }
        val dir = chapterDir(initial.sourceId, initial.seriesId, initial.chapterId)
        try {
            when (val content = source.chapter(initial.seriesId, initial.chapterId)) {
                is ChapterContent.Comic -> {
                    dir.mkdirs()
                    set { it.copy(total = content.pages.size) }
                    content.pages.forEachIndexed { index, page ->
                        val file = File(dir, "page_%03d.%s".format(index, imageExt(page.url)))
                        if (!(file.exists() && file.length() > 0L)) {
                            Http.download(page.url, file, page.headers, timeoutMs = 45_000)
                        }
                        set { it.copy(done = index + 1) }
                    }
                    seriesRepo.setChapterDownloaded(initial.sourceId, initial.seriesId, initial.chapterId, true)
                    _tasks.update { it - key }
                }
                is ChapterContent.Novel -> {
                    dir.mkdirs()
                    val json = JSONObject().apply {
                        put("title", current().title)
                        put("chapters", JSONArray().apply {
                            content.chapters.forEach { chapter ->
                                put(JSONObject().apply {
                                    put("title", chapter.title)
                                    put("text", chapter.text)
                                })
                            }
                        })
                    }
                    val temp = File(dir, "chapters.json.tmp")
                    temp.writeText(json.toString(), Charsets.UTF_8)
                    Files.move(temp.toPath(), File(dir, "chapters.json").toPath(), StandardCopyOption.REPLACE_EXISTING)
                    seriesRepo.setChapterDownloaded(initial.sourceId, initial.seriesId, initial.chapterId, true)
                    _tasks.update { it - key }
                }
                is ChapterContent.Film -> fail("Videos aren't downloaded — Lorebox streams them directly.")
            }
        } catch (e: Exception) {
            val message = e.message?.takeIf { it.isNotBlank() } ?: "The download was interrupted. Check your connection and retry."
            fail(message)
        }
    }

    /** Local page files for a downloaded comic chapter, or null when it isn't on disk. */
    fun localComicPages(sourceId: String, seriesId: String, chapterId: String): List<File>? {
        val dir = chapterDir(sourceId, seriesId, chapterId)
        if (!dir.isDirectory) return null
        val files = dir.listFiles { file -> file.isFile && file.name.startsWith("page_") }
            ?.sortedBy { it.name }
            .orEmpty()
        return files.takeIf { it.isNotEmpty() }
    }

    /** Local text of a downloaded novel chapter, or null when it isn't on disk. */
    fun localNovel(sourceId: String, seriesId: String, chapterId: String): List<BookChapter>? {
        val file = File(chapterDir(sourceId, seriesId, chapterId), "chapters.json")
        if (!file.isFile) return null
        return runCatching {
            val root = JSONObject(file.readText(Charsets.UTF_8))
            val array = root.optJSONArray("chapters") ?: JSONArray()
            buildList {
                for (i in 0 until array.length()) {
                    val ch = array.optJSONObject(i) ?: continue
                    add(BookChapter(ch.optString("title", "Chapter ${i + 1}"), ch.optString("text", "")))
                }
            }.takeIf { it.isNotEmpty() }
        }.getOrNull()
    }

    fun deleteChapter(sourceId: String, seriesId: String, chapterId: String) {
        runCatching { chapterDir(sourceId, seriesId, chapterId).deleteRecursively() }
        seriesRepo.setChapterDownloaded(sourceId, seriesId, chapterId, false)
        _tasks.update { it - taskKey(sourceId, seriesId, chapterId) }
    }

    fun deleteSeries(sourceId: String, seriesId: String, chapters: List<ChapterState>) {
        runCatching { File(File(root, safe(sourceId)), safe(seriesId)).deleteRecursively() }
        chapters.filter { it.downloaded }.forEach { seriesRepo.setChapterDownloaded(sourceId, seriesId, it.id, false) }
    }

    private fun safe(value: String): String {
        val cleaned = value.map { if (it.isLetterOrDigit() || it == '.' || it == '_' || it == '-') it else '_' }.joinToString("").take(40)
        return cleaned + "-" + Integer.toHexString(value.hashCode())
    }

    private fun imageExt(url: String): String {
        val ext = url.substringBefore('?').substringBefore('#').substringAfterLast('.', "jpg").lowercase()
        return if (ext in setOf("jpg", "jpeg", "png", "webp", "gif", "avif")) ext else "jpg"
    }
}
