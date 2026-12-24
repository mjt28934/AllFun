package com.lorebox.app.data.net

import com.lorebox.app.data.SourceException
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.net.URLEncoder
import java.util.zip.GZIPInputStream

/**
 * Small blocking HTTP helper built on HttpURLConnection. Every function here must be
 * called from a background dispatcher. Network and HTTP failures surface as
 * [SourceException] with a message that is safe to show to the user.
 */
object Http {
    const val USER_AGENT = "Lorebox/2.0 (Android; reader app)"
    private const val TIMEOUT_MS = 20_000
    private const val MAX_REDIRECTS = 5

    data class Response(val code: Int, val body: String, val contentType: String) {
        fun json(): org.json.JSONObject = runCatching { org.json.JSONObject(body) }
            .getOrElse { throw SourceException("The server sent a response Lorebox couldn't read.") }
    }

    fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")

    /** Resolves [path] (absolute, root-relative, protocol-relative or relative) against [base]. */
    fun resolve(base: String, path: String): String {
        val p = path.trim()
        if (p.startsWith("http://", true) || p.startsWith("https://", true)) return p
        if (p.startsWith("//")) return URI(base).scheme + ":" + p
        return runCatching { URI(base).resolve(p).toString() }.getOrDefault(p)
    }

    fun host(url: String): String = runCatching { URL(url).host }.getOrDefault("the server")

    fun get(url: String, headers: Map<String, String> = emptyMap(), timeoutMs: Int = TIMEOUT_MS): Response = request("GET", url, headers, timeoutMs)

    private fun request(method: String, url: String, headers: Map<String, String>, timeoutMs: Int): Response {
        val conn = open(url, headers, timeoutMs, method)
        try {
            val code = conn.responseCode
            if (code >= 400) throw httpError(url, code)
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val bytes = stream?.use { input ->
                val decoded = if (conn.contentEncoding?.contains("gzip", true) == true) GZIPInputStream(input) else input
                decoded.readBytes()
            } ?: ByteArray(0)
            val contentType = conn.contentType.orEmpty()
            return Response(code, String(bytes, charsetOf(contentType)), contentType)
        } catch (e: SourceException) {
            throw e
        } catch (e: IOException) {
            throw networkError(url, e)
        } finally {
            conn.disconnect()
        }
    }

    /**
     * Downloads [url] into [dest] (atomically, via a temp file). Returns the byte count.
     * [onProgress] is called with the bytes written so far and the expected total (or -1 when
     * the server did not say how big the file is).
     */
    fun download(
        url: String,
        dest: File,
        headers: Map<String, String> = emptyMap(),
        timeoutMs: Int = 30_000,
        onProgress: ((downloaded: Long, total: Long) -> Unit)? = null,
    ): Long {
        val conn = open(url, headers, timeoutMs, "GET")
        try {
            val code = conn.responseCode
            if (code >= 400) throw httpError(url, code)
            dest.parentFile?.mkdirs()
            val temp = File(dest.parentFile, dest.name + ".part")
            val expected = if (conn.contentEncoding?.contains("gzip", true) == true) -1L else conn.contentLengthLong
            var total = 0L
            conn.inputStream.use { raw ->
                val input = if (conn.contentEncoding?.contains("gzip", true) == true) GZIPInputStream(raw) else raw
                temp.outputStream().use { output ->
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                        total += read
                        onProgress?.invoke(total, expected)
                    }
                }
            }
            if (!temp.renameTo(dest)) {
                temp.copyTo(dest, overwrite = true)
                temp.delete()
            }
            return total
        } catch (e: SourceException) {
            throw e
        } catch (e: IOException) {
            throw networkError(url, e)
        } finally {
            conn.disconnect()
        }
    }

    private fun open(url: String, headers: Map<String, String>, timeoutMs: Int, method: String): HttpURLConnection {
        var current = url
        repeat(MAX_REDIRECTS + 1) {
            val conn = try {
                URL(current).openConnection() as HttpURLConnection
            } catch (e: Exception) {
                throw SourceException("That link isn't valid: ${host(url)}", 0)
            }
            runCatching {
                conn.requestMethod = method
                conn.instanceFollowRedirects = false
                conn.connectTimeout = timeoutMs
                conn.readTimeout = timeoutMs
                conn.setRequestProperty("User-Agent", USER_AGENT)
                conn.setRequestProperty("Accept-Encoding", "gzip")
                headers.forEach { (key, value) -> if (key.isNotBlank() && value.isNotBlank()) conn.setRequestProperty(key, value) }
            }
            val code = try {
                conn.responseCode
            } catch (e: IOException) {
                conn.disconnect()
                throw networkError(current, e)
            }
            if (code in setOf(301, 302, 303, 307, 308)) {
                val location = conn.getHeaderField("Location")
                conn.disconnect()
                if (location.isNullOrBlank()) throw SourceException("${host(current)} redirected without a destination.", code)
                current = resolve(current, location)
                return@repeat
            }
            return conn
        }
        throw SourceException("Too many redirects from ${host(url)}.", 0)
    }

    private fun charsetOf(contentType: String): java.nio.charset.Charset {
        val match = Regex("charset=([A-Za-z0-9_\\-]+)", RegexOption.IGNORE_CASE).find(contentType)
        val name = match?.groupValues?.getOrNull(1)
        return runCatching { if (name != null) java.nio.charset.Charset.forName(name) else Charsets.UTF_8 }.getOrDefault(Charsets.UTF_8)
    }

    private fun httpError(url: String, code: Int): SourceException {
        val message = when (code) {
            400 -> "The request to ${host(url)} was rejected."
            401, 403 -> "${host(url)} refused access to this content."
            404 -> "This content wasn't found on ${host(url)}."
            429 -> "The source's rate limit was reached. Wait a moment and try again."
            in 500..599 -> "${host(url)} is having trouble right now. Try again shortly."
            else -> "${host(url)} returned an error ($code)."
        }
        return SourceException(message, code)
    }

    private fun networkError(url: String, e: IOException): SourceException = when (e) {
        is java.net.SocketTimeoutException -> SourceException("${host(url)} took too long to respond. Check your connection and try again.")
        is java.net.UnknownHostException -> SourceException("Couldn't find ${host(url)}. Check your internet connection.")
        else -> SourceException("Couldn't reach ${host(url)}. Check your connection and try again.")
    }
}
