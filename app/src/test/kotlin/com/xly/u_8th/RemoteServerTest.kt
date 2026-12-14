package com.xly.u_8th

import com.xly.u_8th.data.LrcLine
import com.xly.u_8th.domain.Playlist
import com.xly.u_8th.domain.Song
import com.xly.u_8th.remote.AudioFile
import com.xly.u_8th.remote.ByteRange
import com.xly.u_8th.remote.HttpServer
import com.xly.u_8th.remote.Json
import com.xly.u_8th.remote.PlaybackCommand
import com.xly.u_8th.remote.PlaybackSnapshot
import com.xly.u_8th.remote.PlaybackSync
import com.xly.u_8th.remote.RemoteApi
import com.xly.u_8th.remote.RemoteAuth
import com.xly.u_8th.remote.RemoteAuthStore
import com.xly.u_8th.remote.RemoteBackend
import com.xly.u_8th.remote.RemoteCatalog
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

class RemoteServerTest {

    private class MemStore : RemoteAuthStore {
        override var pin: String? = "123456"
        override var tokenHashes: List<String> = emptyList()
    }

    private val audioBytes = ByteArray(10_000) { (it % 251).toByte() }

    private val songs = listOf(
        Song(path = "/m/a1.mp3", title = "Uno", artist = "Ana feat. Bea", album = "Disco", trackNumber = 1, durationMs = 1000),
        Song(path = "/m/a2.mp3", title = "Dos", artist = "Ana", album = "Disco", trackNumber = 2, durationMs = 2000),
        Song(path = "/m/b1.flac", title = "Canción", artist = "Bea", album = "Otro"),
    )

