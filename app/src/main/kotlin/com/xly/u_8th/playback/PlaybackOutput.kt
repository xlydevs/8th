package com.xly.u_8th.playback

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Salida de audio del reproductor. [silent]: un ordenador vinculado está
 * sonando; el móvil sigue la cola en silencio y sin pedir el foco de audio,
 * así otras apps (vídeos, redes) pueden sonar en el móvil mientras tanto.
 */
object PlaybackOutput {
    private val _silent = MutableStateFlow(false)
    val silent: StateFlow<Boolean> = _silent

    fun setSilent(value: Boolean) {
        _silent.value = value
    }

    private val _crossfadeMs = MutableStateFlow(0L)

    /** Duración del fundido entre canciones; 0 = sin crossfade. */
    val crossfadeMs: StateFlow<Long> = _crossfadeMs

    fun setCrossfadeMs(value: Long) {
        _crossfadeMs.value = value.coerceAtLeast(0)
    }
}
