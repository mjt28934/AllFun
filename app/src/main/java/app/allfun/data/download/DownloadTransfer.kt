package app.allfun.data.download

import android.net.Uri
import android.util.Log
import app.allfun.data.model.StreamInfo
import app.allfun.data.net.Http
import app.allfun.data.net.ImageHeaders
import app.allfun.data.net.PageHeaders
import app.allfun.data.torrent.TorrentDownloadEngine
import eu.kanade.tachiyomi.HostServices
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import okhttp3.Response
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Moves bytes: pages, films, subtitles and torrent files.
 *
 * This is Komikku's `Downloader` minus the queue. It knows how to fetch one page with a
 * fair share of the connection pool, how to copy a response into a file while reporting
 * progress, and how to retry a flaky host. It knows nothing about `DownloadEntity`, queue
 * order or run tokens, which is what lets the transfer rules be tested and reasoned about
 * without a database or a running queue.
 *
 * Progress reporting is a callback rather than a database write: the queue decides what a
 * percentage means for a row, and this only reports what it has.
 */
internal class DownloadTransfer(
    private val http: Http,
    private val storage: DownloadStorage,
    private val torrentDownloads: TorrentDownloadEngine
) {

    /**
     * The shared client only allows five in-flight requests per host, which is fine for
     * feeds but turns page fan-out into a queue. Pages are small and go to one image host,
     * so they get their own dispatcher. Everything else (interceptors, timeouts, connection
     * pool) is inherited from the shared client.
     */
    private val pageClient = http.client.newBuilder()
        .dispatcher(
            Dispatcher().apply {
                maxRequests = MAX_PARALLEL_PAGE_FETCHES * 2
                maxRequestsPerHost = MAX_PARALLEL_PAGE_FETCHES
            }
        )
        .build()

    /** Bounded page fan-out: one chapter uses several connections, the queue stays polite. */
    private val pagePermits = Semaphore(MAX_PARALLEL_PAGE_FETCHES)

    /** A chapter's own share of the pool, so four chapters make progress together. */
    fun chapterPermits(): Semaphore = Semaphore(MAX_PARALLEL_PAGES_PER_CHAPTER)

    /** Pages written by [pages], and the bytes they total. */
    class PagesResult(val uris: List<Uri>, val bytes: Long)

    /**
     * Downloads every page of a chapter into [directory], returning the URIs in page order.
     *
     * Pages are fetched in a bounded sliding window rather than all at once. Starting every
     * page of a 200-page chapter only puts the surplus on the permit queue, and a big
     * chapter then holds every byte in memory while the last pages wait.
     *
     * @param alreadySaved a listing of the directory, so a resumed chapter only fetches the
     *   pages it is missing instead of asking the storage provider about each one first.
     * @param onProgress called as pages complete, with a 0..100 value and a running byte count.
     */
    suspend fun pages(
        urls: List<String>,
        directory: Uri,
        alreadySaved: Map<String, Sibling>,
        permits: Semaphore,
        headers: Map<String, Map<String, String>> = emptyMap(),
        client: OkHttpClient? = null,
        onProgress: suspend (percent: Int, finished: Int, bytes: Long) -> Unit
    ): PagesResult {
        val uris = arrayOfNulls<Uri>(urls.size)
        val done = AtomicInteger(0)
        val bytes = AtomicLong(0L)
        val publishEvery = (urls.size / 20).coerceAtLeast(1)
        // Workers finish out of order. Serialising the callback and refusing an older
        // "finished" count keeps the stored percentage from jumping backwards.
        val progressLock = Mutex()
        var lastReported = 0
        // One failure does not cancel its siblings any more: the pages that did arrive are
        // written and reusable, so the chapter is only failed after a second pass over the
        // pages that did not. Keyed by page index, which exactly one worker owns at a time.
        val failures = ConcurrentHashMap<Int, Throwable>()

        suspend fun fetchPageAt(index: Int) {
            val url = urls[index]
            val name = DownloadLayout.pageName(index, url)
            // Reuse a page already written by an interrupted run; only fetch missing.
            val existing = alreadySaved[name]?.takeIf { it.size > 0L }
            val pageBytes = if (existing == null) {
                val mime = if (name.endsWith(".png", true)) "image/png" else "image/jpeg"
                val data = fetchBytes(url, headers[url].orEmpty(), client, permits)
                val written = storage.writeStaged(directory, name, mime, data)
                    ?: throw IOException("Page ${index + 1} could not be saved.")
                uris[index] = written
                data.size.toLong()
            } else {
                uris[index] = storage.parse(existing.url)
                existing.size
            }
            val finished = done.incrementAndGet()
            val total = bytes.addAndGet(pageBytes)
            if (finished == urls.size || finished % publishEvery == 0) {
                progressLock.withLock {
                    if (finished > lastReported) {
                        lastReported = finished
                        onProgress((finished * 100) / urls.size, finished, total)
                    }
                }
            }
        }

        suspend fun runPass(pending: List<Int>) {
            if (pending.isEmpty()) return
            coroutineScope {
                val window = minOf(MAX_PARALLEL_PAGES_PER_CHAPTER * 2, pending.size)
                // Workers share one cursor, so it must be safe across threads: each page in
                // the pass is claimed exactly once even when the IO dispatcher runs them in
                // parallel.
                val cursor = AtomicInteger(0)
                List(window) {
                    async {
                        while (true) {
                            val position = cursor.getAndIncrement()
                            if (position >= pending.size) break
                            val index = pending[position]
                            try {
                                fetchPageAt(index)
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (error: Exception) {
                                // A failed page is recorded, not thrown: its siblings keep
                                // going and the pass below only revisits what is missing.
                                // An Error (out of memory) still propagates and ends the
                                // chapter rather than limping on with less headroom.
                                failures[index] = error
                            }
                        }
                    }
                }.awaitAll()
            }
        }

        runPass(urls.indices.toList())
        // A slow or flaky host often fails one page of a chapter and answers the same
        // request a moment later. Retrying only the pages that are still missing costs one
        // request per failed page and turns "chapter failed" into "chapter took longer".
        // A page the host refused (404, 403) is not asked again.
        val missing = urls.indices.filter { uris[it] == null }
        runPass(
            missing.filter { index ->
                DownloadRetry.shouldRetryAfterChapter(failures[index])
            }
        )
        val ordered = uris.mapIndexed { index, uri ->
            uri ?: throw failures[index] ?: IOException("Page ${index + 1} did not download.")
        }
        return PagesResult(ordered, bytes.get())
    }

    /**
     * Fetches one page through OkHttp's asynchronous queue, so cancelling the coroutine
     * also aborts the socket instead of waiting for the body to finish.
     *
     * The chapter permit is taken first and the global permit second: a chapter that has
     * already used its own share cannot hold a global slot while it waits, which is what
     * kept the fair share of four chapters actually fair. Each permit is held per attempt,
     * not across the retry backoff, so a slow host cannot park the pool.
     */
    private suspend fun fetchBytes(
        url: String,
        pageHeaders: Map<String, String>,
        client: OkHttpClient?,
        chapterPermits: Semaphore
    ): ByteArray =
        retryTransfer {
            chapterPermits.withPermit {
                pagePermits.withPermit { fetchPageOnce(url, pageHeaders, client) }
            }
        }

    /**
     * One page request.
     *
     * The page's own headers (the extension's `imageRequest`) go on top of the host-wide
     * ones the image loader already knows, because that is the request the site expects.
     * [client] is the source's own client when it has one: it carries the cookie jar and
     * Cloudflare handling that turn a refused image request into a real page.
     */
    private suspend fun fetchPageOnce(
        url: String,
        pageHeaders: Map<String, String>,
        client: OkHttpClient?
    ): ByteArray {
        val effective = PageHeaders.complete(
            url,
            PageHeaders.merge(ImageHeaders.forUrl(url), pageHeaders),
            HostServices.userAgent
        )
        val builder = okhttp3.Request.Builder().url(url)
        effective.forEach { (key, value) -> builder.header(key, value) }
        val call = (client ?: pageClient).newCall(builder.build())
        return suspendCancellableCoroutine { continuation ->
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (continuation.isActive) continuation.resumeWithException(e)
                }

                override fun onResponse(call: Call, response: Response) {
                    response.use {
                        try {
                            if (!it.isSuccessful) {
                                throw HttpStatusException(
                                    it.code,
                                    "HTTP ${it.code} while downloading a page"
                                )
                            }
                            val body = it.body
                            if (body.contentLength() > MAX_PAGE_BYTES) {
                                throw PermanentTransferException(
                                    "That page is larger than the 32 MB limit"
                                )
                            }
                            val bytes = readBounded(body.byteStream())
                            if (continuation.isActive) continuation.resume(bytes)
                        } catch (t: Throwable) {
                            if (continuation.isActive) continuation.resumeWithException(t)
                        }
                    }
                }
            })
        }
    }

    /**
     * Reads a response body with a ceiling. `body.bytes()` trusts the server's length and can
     * exhaust the heap on a huge or malformed page; a manga page is at most a few megabytes.
     */
    private fun readBounded(input: java.io.InputStream): ByteArray {
        val output = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        var total = 0L
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            total += read
            if (total > MAX_PAGE_BYTES) {
                throw PermanentTransferException("That page is larger than the 32 MB limit")
            }
            output.write(buffer, 0, read)
        }
        return output.toByteArray()
    }

    /**
     * Copies [response]'s body into [target], appending after [offset]. Progress is reported
     * against the whole file, so a resume starts at 60% rather than falling back to 0.
     *
     * @return the bytes this response contributed.
     */
    suspend fun transfer(
        response: Response,
        target: Uri,
        offset: Long,
        total: Long,
        onProgress: suspend (percent: Int, bytes: Long) -> Unit
    ): Long {
        val input = response.body.byteStream()
        var count = offset
        var lastPercent = if (total > 0L) ((offset * 100) / total).toInt() else -2
        var lastPublishAt = 0L
        val output = if (offset > 0L) storage.openAppend(target) else storage.openOutput(target)
        output.use {
            val buffer = ByteArray(256 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                it.write(buffer, 0, read)
                count += read
                val percent = if (total > 0L) ((count * 100) / total).toInt() else -1
                val now = System.currentTimeMillis()
                // A database write per 64 KB was itself slowing the file down; report when
                // the percentage moves, or twice a second when the server sent no length.
                val due = if (percent >= 0) {
                    percent != lastPercent
                } else {
                    now - lastPublishAt >= PROGRESS_INTERVAL_MS
                }
                if (due) {
                    onProgress(percent, count)
                    lastPercent = percent
                    lastPublishAt = now
                }
            }
        }
        return count - offset
    }

    /**
     * Saves the stream's primary subtitle next to the video as `<video>.<lang>.<ext>`.
     *
     * A download that kept only the picture lost subtitles for offline viewing, which made
     * a downloaded film strictly worse than streaming it. Only the first track is kept: it
     * is the language the viewer is already watching with, and storing every language would
     * multiply the network cost of a download for tracks nobody asked for.
     */
    suspend fun subtitle(stream: StreamInfo, directory: Uri, videoName: String) {
        val track = stream.subtitles.firstOrNull()
            ?: stream.subtitleUrl?.let { app.allfun.data.model.SubtitleTrack(lang = "und", url = it) }
            ?: return
        val extension = track.format
        val name = DownloadLayout.subtitleName(videoName, track.lang, extension)
        val target = storage.createFile(directory, name, DownloadLayout.subtitleMime(extension))
            ?: return
        runCatching {
            withContext(Dispatchers.IO) {
                // Subtitle hosts sometimes reject a bare request the way the video host
                // does, so the stream's headers travel with the download.
                val request = okhttp3.Request.Builder()
                    .url(track.url)
                    .apply { stream.headers.forEach { (key, value) -> header(key, value) } }
                    .build()
                http.client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) return@use
                    storage.openOutput(target).use { output ->
                        response.body.byteStream().copyTo(output)
                    }
                }
            }
        }.onFailure { Log.w(TAG, "could not save the subtitle for $videoName", it) }
    }

    /**
     * Runs a torrent download into [file], reporting progress through [onProgress].
     *
     * A user-picked folder cannot be written with libtorrent's random access, so the file
     * finishes in app staging and is copied in once. The queue supplies [stagingKey] so the
     * pieces are reclaimable even after the row's stored path changes.
     */
    suspend fun torrent(
        ref: app.allfun.data.model.TorrentRef,
        file: File,
        stagingKey: String,
        onProgress: suspend (percent: Int, bytes: Long, total: Long) -> Unit
    ): File = torrentDownloads.download(ref, file, stagingKey) { progress ->
        onProgress(progress.percent, progress.bytes, progress.total)
    }

    /** The app-private staging folder a torrent uses before being copied into a picked folder. */
    fun torrentStaging(key: String): File =
        // The engine owns the root and the SHA-256 name. This used to be
        // `key.hashCode()` under a second root, so the copy and the pieces lived under two
        // different names and neither cleanup path could find the other's remains.
        torrentDownloads.importDir(key)

    /**
     * Drops everything a removed torrent row left behind: the verified pieces in the
     * engine's cache and the finished copy waiting to be imported.
     */
    fun discardTorrent(key: String) {
        torrentDownloads.discardPartial(key)
        torrentStaging(key).deleteRecursively()
    }

    /** Calls blocked on a video body, cancelled the moment the queue is paused. */
    private val activeCalls = java.util.concurrent.ConcurrentHashMap<String, Call>()

    /**
     * Runs one blocking request, registering the call under [key] so the queue can cancel it.
     *
     * A paused download used to wait for its next socket read before noticing; cancelling
     * the `Call` is what makes "pause all" return immediately.
     */
    suspend fun <T> execute(
        key: String,
        request: okhttp3.Request,
        block: suspend (Response) -> T
    ): T {
        val call = http.client.newCall(request)
        activeCalls[key] = call
        try {
            return call.execute().use { block(it) }
        } finally {
            activeCalls.remove(key, call)
        }
    }

    /** Cancels a blocked transfer started by [execute], if any. */
    fun cancelCall(key: String) {
        activeCalls.remove(key)?.cancel()
    }

    /**
     * Retries [block] with the shared backoff and permanent-error rules in [DownloadRetry].
     *
     * Used for pages here and for films and torrents from [Downloader], so the wait and the
     * refusal to retry a 404 cannot drift between the paths the way they had.
     */
    internal suspend fun <T> retryTransfer(
        maxRetries: Int = DownloadRetry.MAX_RETRIES,
        block: suspend () -> T
    ): T {
        var attempt = 0
        while (true) {
            try {
                return block()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                // One rule for both loops: a refused answer and a local ceiling are final, and
                // an Error is not retried at all. Catching Throwable without this check
                // retried an OutOfMemoryError three times with pauses.
                if (!DownloadRetry.shouldRetry(error)) throw error
                if (attempt >= maxRetries) throw error
                delay(DownloadRetry.delayMillis(attempt))
                attempt++
            }
        }
    }

    companion object {
        /** One chapter uses a few connections; the pool caps the whole queue. */
        private const val MAX_PARALLEL_PAGE_FETCHES = 20

        /** A chapter's own share of the pool, so four chapters make progress together. */
        private const val MAX_PARALLEL_PAGES_PER_CHAPTER = 5

        /** How often a file with no Content-Length reports progress. */
        private const val PROGRESS_INTERVAL_MS = 500L

        /** A page image is normally well under a megabyte; this only stops a runaway body. */
        private const val MAX_PAGE_BYTES = 32L * 1024 * 1024

        private const val TAG = "DownloadTransfer"
    }
}
