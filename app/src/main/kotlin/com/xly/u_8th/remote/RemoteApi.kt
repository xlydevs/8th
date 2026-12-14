package com.xly.u_8th.remote

import com.xly.u_8th.data.LrcLine
import com.xly.u_8th.domain.Playlist
import com.xly.u_8th.domain.PlaylistCodec
import com.xly.u_8th.domain.PlaylistEdits
import com.xly.u_8th.domain.Song
import java.io.InputStream

/** Fichero de audio abrible en cualquier posición (para `Range`). */
interface AudioFile {
    val size: Long
    val mime: String
    fun open(offset: Long): InputStream
}

/** Lo que la API necesita del sistema (Android en la app, falsos en tests). */
interface RemoteBackend {
    fun catalog(): RemoteCatalog
    fun albumOrder(): List<String>
    fun playlists(): List<Playlist>
    /** Aplica un cambio a las playlists y devuelve el resultado (null: solo lectura). */
    fun editPlaylists(transform: (List<Playlist>) -> List<Playlist>): List<Playlist>? = null
    fun asset(path: String): ByteArray?
    fun openAudio(song: Song): AudioFile?
    fun albumArt(albumKey: String, songs: List<Song>): ByteArray?
    /** Portada reducida a [size] px de lado (la web pide miniaturas para la rejilla). */
    fun albumThumb(albumKey: String, songs: List<Song>, size: Int): ByteArray? = albumArt(albumKey, songs)
    fun lyrics(song: Song, fetch: Boolean): List<LrcLine>?
    fun searchLyrics(query: String, songs: List<Song>): List<Pair<Song, String>>
    fun reload()
    /** Estado de reproducción del móvil (null: sin vinculación posible). */
    fun playbackSync(): PlaybackSync? = null
    fun playbackCommand(command: PlaybackCommand) {}
    /** Cada petición autenticada: actividad para el estado de la app. */
    fun onClientActivity(remote: String) {}
    /** Rutas /api/ adicionales (ya autenticadas); null = no existe. */
    fun extraRoute(req: HttpRequest): HttpResponse? = null
}

/** Rutas que otras partes de la app añaden a la API (ver [RemoteBackend.extraRoute]). */
object RemoteExtensions {
    @Volatile
    var route: ((HttpRequest) -> HttpResponse?)? = null
}

/**
 * Rutas de la web y de la API. Todo lo que no es la propia web exige la
 * cookie de emparejamiento; las peticiones con un `Host` que no es una IP o
 * un nombre local se rechazan (protección frente a DNS rebinding: otra web
 * abierta en el navegador no puede hablar con el móvil).
 */
class RemoteApi(private val backend: RemoteBackend, private val auth: RemoteAuth) {

    fun handle(req: HttpRequest): HttpResponse {
        if (!isLocalHost(req.header("host"))) return HttpResponse.text(403, "Host no permitido")
        val path = req.path
        if (!path.startsWith("/api/")) return static(req)
        if (path == "/api/session") {
            return HttpResponse.json(Json.obj { put("paired", auth.isAuthorized(req.cookie(COOKIE))) })
        }
        if (path == "/api/pair") return pair(req)
        if (path == "/api/pair/qr") return pairQrStart(req)
        if (path == "/api/pair/qr/wait") return pairQrWait(req)
        if (!auth.isAuthorized(req.cookie(COOKIE))) return HttpResponse.json("""{"error":"unauthorized"}""", 401)
        backend.onClientActivity(req.remoteAddress)
        if (req.method == "POST" && !hasCsrfHeader(req)) return HttpResponse.text(403, "Falta cabecera")
        return when {
            path == "/api/library" -> library()
            path == "/api/playback" && req.method == "GET" -> playbackState(req)
            path == "/api/playback" && req.method == "POST" -> playbackCommand(req.bodyText)
            path.startsWith("/api/art/") -> art(path.removePrefix("/api/art/"), req.query["s"]?.toIntOrNull())
            path.startsWith("/api/stream/") -> stream(req, path.removePrefix("/api/stream/"))
            path.startsWith("/api/lyrics/") -> lyrics(path.removePrefix("/api/lyrics/"), req.query["fetch"] == "1")
            path == "/api/search-lyrics" -> searchLyrics(req.query["q"].orEmpty())
            path == "/api/playlists" && req.method == "POST" -> editPlaylist(req.bodyText)
            path == "/api/reload" && req.method == "POST" -> {
                backend.reload()
                library()
            }
            else -> backend.extraRoute(req) ?: HttpResponse.text(404, "No encontrado")
        }
    }

