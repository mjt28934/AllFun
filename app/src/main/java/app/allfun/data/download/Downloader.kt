package app.allfun.data.download

import android.net.Uri
import android.util.Log
import app.allfun.data.db.DownloadEntity
import app.allfun.data.db.EpisodeDao
import app.allfun.data.db.EpisodeEntity
import app.allfun.data.db.MediaDao
import app.allfun.data.model.MediaKind
import app.allfun.data.model.StreamInfo
import app.allfun.data.settings.SettingsStore
import app.allfun.data.source.MediaSource
import app.allfun.data.source.SourceHub
import app.allfun.data.source.StremioTorrents
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import java.io.File
import java.io.IOException

/**
 * Runs one queued row to completion.
 *
 * Komikku draws the same line: `DownloadManager` owns the queue and the row states, and its
 * `Downloader` is handed a single item and goes and gets it. The split matters because the
 * two halves fail differently - a queue bug shows up as a stuck or duplicated row, while a
 * download bug shows up as a corrupt or missing file - and only the second half needs the
 * network, the storage provider and the torrent engine.
 *
 * Everything here reports through [DownloadSink] instead of writing rows itself. The queue
 * still owns the run token, so a pause during a download cannot be overwritten by the
 * worker that was paused: the sink ignores a report whose token is stale.
 */
