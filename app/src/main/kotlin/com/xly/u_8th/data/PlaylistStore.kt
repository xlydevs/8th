package com.xly.u_8th.data

import com.xly.u_8th.domain.Playlist
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Las playlists, una sola copia para todo el proceso: la pantalla del móvil
 * y la web del portátil editan aquí y ven al momento lo que cambia el otro.
 * Cada cambio se guarda en [Prefs] (en memoria al instante, en disco en
 * segundo plano).
 */
class PlaylistStore(
    initial: List<Playlist>,
    private val persist: (List<Playlist>) -> Unit,
) {
    private val state = MutableStateFlow(initial)
    val playlists: StateFlow<List<Playlist>> = state.asStateFlow()

    val current: List<Playlist> get() = state.value

    /** Aplica [transform] de forma atómica y devuelve el resultado. */
    @Synchronized
    fun update(transform: (List<Playlist>) -> List<Playlist>): List<Playlist> {
        val before = state.value
        val after = transform(before)
        if (after != before) {
            persist(after)
            state.value = after
        }
        return after
    }
}