    private fun static(req: HttpRequest): HttpResponse {
        if (req.method != "GET" && req.method != "HEAD") return HttpResponse.text(405, "Método no permitido")
        val name = when (val p = req.path) {
            "/", "/index.html" -> "index.html"
            else -> p.removePrefix("/")
        }
        // Solo ficheros planos de la carpeta web: nada de rutas con "..".
        if (!STATIC_NAME.matches(name)) return HttpResponse.text(404, "No encontrado")
        val data = backend.asset(name) ?: return HttpResponse.text(404, "No encontrado")
        val type = when (name.substringAfterLast('.')) {
            "html" -> "text/html; charset=utf-8"
            "js" -> "text/javascript; charset=utf-8"
            "css" -> "text/css; charset=utf-8"
            "png" -> "image/png"
            "svg" -> "image/svg+xml"
            else -> "application/octet-stream"
        }
        val headers = mutableMapOf("Cache-Control" to "no-cache")
        if (name == "index.html") headers["Content-Security-Policy"] = CSP
        return HttpResponse.bytes(data, type, headers, compressible = !type.startsWith("image/png"))
    }

    private fun pair(req: HttpRequest): HttpResponse {
        if (req.method != "POST" || !hasCsrfHeader(req)) return HttpResponse.text(405, "Método no permitido")
        val pin = Json.stringField(req.bodyText, "pin").orEmpty()
        return when (val r = auth.pair(pin, req.remoteAddress)) {
            is RemoteAuth.PairResult.Ok -> paired(r.token)
            RemoteAuth.PairResult.WrongPin -> HttpResponse.json("""{"error":"wrong_pin"}""", 401)
            is RemoteAuth.PairResult.Locked -> HttpResponse(
                429,
                HttpBody.Bytes(Json.obj { put("error", "locked"); put("retryAfter", r.retryAfterSec) }.toByteArray()),
                mapOf("Content-Type" to "application/json", "Retry-After" to r.retryAfterSec.toString()),
            )
        }
    }

    private fun paired(token: String) = HttpResponse(
        200,
        HttpBody.Bytes("""{"ok":true}""".toByteArray()),
        mapOf(
            "Content-Type" to "application/json",
            // Un año: el navegador queda emparejado hasta que se revoque desde el móvil.
            "Set-Cookie" to "$COOKIE=$token; Path=/; Max-Age=31536000; HttpOnly; SameSite=Strict",
        ),
    )

    /** Código de un solo uso para la pantalla de emparejamiento, ya dibujado como QR. */
    private fun pairQrStart(req: HttpRequest): HttpResponse {
        if (req.method != "POST" || !hasCsrfHeader(req)) return HttpResponse.text(405, "Método no permitido")
        val code = auth.startQr(req.remoteAddress, req.header("user-agent").orEmpty())
        return HttpResponse.json(
            Json.obj {
                put("code", code)
                put("svg", PairQr.svg(PairQr.link(code)))
                put("ttl", RemoteAuth.QR_TTL_MS / 1000)
            },
        )
    }

    /** Long-poll: responde al aprobarse el código en el móvil, al caducar o a los ~20 s. */
    private fun pairQrWait(req: HttpRequest): HttpResponse {
        if (req.method != "POST" || !hasCsrfHeader(req)) return HttpResponse.text(405, "Método no permitido")
        val code = Json.stringField(req.bodyText, "code").orEmpty()
        return when (val r = auth.awaitQr(code, req.remoteAddress, POLL_MS)) {
            is RemoteAuth.QrPoll.Ok -> paired(r.token)
            RemoteAuth.QrPoll.Pending -> HttpResponse.json("""{"state":"pending"}""")
            RemoteAuth.QrPoll.Expired -> HttpResponse.json("""{"state":"expired"}""")
        }
    }

    private fun library(): HttpResponse {
        val catalog = backend.catalog()
        val sorted = com.xly.u_8th.data.AlbumGrouper.sortedAlbumKeys(catalog.grouped, backend.albumOrder())
        return HttpResponse.json(catalog.libraryJson(sorted, backend.playlists(), System.identityHashCode(catalog).toLong()))
    }

