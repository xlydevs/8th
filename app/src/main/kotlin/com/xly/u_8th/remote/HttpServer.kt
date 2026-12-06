package com.xly.u_8th.remote

import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.URLDecoder
import java.util.Locale
import java.util.concurrent.SynchronousQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPOutputStream

/**
 * Servidor HTTP/1.1 mínimo para la red local: GET/HEAD/POST, keep-alive,
 * cuerpos pequeños y respuestas en streaming. Sin dependencias (ni Android):
 * lo justo para servir la web, la API JSON y el audio con `Range`.
 */
class HttpServer(private val handler: (HttpRequest) -> HttpResponse) {

    @Volatile private var serverSocket: ServerSocket? = null
    private var acceptThread: Thread? = null

    // Conexiones abiertas: stop() las corta. Si no, un navegador con
    // keep-alive seguiría recibiendo respuestas con el acceso ya apagado.
    private val clients = java.util.concurrent.ConcurrentHashMap.newKeySet<Socket>()

    // Pocos clientes (un navegador), pero cada <audio>/<img> abre conexión.
    private val pool = ThreadPoolExecutor(
        2, MAX_THREADS, 30, TimeUnit.SECONDS, SynchronousQueue(),
        { r -> Thread(r, "8th-http").apply { isDaemon = true } },
        ThreadPoolExecutor.AbortPolicy(),
    )

    val port: Int get() = serverSocket?.localPort ?: -1

    /** Arranca en el primer puerto libre de [ports]. Devuelve el puerto. */
    @Synchronized
    fun start(ports: IntRange): Int {
        check(serverSocket == null) { "already started" }
        var last: IOException? = null
        for (p in ports) {
            try {
                val s = ServerSocket()
                s.reuseAddress = true
                s.bind(InetSocketAddress(p), 32)
                serverSocket = s
                break
            } catch (e: IOException) {
                last = e
            }
        }
        val socket = serverSocket ?: throw last ?: IOException("no port")
        acceptThread = Thread({ acceptLoop(socket) }, "8th-http-accept").apply {
            isDaemon = true
            start()
        }
        return socket.localPort
    }

    @Synchronized
    fun stop() {
        runCatching { serverSocket?.close() }
        serverSocket = null
        acceptThread = null
        clients.forEach { runCatching { it.close() } }
        clients.clear()
        pool.shutdownNow()
    }

    private fun acceptLoop(server: ServerSocket) {
        while (!server.isClosed) {
            val client = try {
                server.accept()
            } catch (_: IOException) {
                break
            }
            try {
                pool.execute { serve(client) }
            } catch (_: Exception) {
                // Sin hilos libres: mejor cerrar que encolar sin límite.
                runCatching { client.close() }
            }
        }
    }

    private fun serve(socket: Socket) {
        clients += socket
        if (serverSocket == null) runCatching { socket.close() }
        socket.use { s ->
            try {
                s.soTimeout = IDLE_TIMEOUT_MS
                s.tcpNoDelay = true
                val input = BufferedInputStream(s.getInputStream(), 8192)
                val output = s.getOutputStream().buffered(64 * 1024)
                val remote = s.inetAddress?.hostAddress ?: ""
                while (true) {
                    val request = readRequest(input, remote) ?: break
                    val response = try {
                        handler(request)
                    } catch (e: Exception) {
                        HttpResponse.text(500, "Error interno")
                    }
                    val keepAlive = !request.header("connection").equals("close", ignoreCase = true)
                    writeResponse(output, request, response, keepAlive)
                    if (!keepAlive) break
                }
            } catch (_: SocketTimeoutException) {
            } catch (_: SocketException) {
                // El navegador corta conexiones de audio al saltar: normal.
            } catch (_: IOException) {
            } finally {
                clients -= s
            }
        }
    }

