package com.lorebox.app

import java.io.InputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.util.concurrent.Executors

/**
 * Tiny loopback HTTP/1.1 server for exercising the online sources in unit tests. Built on
 * plain ServerSocket so it compiles against the Android test classpath. Routes are matched
 * on the decoded path; the handler returns (status, body) and can inspect the raw query
 * and request headers. Unrouted paths answer 404 so error handling can be tested.
 */
class TestServer : AutoCloseable {
    data class Request(
        val method: String,
        val path: String,
        val rawQuery: String?,
        val headers: Map<String, String>,
    ) {
        fun param(name: String): String? = rawQuery
            ?.split('&')
            ?.mapNotNull { part ->
                val idx = part.indexOf('=')
                if (idx <= 0) {
                    null
                } else {
                    URLDecoder.decode(part.substring(0, idx), "UTF-8") to URLDecoder.decode(part.substring(idx + 1), "UTF-8")
                }
            }
            ?.firstOrNull { it.first == name }
            ?.second
    }

    private val socket = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
    private val pool = Executors.newCachedThreadPool()
    private val routes = mutableMapOf<String, (Request) -> Pair<Int, String>>()
    val requests = mutableListOf<Request>()
    val base: String = "http://127.0.0.1:${socket.localPort}"

    init {
        pool.execute {
            while (!socket.isClosed) {
                val client = try {
                    socket.accept()
                } catch (e: Exception) {
                    break
                }
                pool.execute { serve(client) }
            }
        }
    }

    private fun serve(client: Socket) {
        client.use { s ->
            s.soTimeout = 10_000
            val input = s.getInputStream().buffered()
            val output = s.getOutputStream()
            val requestLine = readLine(input) ?: return
            val parts = requestLine.split(" ")
            if (parts.size < 2) return
            val headers = mutableMapOf<String, String>()
            while (true) {
                val line = readLine(input) ?: break
                if (line.isEmpty()) break
                val idx = line.indexOf(':')
                if (idx > 0) headers[line.substring(0, idx).trim().lowercase()] = line.substring(idx + 1).trim()
            }
            val target = parts[1]
            val qIdx = target.indexOf('?')
            val rawPath = if (qIdx >= 0) target.substring(0, qIdx) else target
            val rawQuery = if (qIdx >= 0) target.substring(qIdx + 1) else null
            // Keep literal '+' in paths; only %XX escapes are decoded.
            val path = URLDecoder.decode(rawPath.replace("+", "%2B"), "UTF-8")
            val req = Request(method = parts[0], path = path, rawQuery = rawQuery, headers = headers)
            synchronized(requests) { requests += req }

            val route = synchronized(routes) { routes[path] }
            val (status, body) = route?.invoke(req) ?: (404 to """{"error":"not found"}""")
            val bytes = body.toByteArray(Charsets.UTF_8)
            val head = buildString {
                append("HTTP/1.1 ").append(status).append(if (status == 200) " OK" else " Error").append("\r\n")
                append("Content-Type: application/json; charset=utf-8\r\n")
                append("Content-Length: ").append(bytes.size).append("\r\n")
                append("Connection: close\r\n\r\n")
            }
            output.write(head.toByteArray(Charsets.US_ASCII))
            output.write(bytes)
            output.flush()
        }
    }

    private fun readLine(input: InputStream): String? {
        val sb = StringBuilder()
        while (true) {
            val b = input.read()
            if (b == -1) return if (sb.isEmpty()) null else sb.toString()
            if (b == '\n'.code) return sb.toString().trimEnd('\r')
            sb.append(b.toChar())
        }
    }

    fun json(path: String, body: String) {
        synchronized(routes) { routes[path] = { 200 to body } }
    }

    fun route(path: String, handler: (Request) -> Pair<Int, String>) {
        synchronized(routes) { routes[path] = handler }
    }

    fun requestsTo(path: String): List<Request> = synchronized(requests) { requests.filter { it.path == path } }

    override fun close() {
        runCatching { socket.close() }
        pool.shutdownNow()
    }
}
