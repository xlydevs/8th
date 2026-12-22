package com.xly.u_8th.data.backup

import com.xly.u_8th.domain.Play
import com.xly.u_8th.domain.PlayCodec
import com.xly.u_8th.domain.Playlist
import com.xly.u_8th.domain.PlaylistCodec
import com.xly.u_8th.util.audioExtensions
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Una canción de la biblioteca exportada. En otro teléfono cambia de
 * identificador, así que viaja con lo necesario para reconocerla.
 */
data class SongRef(
    val path: String,
    val title: String,
    val artist: String? = null,
    val album: String? = null,
    val durationMs: Long = 0,
    /** Ruta dentro de la carpeta de música ("Artista/Disco/01.mp3"), ya saneada. */
    val file: String = "",
    val size: Long = 0,
    /** Nombre de su letra en la copia, sin extensión; vacío si no tiene. */
    val lyrics: String = "",
)

/** Resumen de una copia: va el primero para enseñarlo sin leer el resto. */
data class BackupInfo(
    val createdMs: Long,
    val plays: Int,
    val playlists: Int,
    val songs: Int,
    /** 0 si la copia no lleva la música. */
    val musicFiles: Int = 0,
    val musicBytes: Long = 0,
)

/** Todo menos la música. */
class BackupData(
    val plays: List<Play> = emptyList(),
    val playlists: List<Playlist> = emptyList(),
    val settings: Map<String, String> = emptyMap(),
    val albumOrder: List<String> = emptyList(),
    val songs: List<SongRef> = emptyList(),
    /** Portadas elegidas, por id de playlist (JPEG). */
    val covers: Map<String, ByteArray> = emptyMap(),
    /** Letras por nombre ([SongRef.lyrics]). */
    val lyrics: Map<String, ByteArray> = emptyMap(),
)

/** El archivo elegido no sirve; [message] se enseña tal cual. */
class BackupFormatException(message: String) : IOException(message)

/*
 * La copia es un ZIP corriente: se puede abrir en un ordenador y sacar la
 * música a mano. Orden: resumen, datos y, al final, la música, para poder
 * leerlo de una pasada (con música pesa gigas).
 */

private const val INFO = "8th.txt"
private const val PLAYS = "plays.tsv"
private const val PLAYLISTS = "playlists.txt"
private const val SETTINGS = "settings.txt"
private const val ALBUM_ORDER = "album-order.txt"
private const val SONGS = "songs.tsv"
private const val COVERS = "covers/"
private const val LYRICS = "lyrics/"
private const val MUSIC = "music/"
private const val FORMAT = 1

/** Tope de los datos en memoria: un archivo manipulado no puede llenarla. */
private const val MAX_DATA_BYTES = 128L * 1024 * 1024
private const val BUFFER = 256 * 1024

class BackupWriter(out: OutputStream) : AutoCloseable {
    private val zip = ZipOutputStream(out.buffered(BUFFER))

    fun writeData(info: BackupInfo, data: BackupData) {
        text(
            INFO,
            encodeProperties(
                mapOf(
                    "format" to "$FORMAT", "created" to "${info.createdMs}", "plays" to "${info.plays}",
                    "playlists" to "${info.playlists}", "songs" to "${info.songs}",
                    "musicFiles" to "${info.musicFiles}", "musicBytes" to "${info.musicBytes}",
                ),
            ),
        )
        text(PLAYS, data.plays.joinToString("") { PlayCodec.encode(it) + "\n" })
        text(PLAYLISTS, PlaylistCodec.encode(data.playlists))
        text(SETTINGS, encodeProperties(data.settings))
        text(ALBUM_ORDER, data.albumOrder.joinToString("\n") { it.oneLine() })
        text(SONGS, encodeSongs(data.songs))
        for ((id, jpeg) in data.covers) bytes("$COVERS$id.jpg", jpeg)
        for ((name, lrc) in data.lyrics) bytes("$LYRICS$name.lrc", lrc)
        // El audio ya va comprimido: volver a intentarlo solo tarda más.
        zip.setLevel(Deflater.NO_COMPRESSION)
    }

    /** [onBytes] se llama con cada trozo escrito; puede lanzar para cancelar. */
    fun writeMusic(file: String, input: InputStream, onBytes: (Int) -> Unit) {
        zip.putNextEntry(ZipEntry(MUSIC + file))
        input.copyChunks(zip, onBytes)
        zip.closeEntry()
    }

    private fun text(name: String, content: String) = bytes(name, content.toByteArray())

    private fun bytes(name: String, content: ByteArray) {
        zip.putNextEntry(ZipEntry(name))
        zip.write(content)
        zip.closeEntry()
    }

    override fun close() = zip.close()
}

/** Lee la copia en orden: [readInfo], [readData] y luego [nextMusic] hasta null. */
class BackupReader(input: InputStream) : AutoCloseable {
    private val zip = ZipInputStream(input.buffered(BUFFER))
    private var budget = MAX_DATA_BYTES
    private var pending: ZipEntry? = null

    fun readInfo(): BackupInfo {
        val first = zip.nextEntry
        if (first?.name != INFO) throw BackupFormatException("Ese archivo no es una copia de 8th")
        val p = decodeProperties(text())
        val format = p["format"]?.toIntOrNull() ?: throw BackupFormatException("Ese archivo no es una copia de 8th")
        if (format > FORMAT) throw BackupFormatException("La copia es de una versión más nueva de 8th. Actualiza la app")
        fun number(key: String) = p[key]?.toLongOrNull()?.coerceAtLeast(0) ?: 0
        return BackupInfo(
            createdMs = number("created"),
            plays = number("plays").toInt(),
            playlists = number("playlists").toInt(),
            songs = number("songs").toInt(),
            musicFiles = number("musicFiles").toInt(),
            musicBytes = number("musicBytes"),
        )
    }