    companion object {
        private const val MAX_THREADS = 24
        private const val IDLE_TIMEOUT_MS = 20_000
        private const val MAX_HEADER_BYTES = 16 * 1024
        private const val MAX_BODY_BYTES = 64 * 1024

        /** Lee una petición; null si el cliente cerró la conexión. */
        fun readRequest(input: InputStream, remote: String = ""): HttpRequest? {
            var budget = MAX_HEADER_BYTES
            var line = readLine(input, budget) ?: return null
            // Líneas vacías entre peticiones (RFC 7230 §3.5).
            while (line.isEmpty()) line = readLine(input, budget) ?: return null
            budget -= line.length
            val parts = line.split(' ')
            if (parts.size < 3) throw IOException("bad request line")
            val method = parts[0].uppercase(Locale.ROOT)
            val target = parts[1]
            val headers = HashMap<String, String>()
            while (true) {
                val h = readLine(input, budget) ?: throw IOException("eof in headers")
                if (h.isEmpty()) break
                budget -= h.length
                if (budget <= 0) throw IOException("headers too large")
                val i = h.indexOf(':')
                if (i <= 0) continue
                headers[h.substring(0, i).trim().lowercase(Locale.ROOT)] = h.substring(i + 1).trim()
            }
            val length = headers["content-length"]?.toIntOrNull() ?: 0
            if (length < 0 || length > MAX_BODY_BYTES) throw IOException("body too large")
            val body = ByteArray(length)
            var read = 0
            while (read < length) {
                val n = input.read(body, read, length - read)
                if (n < 0) throw IOException("eof in body")
                read += n
            }
            val q = target.indexOf('?')
            val rawPath = if (q >= 0) target.substring(0, q) else target
            val query = if (q >= 0) parseQuery(target.substring(q + 1)) else emptyMap()
            val path = decode(rawPath)
            return HttpRequest(method, path, query, headers, body, remote)
        }

        private fun readLine(input: InputStream, budget: Int): String? {
            val sb = StringBuilder()
            while (true) {
                val c = input.read()
                if (c < 0) return if (sb.isEmpty()) null else sb.toString()
                if (c == '\n'.code) break
                if (c != '\r'.code) sb.append(c.toChar())
                if (sb.length > budget) throw IOException("line too long")
            }
            return sb.toString()
        }

        fun parseQuery(raw: String): Map<String, String> {
            if (raw.isEmpty()) return emptyMap()
            val out = HashMap<String, String>()
            for (pair in raw.split('&')) {
                if (pair.isEmpty()) continue
                val i = pair.indexOf('=')
                val k = decode(if (i >= 0) pair.substring(0, i) else pair, plus = true)
                val v = if (i >= 0) decode(pair.substring(i + 1), plus = true) else ""
                out[k] = v
            }
            return out
        }

        private fun decode(s: String, plus: Boolean = false): String = try {
            // URLDecoder trata '+' como espacio: en la ruta debe ser literal.
            URLDecoder.decode(if (plus) s else s.replace("+", "%2B"), "UTF-8")
        } catch (_: IllegalArgumentException) {
            s
        }

        fun writeResponse(out: OutputStream, request: HttpRequest, response: HttpResponse, keepAlive: Boolean) {
            var body = response.body
            val headers = LinkedHashMap(response.headers)
            // JSON/HTML/JS grandes van comprimidos si el navegador lo acepta.
            if (body is HttpBody.Bytes && response.compressible && body.data.size > 1024 &&
                request.header("accept-encoding")?.contains("gzip") == true
            ) {
                val buf = ByteArrayOutputStream(body.data.size / 3)
                GZIPOutputStream(buf).use { it.write(body.data) }
                body = HttpBody.Bytes(buf.toByteArray())
                headers["Content-Encoding"] = "gzip"
                headers["Vary"] = "Accept-Encoding"
            }
            val sb = StringBuilder()
            sb.append("HTTP/1.1 ").append(response.status).append(' ').append(reason(response.status)).append("\r\n")
            headers.putIfAbsent("Content-Type", "text/plain; charset=utf-8")
            headers["Content-Length"] = body.length.toString()
            headers["Connection"] = if (keepAlive) "keep-alive" else "close"
            headers["X-Content-Type-Options"] = "nosniff"
            for ((k, v) in headers) sb.append(k).append(": ").append(v).append("\r\n")
            sb.append("\r\n")
            out.write(sb.toString().toByteArray(Charsets.ISO_8859_1))
            try {
                if (request.method != "HEAD") body.writeTo(out)
            } finally {
                body.close()
            }
            out.flush()
        }

        private fun reason(status: Int): String = when (status) {
            200 -> "OK"
            204 -> "No Content"
            206 -> "Partial Content"
            304 -> "Not Modified"
            400 -> "Bad Request"
            401 -> "Unauthorized"
            403 -> "Forbidden"
            404 -> "Not Found"
            405 -> "Method Not Allowed"
            416 -> "Range Not Satisfiable"
            429 -> "Too Many Requests"
            else -> if (status >= 500) "Server Error" else "Status"
        }
    }
}

