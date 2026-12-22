package com.xly.u_8th.data.backup

import com.xly.u_8th.domain.Play
import com.xly.u_8th.domain.Playlist
import com.xly.u_8th.domain.Song
import java.io.File
import kotlin.math.abs

/*
 * Canciones de una copia en su nuevo teléfono. Android les da otro
 * identificador, y el viejo puede ser ahora el de otra canción: hasta
 * encontrarlas, sus rutas llevan una marca que no coincide con ninguna.
 */

private const val MARK = "restored:"

internal fun markRestored(path: String): String = if (path.startsWith(MARK)) path else MARK + path

/** Reconoce las canciones de una copia en la biblioteca actual. */
class SongMatcher(songs: Collection<Song>) {
    private val byTags = songs.groupBy { Play.tagKey(it.displayTitle, it.artist, it.album) }
    private val byTitle = songs.groupBy { Play.tagKey(it.displayTitle, it.artist, null) }
    private val byFile = songs.filter { it.filePath != null }.groupBy { fileName(it.filePath!!) }

    fun find(ref: SongRef): Song? {
        val sameTags = byTags[Play.tagKey(ref.title, ref.artist, ref.album)].orEmpty()
        return sameTags.closest(ref)
            // Mismas etiquetas pero otra duración: vale, no hay otra mejor.
            ?: sameTags.firstOrNull()
            ?: byTitle[Play.tagKey(ref.title, ref.artist, null)].orEmpty().closest(ref)
            // Etiquetas editadas después de la copia.
            ?: ref.file.takeIf { it.isNotEmpty() }?.let { byFile[fileName(it)] }.orEmpty().closest(ref)
    }

    /** Ya está en el teléfono: no hace falta copiarla. */
    fun has(ref: SongRef): Boolean = find(ref)?.let { near(it, ref) } == true

    private fun List<Song>.closest(ref: SongRef): Song? =
        filter { near(it, ref) }.let { near ->
            near.firstOrNull { s -> ref.file.isNotEmpty() && s.filePath?.let(::fileName) == fileName(ref.file) } ?: near.firstOrNull()
        }

    private fun near(s: Song, ref: SongRef): Boolean {
        val ms = s.durationMs ?: return false
        return ref.durationMs > 0 && abs(ms - ref.durationMs) <= TOLERANCE_MS
    }

    private fun fileName(path: String) = path.substringAfterLast('/').lowercase()

    private companion object {
        const val TOLERANCE_MS = 3_000L
    }
}

/** Une las playlists de la copia a las de aquí, por id; las de aquí van primero. */
internal fun mergePlaylists(current: List<Playlist>, restored: List<Playlist>): List<Playlist> {
    val marked = restored.map { p -> p.copy(songPaths = p.songPaths.map(::markRestored)) }.associateBy { it.id }
    val ids = current.mapTo(HashSet()) { it.id }
    return current.map { p ->
        marked[p.id]?.let { p.copy(songPaths = (p.songPaths + it.songPaths).distinct()) } ?: p
    } + marked.values.filter { it.id !in ids }
}

/** Cambia las rutas marcadas que ya se conocen ([found]: ruta de la copia -> ruta de aquí). */
internal fun relinkPlaylists(playlists: List<Playlist>, found: Map<String, String>): List<Playlist> =
    playlists.map { p ->
        if (p.songPaths.none { it in found }) p else p.copy(songPaths = p.songPaths.map { found[it] ?: it }.distinct())
    }

/** Lo que espera a que aparezcan sus canciones: en qué playlists están y sus letras. */
class RestoreStash(private val dir: File) {
    private val index = File(dir, "songs.tsv")
    private val lyricsDir = File(dir, "lyrics")

    @Synchronized
    fun pending(): List<SongRef> = if (index.isFile) decodeSongs(index.readText()) else emptyList()

    @Synchronized
    fun add(refs: List<SongRef>, lyrics: Map<String, ByteArray>) {
        lyricsDir.mkdirs()
        for ((name, bytes) in lyrics) File(lyricsDir, "$name.lrc").writeBytes(bytes)
        save((pending() + refs.map { it.copy(path = markRestored(it.path)) }).associateBy { it.path }.values)
    }

    @Synchronized
    fun lyricsOf(ref: SongRef): ByteArray? =
        ref.lyrics.takeIf { it.isNotEmpty() && '/' !in it }?.let { File(lyricsDir, "$it.lrc") }?.takeIf { it.isFile }?.readBytes()

    @Synchronized
    fun resolved(refs: Collection<SongRef>) {
        val gone = refs.mapTo(HashSet()) { it.path }
        val rest = pending().filter { it.path !in gone }
        if (rest.isEmpty()) {
            dir.deleteRecursively()
            return
        }
        save(rest)
        val used = rest.mapTo(HashSet()) { it.lyrics }
        for (ref in refs) if (ref.lyrics.isNotEmpty() && ref.lyrics !in used && '/' !in ref.lyrics) File(lyricsDir, "${ref.lyrics}.lrc").delete()
    }

    private fun save(refs: Collection<SongRef>) {
        dir.mkdirs()
        val tmp = File(dir, "songs.tmp")
        tmp.writeText(encodeSongs(refs.toList()))
        if (!tmp.renameTo(index)) throw java.io.IOException("No se pudo guardar $index")
    }
}
