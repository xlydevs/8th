package com.xly.u_8th.remote

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.net.toUri
import com.xly.u_8th.EighthApplication
import com.xly.u_8th.R
import com.xly.u_8th.data.AlbumArtExtractor
import com.xly.u_8th.data.AlbumGrouper
import com.xly.u_8th.data.Artists
import com.xly.u_8th.data.LrcLine
import com.xly.u_8th.domain.Playlist
import com.xly.u_8th.domain.Song
import kotlinx.coroutines.runBlocking
import java.io.File
import java.io.FileInputStream
import java.io.InputStream

/**
 * Biblioteca que ve la web. La app la publica al cargar (la misma que se ve
 * en pantalla); si el servidor arranca sin que la UI la haya cargado, la lee
 * de la carpeta guardada.
 */
object RemoteLibrary {

    private class Source(val songs: List<Song>, val grouped: Map<String, List<Song>>)

    @Volatile
    private var source: Source? = null

    @Volatile
    private var cached: RemoteCatalog? = null

    /** Barato: el catálogo (ids, índices) solo se construye si la web lo pide. */
    fun publish(songs: List<Song>, grouped: Map<String, List<Song>>) {
        source = Source(songs, grouped)
        cached = null
    }

    val hasLibrary: Boolean get() = source != null

    @Synchronized
    fun catalog(): RemoteCatalog {
        cached?.let { return it }
        val s = source ?: return RemoteCatalog.EMPTY
        return RemoteCatalog(s.songs, s.grouped).also { cached = it }
    }

    suspend fun loadFromDisk(app: EighthApplication) {
        val songs = app.libraryRepository.restoreSongs() ?: return
        publish(songs, AlbumGrouper.groupByAlbum(songs))
    }
}