    fun readData(): BackupData {
        var plays = emptyList<Play>()
        var playlists = emptyList<Playlist>()
        var settings = emptyMap<String, String>()
        var albumOrder = emptyList<String>()
        var songs = emptyList<SongRef>()
        val covers = LinkedHashMap<String, ByteArray>()
        val lyrics = LinkedHashMap<String, ByteArray>()
        while (true) {
            val entry = zip.nextEntry ?: break
            val name = entry.name
            when {
                name.startsWith(MUSIC) -> {
                    pending = entry
                    break
                }
                name == PLAYS -> plays = text().lineSequence().mapNotNull(PlayCodec::decode).toList()
                name == PLAYLISTS -> playlists = PlaylistCodec.decode(text())
                name == SETTINGS -> settings = decodeProperties(text())
                name == ALBUM_ORDER -> albumOrder = text().lines().filter { it.isNotEmpty() }
                name == SONGS -> songs = decodeSongs(text())
                name.startsWith(COVERS) -> plainName(name, COVERS, ".jpg")?.let { covers[it] = bytes() }
                name.startsWith(LYRICS) -> plainName(name, LYRICS, ".lrc")?.let { lyrics[it] = bytes() }
            }
        }
        return BackupData(plays, playlists, settings, albumOrder, songs, covers, lyrics)
    }

    /** Ruta saneada de la siguiente canción; las entradas raras se saltan. */
    fun nextMusic(): String? {
        while (true) {
            val entry = pending ?: zip.nextEntry ?: return null
            pending = null
            if (entry.isDirectory || !entry.name.startsWith(MUSIC)) continue
            return safeMusicPath(entry.name.removePrefix(MUSIC)) ?: continue
        }
    }

    /** Copia la canción actual. Falla si el archivo está cortado o dañado. */
    fun copyMusic(out: OutputStream?, onBytes: (Int) -> Unit) = zip.copyChunks(out, onBytes)

    private fun text() = bytes().toString(Charsets.UTF_8)

    private fun bytes(): ByteArray {
        val out = ByteArrayOutputStream()
        zip.copyChunks(out) { n ->
            budget -= n
            if (budget < 0) throw BackupFormatException("La copia está dañada")
        }
        return out.toByteArray()
    }

    /** "lyrics/A - B.lrc" -> "A - B"; null si trae carpetas u otra extensión. */
    private fun plainName(entry: String, dir: String, extension: String): String? =
        entry.removePrefix(dir).takeIf { it.endsWith(extension) }?.removeSuffix(extension)
            ?.takeIf { it.isNotEmpty() && it != "." && it != ".." && '/' !in it && '\\' !in it && it.none { c -> c < ' ' } }

    override fun close() = zip.close()
}

private fun InputStream.copyChunks(out: OutputStream?, onBytes: (Int) -> Unit) {
    val buffer = ByteArray(BUFFER)
    while (true) {
        val n = read(buffer)
        if (n < 0) return
        out?.write(buffer, 0, n)
        onBytes(n)
    }
}

private const val MAX_DEPTH = 16
private const val MAX_NAME = 200

/**
 * Ruta relativa segura para crear dentro de la carpeta de música: sin
 * salirse de ella, con nombres válidos en cualquier tarjeta y solo audio.
 */
internal fun safeMusicPath(raw: String): String? {
    val parts = raw.replace('\\', '/').split('/').map { it.trim() }.filter { it.isNotEmpty() && it != "." }
    if (parts.isEmpty() || parts.size > MAX_DEPTH || ".." in parts) return null
    val clean = parts.map { p -> p.map { if (it < ' ' || it == '\u007F' || it in ":*?\"<>|") '_' else it }.joinToString("") }
    val name = clean.last()
    val extension = name.substringAfterLast('.', "")
    if (extension.lowercase() !in audioExtensions || name.length <= extension.length + 1) return null
    val short = if (name.length <= MAX_NAME) name else name.dropLast(extension.length + 1).take(MAX_NAME - extension.length - 1) + "." + extension
    return (clean.dropLast(1).map { it.take(MAX_NAME) } + short).joinToString("/")
}

private fun String.oneLine() = map { if (it < ' ') ' ' else it }.joinToString("")

private fun encodeSong(s: SongRef): String = listOf(
    s.path, s.title, s.artist.orEmpty(), s.album.orEmpty(), s.durationMs.toString(), s.file, s.size.toString(), s.lyrics,
).joinToString("\t") { it.oneLine() }

private fun decodeSong(line: String): SongRef? {
    val f = line.split('\t')
    if (f.size < 8 || f[0].isEmpty()) return null
    return SongRef(
        path = f[0],
        title = f[1],
        artist = f[2].ifEmpty { null },
        album = f[3].ifEmpty { null },
        durationMs = f[4].toLongOrNull() ?: 0,
        file = safeMusicPath(f[5]).orEmpty(),
        size = f[6].toLongOrNull() ?: 0,
        lyrics = f[7],
    )
}

internal fun encodeSongs(songs: List<SongRef>) = songs.joinToString("") { encodeSong(it) + "\n" }
internal fun decodeSongs(text: String) = text.lineSequence().mapNotNull(::decodeSong).toList()

private fun encodeProperties(values: Map<String, String>) =
    values.entries.joinToString("") { (k, v) -> "$k=${v.oneLine()}\n" }

private fun decodeProperties(text: String): Map<String, String> =
    text.lineSequence().filter { '=' in it }.associate { it.substringBefore('=').trim() to it.substringAfter('=').trim() }
