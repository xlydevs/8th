package com.xly.u_8th.domain

/**
 * Una escucha. Guarda las etiquetas además de la ruta: las estadísticas
 * siguen valiendo aunque la canción se borre, se mueva o el sistema le
 * cambie el identificador al reindexar.
 */
data class Play(
    /** Inicio (epoch, ms); identifica la escucha. */
    val startedAt: Long,
    /** Tiempo que sonó de verdad: sin pausas ni saltos. */
    val listenedMs: Long,
    val path: String,
    val title: String,
    val artist: String? = null,
    val album: String? = null,
    val durationMs: Long = 0,
) {
    /** Cuenta como reproducción: media canción o 30 s, lo que llegue antes. */
    val counted: Boolean
        get() = listenedMs >= if (durationMs > 0) minOf(COUNT_MS, durationMs / 2) else COUNT_MS

    val tagKey: String get() = tagKey(title, artist, album)

    companion object {
        const val COUNT_MS = 30_000L

        /** Por debajo no se guarda: es pasar canciones buscando otra. */
        const val MIN_MS = 5_000L

        fun tagKey(title: String, artist: String?, album: String?): String =
            listOf(title, artist.orEmpty(), album.orEmpty()).joinToString("\u0000") { it.trim().lowercase() }

        fun of(song: Song, startedAt: Long, listenedMs: Long) = Play(
            startedAt = startedAt,
            listenedMs = listenedMs,
            path = song.path,
            title = song.displayTitle,
            artist = song.artist,
            album = song.album,
            durationMs = song.durationMs ?: 0,
        )
    }
}

/** Una escucha por línea, campos separados por tabuladores. Las líneas rotas se saltan. */
object PlayCodec {
    fun encode(p: Play): String = listOf(
        p.startedAt.toString(), p.listenedMs.toString(), p.durationMs.toString(),
        clean(p.path), clean(p.title), clean(p.artist.orEmpty()), clean(p.album.orEmpty()),
    ).joinToString("\t")

    fun decode(line: String): Play? {
        val f = line.split('\t')
        if (f.size != 7) return null
        return Play(
            startedAt = f[0].toLongOrNull() ?: return null,
            listenedMs = f[1].toLongOrNull()?.takeIf { it >= 0 } ?: return null,
            durationMs = f[2].toLongOrNull() ?: return null,
            path = f[3].ifEmpty { return null },
            title = f[4],
            artist = f[5].ifEmpty { null },
            album = f[6].ifEmpty { null },
        )
    }

    private fun clean(s: String) = s.map { if (it < ' ') ' ' else it }.joinToString("")
}

/**
 * Mide lo que suena de cada canción. Lo alimenta el servicio de
 * reproducción con dos avisos (canción actual, sonando o no) y entrega cada
 * escucha a [onPlay]; puede entregar la misma varias veces (mismo
 * `startedAt`) con más tiempo: vale la última.
 */
class ListenTracker(
    /** Reloj monótono, para medir. */
    private val elapsed: () -> Long,
    /** Hora del día, para fechar. */
    private val now: () -> Long,
    private val onPlay: (Play) -> Unit,
) {
    private var song: Song? = null
    private var startedAt = 0L
    private var accumulated = 0L
    private var runningSince = -1L
    private var reported = 0L

    /** [again]: la misma canción empieza de nuevo (repetir, duplicada en la cola). */
    fun onSong(next: Song?, again: Boolean = false) {
        if (!again && next?.path == song?.path) return
        val wasRunning = runningSince >= 0
        flush()
        song = next
        accumulated = 0
        reported = 0
        startedAt = 0
        runningSince = if (wasRunning && next != null) elapsed().also { startedAt = now() } else -1
    }

    fun onPlaying(playing: Boolean) {
        if (playing == (runningSince >= 0)) return
        if (playing) {
            if (song == null) return
            if (startedAt == 0L) startedAt = now()
            runningSince = elapsed()
        } else {
            flush()
            runningSince = -1
        }
    }

    /** Periódico mientras suena: guarda la escucha en cuanto cuenta como reproducción. */
    fun tick() {
        val s = song ?: return
        val total = total()
        if (reported == 0L && Play.of(s, startedAt, total).counted) report(s, total)
    }

    private fun total() = accumulated + if (runningSince >= 0) elapsed() - runningSince else 0

    fun flush() {
        val s = song ?: return
        accumulated = total()
        if (runningSince >= 0) runningSince = elapsed()
        if (accumulated >= Play.MIN_MS && accumulated > reported) report(s, accumulated)
    }

    private fun report(s: Song, ms: Long) {
        reported = ms
        onPlay(Play.of(s, startedAt, ms))
    }
}