    /**
     * Edición de playlists desde la web. Cuerpo `{op, id?, name?, ids?, to?}`
     * con ids de canción del catálogo; responde las playlists resultantes.
     */
    private fun editPlaylist(body: String): HttpResponse {
        val catalog = backend.catalog()
        val op = Json.stringField(body, "op")
        val id = Json.stringField(body, "id").orEmpty()
        val name = Json.stringField(body, "name").orEmpty()
        val paths = Json.idArrayField(body, "ids").mapNotNull { catalog.song(it)?.path }
        val exists = backend.playlists().any { it.id == id }
        if (op !in PLAYLIST_OPS) return HttpResponse.json("""{"error":"bad_op"}""", 400)
        if (op != "create" && !exists) return HttpResponse.json("""{"error":"not_found"}""", 404)
        val created = if (op == "create") PlaylistEdits.newId() else null
        if (op == "rename" && PlaylistCodec.cleanName(name).isEmpty()) return HttpResponse.json("""{"error":"empty_name"}""", 400)
        val to = Json.longField(body, "to")?.toInt() ?: 0
        val transform: (List<Playlist>) -> List<Playlist> = when (op) {
            "create" -> fun(list) = PlaylistEdits.create(list, created!!, name, paths)
            "rename" -> fun(list) = PlaylistEdits.rename(list, id, name)
            "delete" -> fun(list) = PlaylistEdits.delete(list, id)
            "add" -> fun(list) = PlaylistEdits.add(list, id, paths)
            "remove" -> fun(list) = PlaylistEdits.remove(list, id, paths)
            "order" -> fun(list) = PlaylistEdits.reorder(list, id, paths)
            "move" -> fun(list) = PlaylistEdits.move(list, id, to)
            else -> error("op")
        }
        val result = backend.editPlaylists(transform) ?: return HttpResponse.json("""{"error":"read_only"}""", 405)
        val json = catalog.playlistsJson(result)
        return HttpResponse.json(if (created == null) json else json.dropLast(1) + ""","id":"$created"}""")
    }

    /** Long-poll: responde cuando la versión supera `since` o a los ~20 s. */
    private fun playbackState(req: HttpRequest): HttpResponse {
        val sync = backend.playbackSync() ?: return HttpResponse.json("""{"available":false}""")
        val since = req.query["since"]?.toLongOrNull() ?: -1
        val wait = if (since < 0) 0L else POLL_MS
        val (version, snap, position) = sync.await(since, wait)
        val catalog = backend.catalog()
        return HttpResponse.json(
            Json.obj {
                put("available", true)
                put("v", version)
                if (snap != null) {
                    // Las canciones que la web no conoce se saltan; el índice se recoloca.
                    var index = -1
                    arr("queue") {
                        var n = 0
                        snap.queue.forEachIndexed { i, s ->
                            val id = catalog.songId(s) ?: return@forEachIndexed
                            if (i == snap.index) index = n
                            value(id)
                            n++
                        }
                    }
                    put("index", index)
                    put("label", snap.label)
                    put("playing", snap.playing)
                    put("shuffle", snap.shuffle)
                    put("loop", snap.loop)
                    put("pos", position)
                    put("dur", snap.durationMs)
                }
            },
        )
    }

    private fun playbackCommand(body: String): HttpResponse {
        val catalog = backend.catalog()
        fun songs(field: String) = Json.idArrayField(body, field).mapNotNull { catalog.song(it) }
        fun int(field: String) = Json.longField(body, field)?.toInt() ?: 0
        val cmd = when (Json.stringField(body, "cmd")) {
            "play" -> PlaybackCommand.Play
            "pause" -> PlaybackCommand.Pause
            "next" -> PlaybackCommand.Next
            "prev" -> PlaybackCommand.Prev
            "seek" -> PlaybackCommand.Seek(Json.longField(body, "ms") ?: 0)
            "jump" -> PlaybackCommand.Jump(int("index"))
            "queue" -> {
                val ids = Json.idArrayField(body, "ids")
                val start = ids.getOrNull(int("index"))
                val list = ids.mapNotNull { catalog.song(it) }
                val index = start?.let { id -> list.indexOfFirst { catalog.songId(it) == id } }?.coerceAtLeast(0) ?: 0
                PlaybackCommand.Queue(
                    list, index, Json.stringField(body, "label").orEmpty(),
                    Json.boolField(body, "shuffle") ?: false, Json.boolField(body, "autoPlay") ?: true,
                )
            }
            "addNext" -> PlaybackCommand.AddNext(songs("ids"))
            "addEnd" -> PlaybackCommand.AddEnd(songs("ids"))
            "remove" -> PlaybackCommand.Remove(int("index"))
            "move" -> PlaybackCommand.Move(int("from"), int("to"))
            "shuffle" -> PlaybackCommand.Shuffle(Json.boolField(body, "on") ?: false)
            "loop" -> PlaybackCommand.Loop(int("mode").coerceIn(0, 2))
            "unlink" -> PlaybackCommand.Unlink
            else -> return HttpResponse.json("""{"error":"bad_command"}""", 400)
        }
        if (cmd is PlaybackCommand.Queue && cmd.songs.isEmpty()) return HttpResponse.json("""{"error":"empty"}""", 400)
        backend.playbackCommand(cmd)
        return HttpResponse.json("""{"ok":true}""")
    }

