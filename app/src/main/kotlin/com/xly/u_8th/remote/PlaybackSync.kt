package com.xly.u_8th.remote

import com.xly.u_8th.domain.Song

/** Estado de reproducción del móvil tal como lo ve la web vinculada. */
data class PlaybackSnapshot(
    val queue: List<Song>,
    val index: Int,
    val label: String,
    val playing: Boolean,
    val shuffle: Boolean,
    /** 0 = sin repetir, 1 = todo, 2 = una (LoopMode.wire). */
    val loop: Int,
    val positionMs: Long,
    val durationMs: Long,
)

/** Órdenes de la web al reproductor del móvil. */
sealed interface PlaybackCommand {
    data object Play : PlaybackCommand
    data object Pause : PlaybackCommand
    data object Next : PlaybackCommand
    data object Prev : PlaybackCommand
    data class Seek(val ms: Long) : PlaybackCommand
    data class Jump(val index: Int) : PlaybackCommand
    data class Queue(val songs: List<Song>, val index: Int, val label: String, val shuffle: Boolean, val autoPlay: Boolean) : PlaybackCommand
    data class AddNext(val songs: List<Song>) : PlaybackCommand
    data class AddEnd(val songs: List<Song>) : PlaybackCommand
    data class Remove(val index: Int) : PlaybackCommand
    data class Move(val from: Int, val to: Int) : PlaybackCommand
    data class Shuffle(val on: Boolean) : PlaybackCommand
    data class Loop(val mode: Int) : PlaybackCommand
    /** La web deja de estar vinculada: el móvil vuelve a sonar. */
    data object Unlink : PlaybackCommand
}

/**
 * Buzón del estado de reproducción para el long-poll de la web. La versión
 * sube con cada cambio "de verdad" (cola, canción, pausa, modos o un salto
 * de posición); el avance normal de la posición solo actualiza la foto.
 */
class PlaybackSync(private val clock: () -> Long = System::currentTimeMillis) {

    private val lock = Object()
    private var version = 0L
    private var snapshot: PlaybackSnapshot? = null
    private var snapshotAt = 0L
    private var rawPositionMs = 0L
    private var staleMs: Long? = null

    fun publish(s: PlaybackSnapshot) {
        synchronized(lock) {
            val now = clock()
            val prev = snapshot
            var s = s
            // Al cambiar de canción la posición llega un instante después: la
            // vieja (idéntica, aún sin actualizar) no vale para la nueva.
            if (prev != null && prev.queue.getOrNull(prev.index)?.path != s.queue.getOrNull(s.index)?.path) {
                staleMs = rawPositionMs
            }
            rawPositionMs = s.positionMs
            if (staleMs != null) {
                if (s.positionMs == staleMs) s = s.copy(positionMs = 0) else staleMs = null
            }
            if (prev == null || structural(prev, s) || jumped(prev, s, now)) {
                version++
                lock.notifyAll()
            }
            snapshot = s
            snapshotAt = now
        }
    }

    /** Espera hasta [timeoutMs] a una versión posterior a [since]. */
    fun await(since: Long, timeoutMs: Long): Triple<Long, PlaybackSnapshot?, Long> {
        synchronized(lock) {
            // El plazo, con reloj real (clock solo mide la posición).
            val deadline = System.nanoTime() + timeoutMs * 1_000_000
            while (version <= since) {
                val left = (deadline - System.nanoTime()) / 1_000_000
                if (left <= 0) break
                lock.wait(left)
            }
            return Triple(version, snapshot, positionNow())
        }
    }

    /** Posición extrapolada al instante actual. */
    private fun positionNow(): Long {
        val s = snapshot ?: return 0
        if (!s.playing) return s.positionMs
        val p = s.positionMs + (clock() - snapshotAt)
        return if (s.durationMs > 0) p.coerceAtMost(s.durationMs) else p
    }

    private fun structural(a: PlaybackSnapshot, b: PlaybackSnapshot) =
        a.index != b.index || a.playing != b.playing || a.shuffle != b.shuffle || a.loop != b.loop ||
            a.label != b.label || (a.queue !== b.queue && (a.queue.size != b.queue.size ||
            a.queue.indices.any { a.queue[it].path != b.queue[it].path }))

    private fun jumped(prev: PlaybackSnapshot, s: PlaybackSnapshot, now: Long): Boolean {
        val expected = if (prev.playing) prev.positionMs + (now - snapshotAt) else prev.positionMs
        return kotlin.math.abs(s.positionMs - expected) > JUMP_MS
    }

    companion object {
        const val JUMP_MS = 2_000L
    }
}
