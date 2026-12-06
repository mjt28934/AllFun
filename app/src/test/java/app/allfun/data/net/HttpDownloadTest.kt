package app.allfun.data.net

import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.BufferedOutputStream
import java.io.IOException
import java.io.OutputStream
import java.net.ServerSocket
import java.net.Socket

/**
 * The repository install downloads an untrusted APK to disk before anything validates it.
 * These pin the two things that make that safe: the ceiling is enforced on the bytes that
 * actually arrive (a chunked response declares no length), and a failed transfer leaves no
 * partial file behind for the installer to read.
 *
 * The responder is a raw socket rather than a library, because a real HTTP client is being
 * tested: `com.sun.net.httpserver` is not on the Android compile classpath, and the point
 * is to see what OkHttp does with a real HTTP/1.1 body.
 */
class HttpDownloadTest {

    @get:Rule
    val temp = TemporaryFolder()

    private var server: ServerSocket? = null

    @After
    fun stop() {
        server?.close()
    }

    /** Starts a one-shot responder and returns the URL it answers on. */
    private fun serve(write: (OutputStream) -> Unit): String {
        val socket = ServerSocket(0)
        server = socket
        Thread {
            // Only one request is expected; the test opens a single connection.
            runCatching {
                socket.accept().use { client ->
                    drainRequest(client)
                    BufferedOutputStream(client.getOutputStream()).use(write)
                }
            }
            runCatching { socket.close() }
        }.apply { isDaemon = true }.start()
        return "http://127.0.0.1:${socket.localPort}/extension"
    }

    /** Reads headers plus any body so the response is not written into a half-read request. */
    private fun drainRequest(client: Socket) {
        val input = client.getInputStream()
        val buffer = StringBuilder()
        while (!buffer.endsWith("\r\n\r\n")) {
            val next = input.read()
            if (next < 0) return
            buffer.append(next.toChar())
        }
    }

    private fun OutputStream.headers(length: Long, chunked: Boolean) {
        val body = if (chunked) {
            "Transfer-Encoding: chunked"
        } else {
            "Content-Length: $length"
        }
        write("HTTP/1.1 200 OK\r\n$body\r\nConnection: close\r\n\r\n".toByteArray())
        flush()
    }

    @Test
    fun `a small file is written to the target`() = runBlocking {
        val url = serve { out ->
            val body = ByteArray(64) { 'a'.code.toByte() }
            out.headers(body.size.toLong(), chunked = false)
            out.write(body)
            out.flush()
        }
        val target = temp.newFile("extension.apk")

        val result = Http().download(url, target, maxBytes = 1_000)

        assertEquals(target, result)
        assertEquals(64L, target.length())
        assertEquals("a".repeat(64), target.readText())
    }

    @Test
    fun `a declared size over the ceiling fails and leaves no file`() = runBlocking {
        val url = serve { out ->
            // Claims 4 MB up front; the ceiling must reject it before reading the body.
            out.headers(4L * 1024 * 1024, chunked = false)
            out.write(ByteArray(16))
            out.flush()
        }
        val target = temp.newFile("extension.apk")

        val failure = runCatching {
            Http().download(url, target, maxBytes = 1_000)
        }.exceptionOrNull()

        // The message matters: without it, a transfer that failed for an unrelated reason
        // (a malformed body, a closed socket) would pass this test without proving the
        // ceiling did anything.
        assertTrue(failure?.message.orEmpty(), failure is IOException)
        assertTrue(failure?.message.orEmpty().contains("larger than"))
        assertFalse(target.exists())
    }

    @Test
    fun `a chunked body over the ceiling fails and leaves no file`() = runBlocking {
        val url = serve { out ->
            // Chunked: no declared length, so only the received count can stop it.
            out.headers(0L, chunked = true)
            val chunk = ByteArray(4 * 1024) { 'b'.code.toByte() }
            repeat(2) {
                out.write("${chunk.size.toString(16)}\r\n".toByteArray())
                out.write(chunk)
                out.write("\r\n".toByteArray())
                out.flush()
            }
            out.write("0\r\n\r\n".toByteArray())
            out.flush()
        }
        val target = temp.newFile("extension.apk")

        val failure = runCatching {
            Http().download(url, target, maxBytes = 1_000)
        }.exceptionOrNull()

        assertTrue(failure is IOException)
        assertFalse(target.exists())
    }
}