    private fun art(albumId: String, size: Int?): HttpResponse {
        val catalog = backend.catalog()
        val key = catalog.albumKey(albumId) ?: return HttpResponse.text(404, "No encontrado")
        val songs = catalog.grouped[key].orEmpty()
        val bytes = (if (size != null) backend.albumThumb(key, songs, size.coerceIn(32, 1600)) else backend.albumArt(key, songs))
            ?: return HttpResponse.text(404, "Sin portada")
        return HttpResponse.bytes(bytes, imageType(bytes), mapOf("Cache-Control" to "private, max-age=3600"))
    }

    private fun stream(req: HttpRequest, songId: String): HttpResponse {
        val song = backend.catalog().song(songId) ?: return HttpResponse.text(404, "No encontrado")
        val file = backend.openAudio(song) ?: return HttpResponse.text(404, "No se puede abrir")
        val size = file.size
        val base = mapOf(
            "Content-Type" to file.mime,
            "Accept-Ranges" to "bytes",
            "Cache-Control" to "private, max-age=86400",
        )
        val range = ByteRange.parse(req.header("range"), size)
        if (range === ByteRange.UNSATISFIABLE) {
            return HttpResponse(416, headers = base + ("Content-Range" to "bytes */$size"))
        }
        if (range == null) {
            val input = if (req.method == "HEAD") EMPTY_STREAM else file.open(0)
            return HttpResponse(200, HttpBody.Stream(input, size), base)
        }
        val input = if (req.method == "HEAD") EMPTY_STREAM else file.open(range.start)
        return HttpResponse(
            206,
            HttpBody.Stream(input, range.length),
            base + ("Content-Range" to "bytes ${range.start}-${range.endInclusive}/$size"),
        )
    }

    private fun lyrics(songId: String, fetch: Boolean): HttpResponse {
        val song = backend.catalog().song(songId) ?: return HttpResponse.text(404, "No encontrado")
        val lines = backend.lyrics(song, fetch)
        return HttpResponse.json(
            Json.obj {
                if (lines == null) {
                    put("found", false)
                } else {
                    put("found", true)
                    put("synced", lines.any { it.timestampMs > 0 })
                    arr("lines") {
                        for (l in lines) obj {
                            put("t", l.timestampMs)
                            put("x", l.text)
                        }
                    }
                }
            },
        )
    }

    private fun searchLyrics(q: String): HttpResponse {
        val catalog = backend.catalog()
        val hits = if (q.isBlank()) emptyList() else backend.searchLyrics(q, catalog.allSongs().toList())
        return HttpResponse.json(
            Json.obj {
                arr("hits") {
                    for ((song, line) in hits) {
                        val id = catalog.songId(song) ?: continue
                        obj {
                            put("id", id)
                            put("line", line)
                        }
                    }
                }
            },
        )
    }

    companion object {
        const val COOKIE = "eighth_token"
        const val POLL_MS = 20_000L
        private val PLAYLIST_OPS = setOf("create", "rename", "delete", "add", "remove", "order", "move")
        private val STATIC_NAME = Regex("[a-z0-9_-]+\\.(html|js|css|png|svg)")
        // InputStream.nullInputStream() no existe antes de Android 13.
        private val EMPTY_STREAM: InputStream get() = java.io.ByteArrayInputStream(ByteArray(0))

        private const val CSP = "default-src 'self'; img-src 'self' data: blob:; media-src 'self'; " +
            "style-src 'self' 'unsafe-inline'; script-src 'self'; connect-src 'self'; frame-ancestors 'none'"

        /** Las peticiones de la web llevan esta cabecera; un formulario de otra web no puede. */
        private fun hasCsrfHeader(req: HttpRequest) = req.header("x-requested-with") == "8th"

        private val IPV4 = Regex("\\d{1,3}(\\.\\d{1,3}){3}")

        fun isLocalHost(hostHeader: String?): Boolean {
            if (hostHeader.isNullOrBlank()) return false
            val h = hostHeader.trim().lowercase()
            if (h.startsWith("[")) return true // IPv6 literal
            val host = h.substringBefore(':')
            return IPV4.matches(host) || host == "localhost" || host.endsWith(".local")
        }

        fun imageType(bytes: ByteArray): String = when {
            bytes.size > 3 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte() -> "image/jpeg"
            bytes.size > 8 && bytes[0] == 0x89.toByte() && bytes[1] == 'P'.code.toByte() -> "image/png"
            bytes.size > 12 && bytes[8] == 'W'.code.toByte() && bytes[9] == 'E'.code.toByte() -> "image/webp"
            else -> "image/jpeg"
        }
    }
}