data class HttpRequest(
    val method: String,
    val path: String,
    val query: Map<String, String>,
    /** Claves en minúsculas. */
    val headers: Map<String, String>,
    val body: ByteArray,
    val remoteAddress: String,
) {
    fun header(name: String): String? = headers[name.lowercase(Locale.ROOT)]

    /** Valor de la cookie [name], o null. */
    fun cookie(name: String): String? {
        val raw = header("cookie") ?: return null
        for (part in raw.split(';')) {
            val i = part.indexOf('=')
            if (i > 0 && part.substring(0, i).trim() == name) return part.substring(i + 1).trim()
        }
        return null
    }

    val bodyText: String get() = String(body, Charsets.UTF_8)
}

sealed class HttpBody {
    abstract val length: Long
    abstract fun writeTo(out: OutputStream)
    open fun close() {}

    class Bytes(val data: ByteArray) : HttpBody() {
        override val length: Long get() = data.size.toLong()
        override fun writeTo(out: OutputStream) = out.write(data)
    }

    /** [length] bytes de [input], ya posicionado en el inicio del rango. */
    class Stream(private val input: InputStream, override val length: Long) : HttpBody() {
        override fun writeTo(out: OutputStream) {
            val buf = ByteArray(64 * 1024)
            var left = length
            while (left > 0) {
                val n = input.read(buf, 0, minOf(buf.size.toLong(), left).toInt())
                if (n < 0) break
                out.write(buf, 0, n)
                left -= n
            }
        }

        override fun close() {
            runCatching { input.close() }
        }
    }
}

class HttpResponse(
    val status: Int,
    val body: HttpBody = HttpBody.Bytes(ByteArray(0)),
    val headers: Map<String, String> = emptyMap(),
    val compressible: Boolean = false,
) {
    companion object {
        fun text(status: Int, text: String) =
            HttpResponse(status, HttpBody.Bytes(text.toByteArray()), mapOf("Content-Type" to "text/plain; charset=utf-8"))

        fun json(json: String, status: Int = 200) = HttpResponse(
            status,
            HttpBody.Bytes(json.toByteArray()),
            mapOf("Content-Type" to "application/json; charset=utf-8", "Cache-Control" to "no-store"),
            compressible = true,
        )

        fun bytes(data: ByteArray, contentType: String, headers: Map<String, String> = emptyMap(), compressible: Boolean = false) =
            HttpResponse(200, HttpBody.Bytes(data), mapOf("Content-Type" to contentType) + headers, compressible)
    }
}

/** Rango de bytes pedido por `Range: bytes=a-b`, ya acotado a [0, size). */
data class ByteRange(val start: Long, val endInclusive: Long) {
    val length: Long get() = endInclusive - start + 1

    companion object {
        /**
         * Interpreta un único rango (los navegadores no piden varios para
         * audio). null = sin rango válido → respuesta completa; [UNSATISFIABLE]
         * si empieza más allá del final.
         */
        fun parse(header: String?, size: Long): ByteRange? {
            if (header == null || size <= 0) return null
            val spec = header.trim()
            if (!spec.startsWith("bytes=", ignoreCase = true)) return null
            val first = spec.substring(6).split(',')[0].trim()
            val dash = first.indexOf('-')
            if (dash < 0) return null
            val a = first.substring(0, dash).trim()
            val b = first.substring(dash + 1).trim()
            return if (a.isEmpty()) {
                // Sufijo: los últimos N bytes.
                val n = b.toLongOrNull() ?: return null
                if (n <= 0) return UNSATISFIABLE
                ByteRange(maxOf(0, size - n), size - 1)
            } else {
                val start = a.toLongOrNull() ?: return null
                if (start >= size) return UNSATISFIABLE
                val end = if (b.isEmpty()) size - 1 else (b.toLongOrNull() ?: return null).coerceAtMost(size - 1)
                if (end < start) return null
                ByteRange(start, end)
            }
        }

        val UNSATISFIABLE = ByteRange(-1, -2)
    }
}
