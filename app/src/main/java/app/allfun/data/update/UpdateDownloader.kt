package app.allfun.data.update

import android.content.Context
import app.allfun.data.net.Http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicLong

sealed interface DownloadEvent {
    data class Running(val bytes: Long, val total: Long) : DownloadEvent
    data class Completed(val file: File) : DownloadEvent
}

class MissingChecksumException :
    Exception("This release does not publish a SHA-256 checksum, so the download cannot be verified.")

class ChecksumMismatchException(expected: String, actual: String) :
    Exception("The file's SHA-256 is $actual, but the release says $expected. The download was discarded.")

/**
 * Streams the release APK into the cache and hashes it before anything is handed to the
 * installer. Nothing is kept unless the digest matches the one published with the release.
 *
 * GitHub serves release assets with byte ranges, so a large APK is fetched over several
 * connections at once; a server that ignores `Range` falls back to one stream. A complete
 * APK from an earlier attempt is verified and reused instead of downloaded again.
 */
class UpdateDownloader(
    private val context: Context,
    private val http: Http
) {

    private class RangeUnsupported : IOException("Ranges are not supported")

    fun download(release: ReleaseInfo): Flow<DownloadEvent> = flow {
        val expected = release.checksumSha256
            ?.lowercase()
            ?.takeIf { it.length == 64 }
            ?: throw MissingChecksumException()

        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        val target = File(dir, "AllFun-${release.versionName}.apk")
        val partial = File(dir, "${target.name}.part")

        // Reuse a verified APK from an earlier attempt: re-installing or retrying after a
        // notification should not download 62 MB again.
        if (target.isFile && (release.apkSize <= 0 || target.length() == release.apkSize) &&
            sha256(target).equals(expected, ignoreCase = true)
        ) {
            emit(DownloadEvent.Running(target.length(), target.length()))
            emit(DownloadEvent.Completed(target))
            return@flow
        }
        if (target.exists()) target.delete()

        val total = runCatching { probeLength(release) }.getOrDefault(0L)
            .takeIf { it > 0 } ?: release.apkSize
        val send: suspend (Long, Long) -> Unit = { bytes, length ->
            emit(DownloadEvent.Running(bytes, if (length > 0) length else total))
        }

        var downloaded: Long
        if (total >= MIN_PARALLEL_BYTES) {
            downloaded = try {
                segmented(release, partial, total, send)
            } catch (unsupported: RangeUnsupported) {
                partial.delete()
                single(release, partial, 0L, send)
            }
        } else {
            downloaded = single(release, partial, 0L, send)
        }
        if (downloaded <= 0) throw IOException("The update download produced no bytes.")

        val actual = sha256(partial)
        if (!actual.equals(expected, ignoreCase = true)) {
            partial.delete()
            throw ChecksumMismatchException(expected, actual)
        }

        if (target.exists()) target.delete()
        if (!partial.renameTo(target)) {
            throw IOException("Could not finish writing the downloaded update.")
        }
        emit(DownloadEvent.Running(target.length(), target.length()))
        emit(DownloadEvent.Completed(target))
    }.flowOn(Dispatchers.IO)

    /**
     * Four connections, each writing its own slice of one pre-sized file. The progress
     * poll runs in the flow's own coroutine so events stay sequential.
     */
    private suspend fun segmented(
        release: ReleaseInfo,
        file: File,
        total: Long,
        send: suspend (Long, Long) -> Unit
    ): Long = coroutineScope {
        file.delete()
        RandomAccessFile(file, "rw").use { it.setLength(total) }
        val progress = AtomicLong(0L)
        val chunk = total / SEGMENTS
        val jobs = (0 until SEGMENTS).map { index ->
            async(Dispatchers.IO) {
                val start = index * chunk
                val end = if (index == SEGMENTS - 1) total - 1 else start + chunk - 1
                val request = Request.Builder()
                    .url(release.apkUrl)
                    .header("Range", "bytes=$start-$end")
                    .header("User-Agent", "AllFun-Android")
                    .build()
                http.client.newCall(request).execute().use { response ->
                    if (response.code != 206) throw RangeUnsupported()
                    val expectedLength = end - start + 1
                    val body = response.body
                    RandomAccessFile(file, "rw").use { writer ->
                        writer.seek(start)
                        body.byteStream().use { input ->
                            val buffer = ByteArray(256 * 1024)
                            var written = 0L
                            while (true) {
                                currentCoroutineContext().ensureActive()
                                val read = input.read(buffer)
                                if (read < 0) break
                                writer.write(buffer, 0, read)
                                written += read
                                progress.addAndGet(read.toLong())
                            }
                            if (written != expectedLength) {
                                throw IOException(
                                    "A download segment ended early ($written of $expectedLength bytes)."
                                )
                            }
                        }
                    }
                }
            }
        }
        while (jobs.any { it.isActive }) {
            send(progress.get().coerceAtMost(total), total)
            delay(150)
        }
        jobs.awaitAll()
        send(total, total)
        file.length()
    }

    /** One stream, used for small files and for servers that ignore byte ranges. */
    private suspend fun single(
        release: ReleaseInfo,
        file: File,
        already: Long,
        send: suspend (Long, Long) -> Unit
    ): Long {
        file.delete()
        val request = Request.Builder()
            .url(release.apkUrl)
            .header("User-Agent", "AllFun-Android")
            .build()
        http.client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("HTTP ${response.code} while downloading the update.")
            }
            val body = response.body
            val total = body.contentLength().takeIf { it > 0 } ?: release.apkSize
            val buffer = ByteArray(512 * 1024)
            var bytes = already
            var lastEmit = 0L
            file.outputStream().use { output ->
                body.byteStream().use { input ->
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        bytes += read
                        val now = System.currentTimeMillis()
                        if (now - lastEmit >= 100) {
                            send(bytes, total)
                            lastEmit = now
                        }
                    }
                }
            }
            send(bytes, total)
            return bytes
        }
    }

    /** The asset's real length after redirects, or 0 when the server does not say. */
    private fun probeLength(release: ReleaseInfo): Long {
        val request = Request.Builder()
            .url(release.apkUrl)
            .head()
            .header("User-Agent", "AllFun-Android")
            .build()
        return http.client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return release.apkSize
            response.header("Content-Length")?.toLongOrNull()
                ?: response.body.contentLength().takeIf { it > 0 }
                ?: release.apkSize
        }
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(256 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private companion object {
        /** Small APKs are not worth the extra handshakes. */
        const val MIN_PARALLEL_BYTES = 8L * 1024 * 1024
        const val SEGMENTS = 4
    }
}
