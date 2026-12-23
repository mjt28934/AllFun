package com.lorebox.app.data

import android.content.Context
import android.net.Uri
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
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

data class ImportProgress(
    val isImporting: Boolean = false,
    val total: Int = 0,
    val completed: Int = 0,
    val currentLabel: String = "",
    val failures: List<String> = emptyList(),
)

data class ImportSummary(
    val added: Int,
    val failures: List<String>,
)

/**
 * Single source of truth for the library. State lives in memory and is mirrored
 * to filesDir/library.json after every change; media files live under filesDir/items.
 */
class LibraryRepository(context: Context) {
    private val appContext = context.applicationContext
    private val importManager = ImportManager(appContext)
    private val libraryFile = File(appContext.filesDir, "library.json")
    private val persistScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val persistMutex = Mutex()
    private val importMutex = Mutex()

    private val _items = MutableStateFlow<List<LibraryItem>>(emptyList())
    val items: StateFlow<List<LibraryItem>> = _items.asStateFlow()

    private val _importProgress = MutableStateFlow(ImportProgress())
    val importProgress: StateFlow<ImportProgress> = _importProgress.asStateFlow()

    init {
        loadFromDisk()
    }

    fun find(id: String?): LibraryItem? = _items.value.firstOrNull { it.id == id }

    private fun loadFromDisk() {
        if (!libraryFile.exists()) return
        val loaded = runCatching {
            val root = JSONObject(libraryFile.readText(Charsets.UTF_8))
            val array = root.optJSONArray("items") ?: JSONArray()
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    runCatching { add(LibraryItem.fromJson(obj)) }
                }
            }
        }.getOrNull()
        if (loaded != null) {
            _items.value = loaded.sortedByDescending { it.addedAt }
        } else {
            // Never silently overwrite a library file that failed to parse.
            val stamp = System.currentTimeMillis()
            runCatching { libraryFile.copyTo(File(appContext.filesDir, "library.corrupt.$stamp.json"), overwrite = true) }
        }
    }

    private fun sorted(items: List<LibraryItem>): List<LibraryItem> = items.sortedByDescending { it.addedAt }

    suspend fun importUris(uris: List<Uri>): ImportSummary = withContext(Dispatchers.IO) {
        if (uris.isEmpty()) return@withContext ImportSummary(0, emptyList())
        importMutex.withLock {
            _importProgress.value = ImportProgress(
                isImporting = true,
                total = uris.size,
                completed = 0,
                currentLabel = "Preparing your files…",
            )
            var added = 0
            val failures = mutableListOf<String>()
            try {
                uris.forEachIndexed { index, uri ->
                    _importProgress.update {
                        it.copy(completed = index, currentLabel = "Reading file ${index + 1} of ${uris.size}…")
                    }
                    try {
                        val item = importManager.importUri(uri)
                        _items.update { sorted(it + item) }
                        added++
                        persistSnapshotNow(_items.value)
                    } catch (e: ImportException) {
                        failures += e.message ?: "One file couldn't be imported."
                    } catch (e: Exception) {
                        failures += "One file couldn't be imported because it couldn't be read."
                    }
                    _importProgress.update {
                        it.copy(completed = index + 1, failures = failures.toList())
                    }
                }
            } finally {
                _importProgress.value = ImportProgress(isImporting = false)
            }
            ImportSummary(added, failures)
        }
    }

    /** Records that the item was opened without disturbing existing progress. */
    fun markOpened(id: String) {
        val now = System.currentTimeMillis()
        _items.update { list ->
            list.map { if (it.id == id) it.copy(lastOpenedAt = now) else it }
        }
        schedulePersist()
    }

    /**
     * Saves reading/watching progress. Once finished, an item stays finished
     * until the user explicitly marks it as not finished from its action sheet.
     */
    fun updateProgress(
        id: String,
        progress: Float,
        label: String,
        completed: Boolean = false,
    ) {
        val clamped = progress.coerceIn(0f, 1f)
        val now = System.currentTimeMillis()
        _items.update { list ->
            list.map { item ->
                if (item.id != id) item
                else item.copy(
                    progress = clamped,
                    progressLabel = label,
                    completed = item.completed || completed,
                    lastOpenedAt = if (item.lastOpenedAt == 0L) now else item.lastOpenedAt,
                )
            }
        }
        schedulePersist()
    }

    fun setCompleted(id: String, completed: Boolean) {
        _items.update { list ->
            list.map { item ->
                if (item.id != id) item
                else if (completed) item.copy(progress = 1f, progressLabel = "Finished", completed = true)
                else item.copy(progress = 0f, progressLabel = "", completed = false)
            }
        }
        schedulePersist()
    }

    fun remove(id: String) {
        val target = find(id) ?: return
        _items.update { list -> list.filterNot { it.id == id } }
        schedulePersist()
        persistScope.launch {
            deleteItemFiles(target)
        }
    }

    private fun deleteItemFiles(item: LibraryItem) {
        runCatching {
            val payload = File(appContext.filesDir, item.payload)
            if (payload.isDirectory) payload.deleteRecursively() else payload.delete()
        }
        runCatching { File(appContext.filesDir, item.coverRelativePath).delete() }
        runCatching { File(File(appContext.cacheDir, "pdf"), item.id).deleteRecursively() }
    }

    private fun schedulePersist() {
        persistScope.launch {
            persistMutex.withLock { persistSnapshotNow(_items.value) }
        }
    }

    private fun persistSnapshotNow(snapshot: List<LibraryItem>) {
        runCatching {
            val root = JSONObject().apply {
                put("version", 1)
                put("items", JSONArray().apply { snapshot.forEach { put(it.toJson()) } })
            }
            val temp = File(appContext.filesDir, "library.json.tmp")
            temp.writeText(root.toString(), Charsets.UTF_8)
            Files.move(
                temp.toPath(),
                libraryFile.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
            )
        }
    }
}