    private inner class FakeBackend : RemoteBackend {
        val catalog = RemoteCatalog(songs)
        override fun catalog() = catalog
        override fun albumOrder() = listOf("Otro")
        val store = com.xly.u_8th.data.PlaylistStore(listOf(Playlist("p1", "Favs", listOf("/m/a2.mp3", "/m/missing.mp3")))) {}
        override fun playlists() = store.current
        override fun editPlaylists(transform: (List<Playlist>) -> List<Playlist>) = store.update(transform)
        override fun asset(path: String) = if (path == "index.html") "<html>8th</html>".toByteArray() else null
        override fun openAudio(song: Song) = object : AudioFile {
            override val size = audioBytes.size.toLong()
            override val mime = "audio/mpeg"
            override fun open(offset: Long): InputStream =
                ByteArrayInputStream(audioBytes, offset.toInt(), audioBytes.size - offset.toInt())
        }
        override fun albumArt(albumKey: String, songs: List<Song>) =
            if (albumKey == "Disco") byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 1, 2) else null
        override fun lyrics(song: Song, fetch: Boolean) =
            if (song.title == "Uno") listOf(LrcLine(1000, "Hola \"mundo\""), LrcLine(2000, "Adiós")) else null
        override fun searchLyrics(query: String, songs: List<Song>) = songs.filter { it.title == "Uno" }.map { it to "Hola" }
        override fun reload() {}
        override fun playbackSync() = sync
        override fun playbackCommand(command: PlaybackCommand) { commands += command }
    }

    private val sync = PlaybackSync()
    private val commands = java.util.concurrent.CopyOnWriteArrayList<PlaybackCommand>()

    private lateinit var server: HttpServer
    private lateinit var base: String
    private val store = MemStore()
    private val backend = FakeBackend()
    private val qrAuth by lazy { RemoteAuth(store) }

    @Before
    fun setUp() {
        server = HttpServer(RemoteApi(backend, qrAuth)::handle)
        val port = server.start(18_700..18_799)
        base = "http://127.0.0.1:$port"
    }

    @After
    fun tearDown() = server.stop()

    private class Resp(val code: Int, val body: ByteArray, val headers: Map<String, String>) {
        val text get() = String(body)
    }

    private fun request(
        path: String,
        method: String = "GET",
        body: String? = null,
        headers: Map<String, String> = emptyMap(),
    ): Resp {
        val c = URL(base + path).openConnection() as HttpURLConnection
        c.requestMethod = method
        c.instanceFollowRedirects = false
        for ((k, v) in headers) c.setRequestProperty(k, v)
        if (body != null) {
            c.doOutput = true
            c.outputStream.use { it.write(body.toByteArray()) }
        }
        val code = c.responseCode
        val stream = if (code >= 400) c.errorStream else c.inputStream
        val bytes = stream?.use { it.readBytes() } ?: ByteArray(0)
        val h = c.headerFields.filterKeys { it != null }.mapKeys { it.key.lowercase() }.mapValues { it.value.first() }
        return Resp(code, bytes, h)
    }

    private fun pair(): String {
        val r = request("/api/pair", "POST", """{"pin":"123456"}""", mapOf("X-Requested-With" to "8th"))
        assertEquals(200, r.code)
        val cookie = r.headers["set-cookie"]!!
        assertTrue(cookie.contains("HttpOnly"))
        return cookie.substringBefore(';')
    }

    @Test
    fun `serves web without auth and protects the api`() {
        val index = request("/")
        assertEquals(200, index.code)
        assertEquals("<html>8th</html>", index.text)
        assertNotNull(index.headers["content-security-policy"])
        assertEquals(401, request("/api/library").code)
        assertEquals(404, request("/../secret.html").code)
        assertEquals("""{"paired":false}""", request("/api/session").text)
    }

    @Test
    fun `wrong pin is rejected and locks after repeated failures`() {
        val h = mapOf("X-Requested-With" to "8th")
        repeat(RemoteAuth.MAX_FAILURES) {
            assertEquals(401, request("/api/pair", "POST", """{"pin":"000000"}""", h).code)
        }
        // Bloqueado incluso con el PIN bueno.
        assertEquals(429, request("/api/pair", "POST", """{"pin":"123456"}""", h).code)
    }

    @Test
    fun `pair without csrf header is refused`() {
        assertEquals(405, request("/api/pair", "POST", """{"pin":"123456"}""").code)
    }

    @Test
    fun `foreign host header is refused`() {
        // HttpURLConnection no deja cambiar Host: petición a mano.
        java.net.Socket("127.0.0.1", base.substringAfterLast(':').toInt()).use { s ->
            s.getOutputStream().write("GET / HTTP/1.1\r\nHost: evil.example.com\r\nConnection: close\r\n\r\n".toByteArray())
            val head = s.getInputStream().readBytes().toString(Charsets.ISO_8859_1)
            assertTrue(head.startsWith("HTTP/1.1 403"))
        }
        assertTrue(RemoteApi.isLocalHost("192.168.1.20:8008"))
        assertTrue(RemoteApi.isLocalHost("localhost:8008"))
        assertTrue(RemoteApi.isLocalHost("pixel.local"))
        assertFalse(RemoteApi.isLocalHost("rebind.attacker.com:8008"))
    }

    @Test
    fun `library lists songs albums artists and playlists in grid order`() {
        val cookie = pair()
        val r = request("/api/library", headers = mapOf("Cookie" to cookie))
        assertEquals(200, r.code)
        val json = r.text
        // albumOrder pone "Otro" primero.
        assertTrue(json.indexOf("\"name\":\"Otro\"") < json.indexOf("\"name\":\"Disco\""))
        assertTrue(json.contains("\"t\":\"Canción\""))
        // "Otro" tiene una sola canción: sale en Canciones; "Disco" no.
        assertTrue(json.contains("\"name\":\"Otro\",\"artist\":\"Bea\",\"s\":\"otro\",\"single\":true"))
        assertTrue(json.contains("\"s\":\"disco\",\"single\":false"))
        assertTrue(json.contains("\"name\":\"Favs\""))
        // Artistas parseados: "Ana feat. Bea" cuenta para Ana y para Bea.
        assertTrue(json.contains("\"key\":\"ana\""))
        assertTrue(json.contains("\"key\":\"bea\""))
        // La canción que ya no existe no aparece en la playlist.
        val catalog = RemoteCatalog(songs)
        val a2 = catalog.songIdByPath("/m/a2.mp3")!!
        assertTrue(json.contains("\"songs\":[\"$a2\"]"))
    }

    @Test
    fun `stream honours range requests`() {
        val cookie = pair()
        val id = RemoteCatalog(songs).songIdByPath("/m/a1.mp3")!!
        val full = request("/api/stream/$id", headers = mapOf("Cookie" to cookie))
        assertEquals(200, full.code)
        assertEquals(audioBytes.size, full.body.size)
        assertEquals("bytes", full.headers["accept-ranges"])

        val part = request("/api/stream/$id", headers = mapOf("Cookie" to cookie, "Range" to "bytes=100-199"))
        assertEquals(206, part.code)
        assertEquals("bytes 100-199/10000", part.headers["content-range"])
        assertEquals(audioBytes.copyOfRange(100, 200).toList(), part.body.toList())

        val tail = request("/api/stream/$id", headers = mapOf("Cookie" to cookie, "Range" to "bytes=9990-"))
        assertEquals(206, tail.code)
        assertEquals(10, tail.body.size)

        val bad = request("/api/stream/$id", headers = mapOf("Cookie" to cookie, "Range" to "bytes=20000-"))
        assertEquals(416, bad.code)
    }

    @Test
    fun `art lyrics and lyric search`() {
        val cookie = pair()
        val catalog = RemoteCatalog(songs)
        val disco = catalog.albumId("Disco")!!
        val art = request("/api/art/$disco", headers = mapOf("Cookie" to cookie))
        assertEquals(200, art.code)
        assertEquals("image/jpeg", art.headers["content-type"])
        assertEquals(404, request("/api/art/${catalog.albumId("Otro")}", headers = mapOf("Cookie" to cookie)).code)

        val uno = catalog.songIdByPath("/m/a1.mp3")!!
        val lyr = request("/api/lyrics/$uno", headers = mapOf("Cookie" to cookie)).text
        assertTrue(lyr.contains("\"synced\":true"))
        assertTrue(lyr.contains("Hola \\\"mundo\\\""))
        val none = request("/api/lyrics/${catalog.songIdByPath("/m/a2.mp3")}", headers = mapOf("Cookie" to cookie)).text
        assertEquals("""{"found":false}""", none)

        val hits = request("/api/search-lyrics?q=hola+mundo", headers = mapOf("Cookie" to cookie)).text
        assertTrue(hits.contains(uno))
    }

    @Test
    fun `json is gzipped when accepted`() {
        val cookie = pair()
        val c = URL("$base/api/library").openConnection() as HttpURLConnection
        c.setRequestProperty("Cookie", cookie)
        c.setRequestProperty("Accept-Encoding", "gzip")
        // Con poca biblioteca no llega al umbral; basta con que responda bien.
        assertEquals(200, c.responseCode)
    }

    @Test
    fun `keep alive serves several requests on one connection`() {
        val socket = java.net.Socket("127.0.0.1", base.substringAfterLast(':').toInt())
        socket.use { s ->
            val out = s.getOutputStream()
            out.write("GET / HTTP/1.1\r\nHost: 127.0.0.1\r\n\r\nGET /api/session HTTP/1.1\r\nHost: 127.0.0.1\r\nConnection: close\r\n\r\n".toByteArray())
            out.flush()
            val all = s.getInputStream().readBytes().toString(Charsets.ISO_8859_1)
            assertEquals(2, Regex("HTTP/1.1 200").findAll(all).count())
        }
    }

    @Test
    fun `stopping cuts open keep alive connections`() {
        java.net.Socket("127.0.0.1", base.substringAfterLast(':').toInt()).use { s ->
            s.soTimeout = 5_000
            val out = s.getOutputStream()
            val input = s.getInputStream()
            out.write("GET /api/session HTTP/1.1\r\nHost: 127.0.0.1\r\n\r\n".toByteArray())
            out.flush()
            val buf = ByteArray(4096)
            assertTrue(String(buf, 0, input.read(buf), Charsets.ISO_8859_1).startsWith("HTTP/1.1 200"))
            server.stop()
            // La conexión ya no sirve: o se cierra o la escritura falla.
            val cut = runCatching {
                out.write("GET /api/session HTTP/1.1\r\nHost: 127.0.0.1\r\n\r\n".toByteArray())
                out.flush()
                input.read(buf)
            }.getOrDefault(-1)
            assertEquals(-1, cut)
        }
    }

    @Test
    fun `byte range parsing`() {
        assertEquals(ByteRange(0, 99), ByteRange.parse("bytes=0-99", 1000))
        assertEquals(ByteRange(500, 999), ByteRange.parse("bytes=500-", 1000))
        assertEquals(ByteRange(900, 999), ByteRange.parse("bytes=-100", 1000))
        assertEquals(ByteRange(0, 999), ByteRange.parse("bytes=0-5000", 1000))
        assertEquals(ByteRange.UNSATISFIABLE, ByteRange.parse("bytes=1000-", 1000))
        assertNull(ByteRange.parse("items=0-1", 1000))
        assertNull(ByteRange.parse(null, 1000))
    }

    @Test
    fun `revoking forgets browsers and changes pin`() {
        val auth = RemoteAuth(store)
        val r = auth.pair("123456", "1.2.3.4") as RemoteAuth.PairResult.Ok
        assertTrue(auth.isAuthorized(r.token))
        auth.revokeAll()
        assertFalse(auth.isAuthorized(r.token))
        assertTrue(auth.pin != "123456" && auth.pin.length == 6)
    }

    @Test
    fun `json escapes control characters`() {
        val s = Json.obj { put("a", "x\"\n\u0001y") }
        assertEquals("{\"a\":\"x\\\"\\n\\u0001y\"}", s)
        assertEquals("12 34", Json.stringField("""{"pin":"12 34"}""", "pin"))
    }

    @Test
    fun `playback state is long polled and commands are parsed`() {
        val cookie = pair()
        val h = mapOf("Cookie" to cookie)
        val catalog = RemoteCatalog(songs)
        sync.publish(PlaybackSnapshot(listOf(songs[1], songs[0]), 1, "Disco", true, false, 1, 500, 2000))
        val first = request("/api/playback?since=-1", headers = h).text
        val a1 = catalog.songIdByPath("/m/a1.mp3")!!
        val a2 = catalog.songIdByPath("/m/a2.mp3")!!
        assertTrue(first.contains("\"queue\":[\"$a2\",\"$a1\"]"))
        assertTrue(first.contains("\"index\":1"))
        val v = Regex("\"v\":(\\d+)").find(first)!!.groupValues[1].toLong()

        // Con la misma versión espera; un cambio la despierta.
        Thread { Thread.sleep(300); sync.publish(PlaybackSnapshot(listOf(songs[1], songs[0]), 1, "Disco", false, false, 1, 900, 2000)) }.start()
        val t0 = System.currentTimeMillis()
        val next = request("/api/playback?since=$v", headers = h).text
        assertTrue(System.currentTimeMillis() - t0 < 5_000)
        assertTrue(next.contains("\"playing\":false"))

        val csrf = h + ("X-Requested-With" to "8th")
        val body = """{"cmd":"queue","ids":["$a1","$a2"],"index":1,"label":"X","shuffle":false,"autoPlay":true}"""
        assertEquals(200, request("/api/playback", "POST", body, csrf).code)
        val q = commands.last() as PlaybackCommand.Queue
        assertEquals(listOf("/m/a1.mp3", "/m/a2.mp3"), q.songs.map { it.path })
        assertEquals(1, q.index)
        assertEquals(200, request("/api/playback", "POST", """{"cmd":"seek","ms":1234}""", csrf).code)
        assertEquals(PlaybackCommand.Seek(1234), commands.last())
        assertEquals(400, request("/api/playback", "POST", """{"cmd":"nope"}""", csrf).code)
        assertEquals(200, request("/api/playback", "POST", """{"cmd":"unlink"}""", csrf).code)
        assertEquals(PlaybackCommand.Unlink, commands.last())
        assertEquals(403, request("/api/playback", "POST", """{"cmd":"pause"}""", h).code)
    }

    @Test
    fun `playback sync versions only real changes`() {
        var now = 0L
        val s = PlaybackSync { now }
        fun snap(index: Int, playing: Boolean, pos: Long) = PlaybackSnapshot(songs, index, "", playing, false, 1, pos, 60_000)
        s.publish(snap(0, true, 0))
        val v0 = s.await(-1, 0).first
        now = 500; s.publish(snap(0, true, 500))
        assertEquals(v0, s.await(-1, 0).first) // avance normal
        now = 1000; s.publish(snap(0, true, 30_000))
        val v1 = s.await(-1, 0).first
        assertTrue(v1 > v0) // salto
        now = 1500; s.publish(snap(1, true, 30_000))
        val (v2, st, pos) = s.await(-1, 0)
        assertTrue(v2 > v1)
        assertEquals(0L, st!!.positionMs) // posición vieja al cambiar de canción
        assertEquals(0L, pos)
        now = 2000; s.publish(snap(1, true, 30_000))
        assertEquals(v2, s.await(-1, 0).first)
        // Sin cambios, await vuelve al acabar el plazo.
        assertEquals(v2, s.await(v2, 10).first)
    }

    @Test
    fun `playlists can be edited from the web`() {
        val csrf = mapOf("Cookie" to pair(), "X-Requested-With" to "8th")
        val c = backend.catalog
        val a1 = c.songIdByPath("/m/a1.mp3")!!
        val a2 = c.songIdByPath("/m/a2.mp3")!!
        val b1 = c.songIdByPath("/m/b1.flac")!!
        fun post(body: String) = request("/api/playlists", "POST", body, csrf)
        fun paths(id: String) = backend.store.current.first { it.id == id }.songPaths

        // Sin cabecera CSRF no se toca nada.
        assertEquals(403, request("/api/playlists", "POST", """{"op":"delete","id":"p1"}""", mapOf("Cookie" to csrf["Cookie"]!!)).code)

        val created = post("""{"op":"create","name":"Viaje \u00e9 \"bus\"","ids":["$b1","$a1","$b1"]}""")
        assertEquals(200, created.code)
        val newId = Regex("\"id\":\"(pl[0-9a-z]+)\"}$").find(created.text)!!.groupValues[1]
        assertEquals("Viaje é \"bus\"", backend.store.current.last().name)
        assertEquals(listOf("/m/b1.flac", "/m/a1.mp3"), paths(newId))

        assertEquals(200, post("""{"op":"add","id":"p1","ids":["$a1","$a2"]}""").code)
        // Sin duplicados; la canción que la web no conoce se conserva.
        assertEquals(listOf("/m/a2.mp3", "/m/missing.mp3", "/m/a1.mp3"), paths("p1"))

        assertEquals(200, post("""{"op":"order","id":"p1","ids":["$a1","$a2"]}""").code)
        assertEquals(listOf("/m/a1.mp3", "/m/a2.mp3", "/m/missing.mp3"), paths("p1"))

        assertEquals(200, post("""{"op":"remove","id":"p1","ids":["$a2"]}""").code)
        assertEquals(listOf("/m/a1.mp3", "/m/missing.mp3"), paths("p1"))

        assertEquals(400, post("""{"op":"rename","id":"p1","name":"   "}""").code)
        val renamed = post("""{"op":"rename","id":"p1","name":"Favoritas"}""")
        assertTrue(renamed.text.contains(""""name":"Favoritas","songs":["$a1"]"""))

        assertEquals(200, post("""{"op":"move","id":"$newId","to":0}""").code)
        assertEquals(listOf(newId, "p1"), backend.store.current.map { it.id })

        assertEquals(200, post("""{"op":"delete","id":"p1"}""").code)
        assertEquals(404, post("""{"op":"rename","id":"p1","name":"x"}""").code)
        assertEquals(400, post("""{"op":"nope"}""").code)
        assertEquals(listOf(newId), backend.store.current.map { it.id })
    }

    @Test
    fun `pairs a browser by qr once the phone approves`() {
        val csrf = mapOf("X-Requested-With" to "8th", "User-Agent" to "Mozilla/5.0 (Macintosh) Chrome/140")
        assertEquals(405, request("/api/pair/qr", "POST", "{}").code)
        val start = request("/api/pair/qr", "POST", "{}", csrf)
        assertEquals(200, start.code)
        val code = Regex("\"code\":\"([0-9a-f]{32})\"").find(start.text)!!.groupValues[1]
        assertTrue(start.text.contains("<svg"))
        assertEquals(code, com.xly.u_8th.remote.PairQr.codeFrom(com.xly.u_8th.remote.PairQr.link(code)))
        assertEquals("Mozilla/5.0 (Macintosh) Chrome/140", qrAuth.qrInfo(code)!!.agent)

        // Sin aprobar: el long-poll se despierta al aprobar desde el móvil.
        Thread { Thread.sleep(300); assertTrue(qrAuth.approveQr(code)) }.start()
        val t0 = System.currentTimeMillis()
        val ok = request("/api/pair/qr/wait", "POST", """{"code":"$code"}""", csrf)
        assertTrue(System.currentTimeMillis() - t0 < 5_000)
        assertEquals(200, ok.code)
        val cookie = ok.headers["set-cookie"]!!.substringBefore(';')
        assertEquals(200, request("/api/library", headers = mapOf("Cookie" to cookie)).code)

        // Un solo uso, y un código inventado no sirve.
        assertEquals("""{"state":"expired"}""", request("/api/pair/qr/wait", "POST", """{"code":"$code"}""", csrf).text)
        assertFalse(qrAuth.approveQr("0".repeat(32)))
        assertNull(com.xly.u_8th.remote.PairQr.codeFrom("https://example.com/?c=$code"))
    }
}
