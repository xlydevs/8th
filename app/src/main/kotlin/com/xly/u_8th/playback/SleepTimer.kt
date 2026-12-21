package com.xly.u_8th.playback

import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Temporizador de apagado. La interfaz lo pone; [PlaybackService] lo cumple. */
sealed interface SleepTimer {
    data object Off : SleepTimer

    /** Pausa al llegar a [endsAt] (SystemClock.elapsedRealtime). */
    data class At(val endsAt: Long) : SleepTimer

    /** Pausa cuando acabe la canción que suena. */
    data object EndOfSong : SleepTimer

    companion object {
        private val _state = MutableStateFlow<SleepTimer>(Off)
        val state: StateFlow<SleepTimer> = _state

        fun set(timer: SleepTimer) {
            _state.value = timer
        }

        fun inMinutes(minutes: Int) = set(At(SystemClock.elapsedRealtime() + minutes * 60_000L))
    }
}
