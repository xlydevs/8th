package com.xly.u_8th.remote

import com.xly.u_8th.EighthApplication
import com.xly.u_8th.domain.LoopMode
import com.xly.u_8th.playback.PlaybackOutput
import com.xly.u_8th.playback.PlayerBus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Puente entre el reproductor del móvil y la web vinculada: publica el
 * [PlayerBus] en [sync] mientras el servidor está activo y ejecuta las
 * órdenes que llegan de la web, en orden.
 */
object RemotePlayback {

    val sync = PlaybackSync()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val commands = Mutex()
    private var watcher: Job? = null
    private var lease: Job? = null

    /** Última vez que una web vinculada preguntó por el estado (long-poll). */
    @Volatile
    private var lastSeenMs = 0L

    /**
     * Cada consulta de la web vinculada renueva el "préstamo": mientras dura,
     * el móvil reproduce en silencio. Si la web desaparece sin avisar (pestaña
     * cerrada, WiFi caída), a los [LEASE_MS] vuelve a sonar.
     */
    fun touch() {
        lastSeenMs = System.currentTimeMillis()
        applyLinked(true)
    }

    private fun applyLinked(linked: Boolean) {
        if (PlaybackOutput.silent.value == linked) return
        PlaybackOutput.setSilent(linked)
        RemoteAccess.update { it.copy(linked = linked) }
    }

    fun startWatching() {
        if (watcher?.isActive == true) return
        watcher = scope.launch {
            val transport = combine(PlayerBus.queue, PlayerBus.queueIndex, PlayerBus.queueLabel, PlayerBus.playing) { q, i, l, p ->
                Transport(q, i, l, p)
            }
            val modes = combine(PlayerBus.shuffleEnabled, PlayerBus.loopMode, PlayerBus.positionMs, PlayerBus.durationMs) { s, lm, pos, dur ->
                Modes(s, lm.wire, pos, dur)
            }
            combine(transport, modes) { t, m ->
                PlaybackSnapshot(t.queue, t.index, t.label, t.playing, m.shuffle, m.loop, m.position, m.duration)
            }.collect { sync.publish(it) }
        }
        lease = scope.launch {
            while (isActive) {
                delay(2_000)
                if (PlaybackOutput.silent.value && System.currentTimeMillis() - lastSeenMs > LEASE_MS) applyLinked(false)
            }
        }
    }

    fun stopWatching() {
        watcher?.cancel()
        watcher = null
        lease?.cancel()
        lease = null
        lastSeenMs = 0
        applyLinked(false)
    }

    private const val LEASE_MS = 30_000L

    fun execute(app: EighthApplication, command: PlaybackCommand) {
        if (command == PlaybackCommand.Unlink) {
            lastSeenMs = 0
            applyLinked(false)
            return
        }
        touch()
        val pc = app.playerConnection
        scope.launch {
            commands.withLock {
                try {
                    when (command) {
                        PlaybackCommand.Play -> pc.play()
                        PlaybackCommand.Pause -> pc.pause()
                        PlaybackCommand.Next -> pc.next()
                        PlaybackCommand.Prev -> pc.prev()
                        is PlaybackCommand.Seek -> pc.seekTo(command.ms.coerceAtLeast(0))
                        is PlaybackCommand.Jump -> pc.seekToIndex(command.index)
                        is PlaybackCommand.Queue -> pc.playQueue(
                            command.songs, command.index, command.label,
                            autoPlay = command.autoPlay, shuffled = command.shuffle,
                        )
                        // "A continuación" de varias: de la última a la primera para conservar el orden.
                        is PlaybackCommand.AddNext -> for (s in command.songs.asReversed()) pc.addNext(s)
                        is PlaybackCommand.AddEnd -> for (s in command.songs) pc.addEnd(s)
                        is PlaybackCommand.Remove -> pc.removeAt(command.index)
                        is PlaybackCommand.Move -> pc.move(command.from, command.to)
                        is PlaybackCommand.Shuffle -> if (PlayerBus.shuffleEnabled.value != command.on) pc.setShuffled(command.on)
                        PlaybackCommand.Unlink -> Unit
                        is PlaybackCommand.Loop -> {
                            // El móvil solo sabe ciclar (sin repetir → todo → una).
                            val order = listOf(LoopMode.OFF.wire, LoopMode.ALL.wire, LoopMode.ONE.wire)
                            val from = order.indexOf(PlayerBus.loopMode.value.wire)
                            val steps = (order.indexOf(command.mode) - from + 3) % 3
                            repeat(steps) { pc.cycleLoop() }
                        }
                    }
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // Orden perdida: la web se corrige con el siguiente estado.
                }
            }
        }
    }

    private data class Transport(val queue: List<com.xly.u_8th.domain.Song>, val index: Int, val label: String, val playing: Boolean)
    private data class Modes(val shuffle: Boolean, val loop: Int, val position: Long, val duration: Long)
}