internal class Downloader(
    private val sourceHub: SourceHub,
    private val mediaDao: MediaDao,
    private val episodeDao: EpisodeDao,
    private val settings: SettingsStore,
    private val storage: DownloadStorage,
    private val transfer: DownloadTransfer
) {

    /** How a running download talks to the queue that owns its row. */
    interface DownloadSink {        suspend fun onStarted(row: DownloadEntity, token: Long)

        suspend fun onProgress(
            row: DownloadEntity,
            token: Long,
            percent: Int,
            bytes: Long,
            path: String?,
            total: Long = 0
        )

        suspend fun onComplete(row: DownloadEntity, token: Long, path: String, bytes: Long)
    }

    /**
     * Whether the provider behind [sourceId] can save units to disk at all.
     *
     * The queue cannot tell the difference between "nothing to add" and "this source has no
     * downloads", so callers ask this first and report the real reason.
     */
    suspend fun canDownload(sourceId: String): Boolean =
        sourceHub.sourceFor(sourceId)?.supportsDownloads == true

    /**
     * Resolves the row's title, unit and provider, then downloads it.
     *
     * @throws IOException with a user-readable message when the row cannot be downloaded.
     */
    suspend fun run(row: DownloadEntity, token: Long, sink: DownloadSink) {        val media = mediaDao.byId(row.mediaId)
            ?: throw IOException("This title is no longer in the library.")
        val episode = episodeDao.one(row.mediaId, row.unitId)
            ?: throw IOException("That chapter or episode no longer exists.")
        val source = sourceHub.sourceFor(media.sourceId)
            ?: throw IOException("Install the extension that provides this title to download it.")
        sink.onStarted(row, token)
        when (row.kind) {
            MediaKind.MANGA ->
                downloadManga(row, media.sourceId, media.sourceKey, episode, source, token, sink)
            MediaKind.NOVEL -> downloadNovel(row, media.sourceKey, episode, source, token, sink)
            MediaKind.MOVIE, MediaKind.SERIES ->
                downloadVideo(row, media.sourceKey, episode, source, token, sink)
        }
    }

    private suspend fun downloadManga(
        row: DownloadEntity,
        sourceId: String,
        sourceKey: String,
        episode: EpisodeEntity,
        source: MediaSource,
        token: Long,
        sink: DownloadSink
    ) {
        // The same cached path the reader uses: a chapter prefetched while reading, or
        // already opened, is not asked for a second time just because it is being saved.
        val unitId = episode.sourceUnitId ?: episode.id
        val pages = sourceHub.chapterPages(sourceId, sourceKey, unitId)
            ?: throw IOException("Install the extension that provides this title to download it.")
        if (pages.isEmpty()) throw IOException("This provider returned no pages for that chapter.")
        val base = currentBase()
        val segments = DownloadLayout.unitSegments(row)
        val directory = storage.createDir(base, segments)
            ?: throw IOException("The downloads folder is not available. Choose it again in Settings.")
        // Mark the chapter folder before the first page is written. Android's media indexer
        // runs while files land, so a marker added after the last page would leave the pages
        // it had already seen in the gallery. An empty folder is also written before any
        // page, which is why this happens here rather than at completion.
        hideFromGallery(base, segments)
        // One listing up front replaces four provider queries per page (find, exists, size,
        // then size again after writing). On a picked folder that was the difference
        // between a chapter that finishes quickly and one that spends most of its time
        // asking the storage provider what it already wrote.
        val alreadySaved = storage.listing(directory).associateBy { it.name }
        val result = transfer.pages(
            urls = pages,
            directory = directory,
            alreadySaved = alreadySaved,
            permits = transfer.chapterPermits()
        ) { percent, _, bytes ->
            sink.onProgress(row, token, percent, bytes, directory.toString())
        }
        val manifest = storage.createFile(
            directory,
            DownloadLayout.PAGES_MANIFEST,
            "application/json"
        ) ?: throw IOException("The chapter manifest could not be written.")
        storage.writeText(
            manifest,
            buildJsonArray { result.uris.forEach { add(it.toString()) } }.toString()
        )
        // The byte count comes from the transfer, not from a size walk over the finished
        // folder: the walk re-reads every page through the storage provider, which is the
        // cost this path deliberately avoids.
        sink.onComplete(row, token, directory.toString(), result.bytes)
    }

    private suspend fun downloadNovel(
        row: DownloadEntity,
        sourceKey: String,
        episode: EpisodeEntity,
        source: MediaSource,
        token: Long,
        sink: DownloadSink
    ) {
        val body = source.chapterBody(sourceKey, episode.sourceUnitId ?: episode.id)
        val text = body ?: source.chapterText(sourceKey, episode.sourceUnitId ?: episode.id)
        if (text.isNullOrBlank()) {
            throw IOException("This provider returned no text for that chapter.")
        }
        val base = currentBase()
        val segments = DownloadLayout.unitSegments(row)
        // A provider that returned real HTML keeps it; plain text is wrapped in paragraphs.
        val html = if (body != null) text else DownloadLayout.novelHtml(text)
        val bytes = html.toByteArray(Charsets.UTF_8)
        // The reader reads a saved chapter back through `readText`, which refuses anything
        // past this size. Writing a bigger file first would report a successful download and
        // then fail to open it offline, so the limit is checked before anything is created.
        if (bytes.size > DownloadStorage.MAX_TEXT_BYTES) {
            throw IOException("That chapter is too large to save for offline reading.")
        }
        val directory = storage.createDir(base, segments)
            ?: throw IOException("The downloads folder is not available. Choose it again in Settings.")
        val file = storage.createFile(directory, "chapter.html", "text/html")
            ?: throw IOException("The chapter could not be saved.")
        hideFromGallery(base, segments)
        storage.write(file, bytes)
        sink.onComplete(row, token, file.toString(), bytes.size.toLong())
    }

    private suspend fun downloadVideo(
        row: DownloadEntity,
        sourceKey: String,
        episode: EpisodeEntity,
        source: MediaSource,
        token: Long,
        sink: DownloadSink
    ) {
        val streams = sourceHub.streamsFor(
            originSourceId = source.id,
            key = sourceKey,
            unitId = episode.sourceUnitId ?: episode.id,
            payload = episode.payload
        )
        if (streams.isEmpty()) {
            throw IOException(
                "This provider offers no downloadable file. Browser-only streams cannot " +
                    "be saved by AllFun."
            )
        }
        // Pick something that can be saved whole: a direct file before a torrent, and a
        // torrent before a segmented HLS/DASH playlist that has no single file behind it.
        // Resolution decides first, because a download is kept and rewatched — unlike
        // playback, where the smallest release that starts fast is the better default.
        fun isSegmented(candidate: StreamInfo): Boolean {
            val lower = candidate.url.substringBefore('?').lowercase()
            return candidate.transcoded || lower.endsWith(".m3u8") || lower.endsWith(".mpd")
        }
        val stream = streams[StremioTorrents.bestDownloadIndex(streams) { !isSegmented(it) }]
        val base = currentBase()
        val segments = DownloadLayout.titleSegments(row)
        val directory = storage.createDir(base, segments)
            ?: throw IOException("The downloads folder is not available. Choose it again in Settings.")
        // A downloaded film is media, so the gallery would index it next to the user's own
        // videos. The marker keeps the app's copies out of it; playback is unaffected.
        hideFromGallery(base, segments)
        if (stream.torrent != null) {
            downloadTorrent(row, stream, base, directory, token, sink)
            return
        }
        if (!stream.url.startsWith("http://", true) && !stream.url.startsWith("https://", true)) {
            throw IOException("This provider returned a link AllFun cannot download.")
        }
        val lowerUrl = stream.url.substringBefore('?').lowercase()
        if (lowerUrl.endsWith(".m3u8") || lowerUrl.endsWith(".mpd")) {
            throw IOException(
                "This provider streams in segments (HLS/DASH), so there is no single file to " +
                    "save. Stream it instead; AllFun will not store an unplayable playlist."
            )
        }
        downloadDirect(row, stream, directory, token, sink)
    }

    private suspend fun downloadTorrent(
        row: DownloadEntity,
        stream: StreamInfo,
        base: DownloadBase,
        directory: Uri,
        token: Long,
        sink: DownloadSink
    ) {
        val ref = stream.torrent ?: return
        // The name carries the episode number so two episodes of one series cannot collide
        // in the shared title folder; only libtorrent knows the container, and it appends
        // the real extension once the file list arrives.
        val name = DownloadLayout.videoName(row)
        if (base is DownloadBase.Private) {
            val finalDir = directory.path?.let(::File)
                ?: throw IOException("The downloads folder is not available.")
            val finalFile = File(finalDir, name)
            // Persist the file this row will produce, not the folder holding every unit of
            // the title. Cancelling one episode used to delete the folder recursively and
            // take the other downloaded episodes with it.
            sink.onProgress(row, token, row.progress, row.downloadedBytes, Uri.fromFile(finalFile).toString(), row.totalBytes)
            val downloaded = transfer.retryTransfer(maxRetries = TORRENT_RETRIES) {
                transfer.torrent(ref, finalFile, row.key) { percent, bytes, total ->
                    sink.onProgress(row, token, percent, bytes, Uri.fromFile(finalFile).toString(), total)
                }
            }
            // Only after the video is on disk: a failed torrent must not leave an orphan
            // subtitle that looks like a finished download.
            transfer.subtitle(stream, directory, downloaded.name)
            sink.onComplete(row, token, downloaded.path, downloaded.length())
            return
        }
        // Deliberately not wiped first: a retry, or a retry after the import failed, reuses
        // the copy the engine already wrote instead of downloading the film again. The
        // folder is removed when the row lands in the downloads folder or is deleted.
        val staging = transfer.torrentStaging(row.key).apply { mkdirs() }
        val downloaded = transfer.retryTransfer(maxRetries = TORRENT_RETRIES) {
            transfer.torrent(ref, File(staging, name), row.key) { percent, bytes, total ->
                sink.onProgress(row, token, percent, bytes, directory.toString(), total)
            }
        }
        val target = storage.importFile(
            directory,
            File(downloaded.path).name,
            "video/*",
            File(downloaded.path)
        ) ?: throw IOException("The film could not be copied into the downloads folder.")
        transfer.subtitle(stream, directory, File(downloaded.path).name)
        sink.onComplete(row, token, target.toString(), downloaded.length())
        staging.deleteRecursively()
    }

    private suspend fun downloadDirect(
        row: DownloadEntity,
        stream: StreamInfo,
        directory: Uri,
        token: Long,
        sink: DownloadSink
    ) {
        val name = DownloadLayout.videoName(row) +
            DownloadLayout.extensionFor(stream.url, "mp4")
        val partial = storage.partialIn(storage.listing(directory), name)
        var onDisk = partial?.size ?: 0L
        val partialUri = partial?.url?.let { storage.parse(it) }
            ?: storage.createPartial(directory, name, "video/*")
            ?: throw IOException("The film could not be created in the downloads folder.")
        var written = 0L
        transfer.retryTransfer {
            // Everything already written by an earlier attempt is kept: the retry asks the
            // server for the rest of it rather than starting a 900 MB film over.
            onDisk = storage.sizeOf(partialUri)
            val builder = okhttp3.Request.Builder()
                .url(stream.url)
                .apply { stream.headers.forEach { (key, value) -> header(key, value) } }
            if (onDisk > 0L) builder.header("Range", "bytes=$onDisk-")
            withContext(Dispatchers.IO) {
                transfer.execute(row.key, builder.build()) { response ->
                    val plan = DownloadResume.plan(
                        alreadyOnDisk = onDisk,
                        status = response.code,
                        contentLength = response.body.contentLength(),
                        ranged = onDisk > 0L
                    )
                    when (plan) {
                        is DownloadResume.AlreadyComplete -> {
                            written = onDisk
                        }
                        is DownloadResume.Restart -> {
                            // A server that ignores Range sends the whole file. The partial
                            // copy is truncated in place rather than deleted: a picked
                            // folder's document URI stops working once deleted.
                            onDisk = 0L
                            if (!response.isSuccessful) {
                                throw HttpStatusException(
                                    response.code,
                                    "HTTP ${response.code} while downloading this file"
                                )
                            }
                            written = transfer.transfer(
                                response, partialUri, 0L, plan.total
                            ) { percent, bytes ->
                                sink.onProgress(row, token, percent, bytes, partialUri.toString(), plan.total)
                            }
                        }
                        is DownloadResume.Continue -> {
                            written = transfer.transfer(
                                response, partialUri, plan.offset, plan.total
                            ) { percent, bytes ->
                                sink.onProgress(row, token, percent, bytes, partialUri.toString(), plan.total)
                            } + plan.offset
                        }
                    }
                }
            }
        }
        if (written <= 0) throw IOException("The downloaded file is empty")
        val target = storage.finishPartial(partialUri, directory, name, "video/*")
            ?: throw IOException("The film could not be moved into the downloads folder.")
        transfer.subtitle(stream, directory, name)
        sink.onComplete(row, token, target.toString(), written)
    }

    /**
     * Keeps a downloads folder out of the device gallery, like Komikku and Mihon do.
     *
     * A chapter is a folder of plain images, so Android's media indexer adds every page to
     * the user's photos unless it is told not to. The `.nomedia` marker is the documented
     * way to say so. It goes into the chapter folder itself, and the title and kind folders
     * above it are marked too: an indexer that already walked a parent must not pick up a
     * new chapter whose own marker arrived a moment later.
     *
     * [segments] are the same ones the chapter folder was created from, so no URI is ever
     * taken apart by hand: a picked folder's document ids are opaque and encoded.
     */
    private fun hideFromGallery(base: DownloadBase, segments: List<String>) {
        if (segments.isEmpty()) return
        storage.ensureNoMedia(storage.createDir(base, segments))
        if (segments.size > 1) storage.ensureNoMedia(storage.createDir(base, segments.dropLast(1)))
        if (segments.size > 2) {
            storage.ensureNoMedia(storage.createDir(base, segments.take(1)))
        }
    }

    /** The folder new rows go into; a revoked grant fails the row instead of scattering files. */
    private suspend fun currentBase(): DownloadBase {
        val now = settings.current()
        val base = storage.base(now.downloadTreeUri, now.downloadTreeLabel)
        if (base is DownloadBase.Unavailable) {
            throw IOException(
                "The downloads folder is no longer accessible. Choose it again in " +
                    "Settings → Downloads."
            )
        }
        return base
    }

    private companion object {
        /**
         * A torrent gets one retry rather than the page path's three. Rechecking a large
         * film takes a while and its metadata may take two minutes to arrive, so a dead
         * magnet should fail in bounded time; a transient swarm error still gets a second
         * chance, and the pieces verified on the first attempt are reused.
         */
        const val TORRENT_RETRIES = 1
    }
}