/** [RemoteBackend] sobre los repositorios de la app. Se llama desde hilos del servidor. */
class AndroidRemoteBackend(
    private val context: Context,
    private val onActivity: (String) -> Unit,
) : RemoteBackend {

    private val app = EighthApplication.get(context)
    private val artExtractor = AlbumArtExtractor(context)

    override fun catalog(): RemoteCatalog {
        if (!RemoteLibrary.hasLibrary) runBlocking { RemoteLibrary.loadFromDisk(app) }
        return RemoteLibrary.catalog()
    }

    override fun albumOrder(): List<String> = app.prefs.getAlbumOrder()

    override fun playlists(): List<Playlist> = app.playlistStore.current

    override fun editPlaylists(transform: (List<Playlist>) -> List<Playlist>): List<Playlist> {
        val before = app.playlistStore.current.mapTo(HashSet()) { it.id }
        val after = app.playlistStore.update(transform)
        // Borrada desde la web: fuera también su portada propia.
        for (gone in before - after.mapTo(HashSet()) { it.id }) runCatching { app.playlistCovers.delete(gone) }
        return after
    }

    override fun asset(path: String): ByteArray? = try {
        if (path == "logo.png") {
            context.resources.openRawResource(R.raw.logo_disc).use { it.readBytes() }
        } else {
            context.assets.open("web/$path").use { it.readBytes() }
        }
    } catch (_: Exception) {
        null
    }

    override fun openAudio(song: Song): AudioFile? {
        val uriString = song.playbackUriString
        val name = song.filePath ?: song.path
        return if (uriString.startsWith("content://")) {
            val uri = uriString.toUri()
            val size = contentSize(uri) ?: return null
            val mime = mimeFor(name) ?: context.contentResolver.getType(uri)?.takeIf { it.startsWith("audio/") } ?: "audio/mpeg"
            object : AudioFile {
                override val size = size
                override val mime = mime
                override fun open(offset: Long): InputStream {
                    val pfd = context.contentResolver.openFileDescriptor(uri, "r")
                        ?: throw java.io.FileNotFoundException(uriString)
                    val stream = android.os.ParcelFileDescriptor.AutoCloseInputStream(pfd)
                    if (offset > 0) stream.channel.position(offset)
                    return stream
                }
            }
        } else {
            val file = File(Uri.parse(uriString).path ?: return null)
            if (!file.isFile) return null
            object : AudioFile {
                override val size = file.length()
                override val mime = mimeFor(file.name) ?: "audio/mpeg"
                override fun open(offset: Long): InputStream =
                    FileInputStream(file).also { if (offset > 0) it.channel.position(offset) }
            }
        }
    }

    private fun contentSize(uri: Uri): Long? {
        try {
            context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                if (pfd.statSize > 0) return pfd.statSize
            }
        } catch (_: Exception) {
            return null
        }
        return try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst() && !c.isNull(0)) c.getLong(0).takeIf { it > 0 } else null
            }
        } catch (_: Exception) {
            null
        }
    }

    override fun albumArt(albumKey: String, songs: List<Song>): ByteArray? {
        songs.firstNotNullOfOrNull { it.albumArt }?.let { return it }
        val artist = Artists.albumArtistFor(songs)
        return runBlocking {
            app.artCache.loadCachedAlbumArt(albumKey, artist)
                ?: artExtractor.extract(songs) { false }?.also { app.artCache.cacheAlbumArt(albumKey, it, artist) }
        }
    }

    override fun albumThumb(albumKey: String, songs: List<Song>, size: Int): ByteArray? {
        val full = albumArt(albumKey, songs) ?: return null
        val cacheKey = "$albumKey\u0000$size\u0000${full.size}"
        thumbs.get(cacheKey)?.let { return it }
        val thumb = scaleArt(full, size) ?: return full
        thumbs.put(cacheKey, thumb)
        return thumb
    }

    override fun lyrics(song: Song, fetch: Boolean): List<LrcLine>? = runBlocking {
        val repo = app.lyricsRepository
        repo.loadLrc(song) ?: if (fetch && repo.fetchAndSave(song, interactive = true)) repo.loadLrc(song) else null
    }

    override fun searchLyrics(query: String, songs: List<Song>): List<Pair<Song, String>> =
        runBlocking { app.lyricsRepository.searchLyrics(query, songs) }

    override fun reload() = runBlocking { RemoteLibrary.loadFromDisk(app) }

    override fun playbackSync(): PlaybackSync {
        RemotePlayback.touch()
        return RemotePlayback.sync
    }

    override fun playbackCommand(command: PlaybackCommand) = RemotePlayback.execute(app, command)

    override fun extraRoute(req: HttpRequest): HttpResponse? = RemoteExtensions.route?.invoke(req)

    override fun onClientActivity(remote: String) = onActivity(remote)

    companion object {
        /** Miniaturas ya escaladas (bytes JPEG), compartidas entre peticiones. */
        private val thumbs = object : android.util.LruCache<String, ByteArray>(24 * 1024 * 1024) {
            override fun sizeOf(key: String, value: ByteArray) = value.size
        }

        /** Reduce la portada a [size] px de lado mayor; null si no hace falta o no se puede. */
        fun scaleArt(bytes: ByteArray, size: Int): ByteArray? {
            val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
            android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            val w = bounds.outWidth
            val h = bounds.outHeight
            if (w <= 0 || h <= 0 || maxOf(w, h) <= size) return null
            var sample = 1
            while (maxOf(w, h) / (sample * 2) >= size) sample *= 2
            val decoded = android.graphics.BitmapFactory.decodeByteArray(
                bytes, 0, bytes.size,
                android.graphics.BitmapFactory.Options().apply { inSampleSize = sample },
            ) ?: return null
            val scale = size.toFloat() / maxOf(decoded.width, decoded.height)
            val scaled = if (scale < 1f) {
                android.graphics.Bitmap.createScaledBitmap(
                    decoded, (decoded.width * scale).toInt().coerceAtLeast(1), (decoded.height * scale).toInt().coerceAtLeast(1), true,
                )
            } else {
                decoded
            }
            val out = java.io.ByteArrayOutputStream()
            scaled.compress(android.graphics.Bitmap.CompressFormat.JPEG, 86, out)
            if (scaled !== decoded) scaled.recycle()
            decoded.recycle()
            return out.toByteArray()
        }

        fun mimeFor(name: String): String? = when (name.substringAfterLast('.', "").lowercase()) {
            "mp3" -> "audio/mpeg"
            "m4a", "mp4" -> "audio/mp4"
            "aac" -> "audio/aac"
            "flac" -> "audio/flac"
            "ogg", "opus" -> "audio/ogg"
            "wav" -> "audio/wav"
            "wma" -> "audio/x-ms-wma"
            else -> null
        }
    }
}
