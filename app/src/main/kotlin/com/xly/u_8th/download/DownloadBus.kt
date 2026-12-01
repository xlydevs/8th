package com.xly.u_8th.download

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

enum class ItemState { QUEUED, DOWNLOADING, CONVERTING, DONE, FAILED, CANCELED;

    val active: Boolean get() = this == QUEUED || this == DOWNLOADING || this == CONVERTING
}

/** Una canción dentro de un enlace. */
data class DownloadItem(
    val id: Long,
    /** Posición en la lista (1-based); 0 si el enlace es una sola canción. */
    val index: Int,
    val title: String,
    val artist: String? = null,
    val state: ItemState = ItemState.QUEUED,
    /** 0..1, o null sin porcentaje (convirtiendo, preparando). */
    val progress: Float? = null,
    val error: String? = null,
)

/** Un enlace pegado: una canción, un álbum o una lista. */
data class DownloadJob(
    val id: Long,
    val url: String,
    val title: String,
    val single: Boolean,
    /** Leyendo qué canciones tiene la lista. */
    val resolving: Boolean = false,
    val items: List<DownloadItem> = emptyList(),
    /** Fallo del enlace entero (lista ilegible, carpeta sin permiso…). */
    val error: String? = null,
) {
    val active: Boolean get() = resolving || items.any { it.state.active }
    val done: Int get() = items.count { it.state == ItemState.DONE }
    val failed: Int get() = items.count { it.state == ItemState.FAILED }

    /** Avance del enlace: canciones terminadas más la parte de las que bajan. */
    val progress: Float
        get() {
            val live = items.filter { it.state != ItemState.CANCELED }
            if (live.isEmpty()) return 0f
            val sum = live.sumOf { i ->
                when (i.state) {
                    ItemState.DONE, ItemState.FAILED -> 1.0
                    ItemState.CONVERTING -> 0.95
                    ItemState.DOWNLOADING -> 0.9 * (i.progress ?: 0f)
                    else -> 0.0
                }
            }
            return (sum / live.size).toFloat()
        }
}

/** Estado de la cola de descargas, para la UI y la web. */
data class DownloadStatus(val jobs: List<DownloadJob> = emptyList()) {
    val running: Boolean get() = jobs.any { it.active }

    /** Avance conjunto de lo que está en marcha (anillo del botón). */
    val progress: Float?
        get() {
            val live = jobs.filter { it.active && !it.resolving }
            if (live.isEmpty()) return null
            return live.map { it.progress }.average().toFloat()
        }
}

sealed interface DownloadEvent {
    /** Hay MP3 nuevos en la carpeta de música: toca releer la biblioteca. */
    data object LibraryChanged : DownloadEvent

    /** Terminó un enlace: [saved] canciones guardadas, [error] si algo falló. */
    data class Finished(val saved: Int, val error: String?) : DownloadEvent
}

/** Puente entre [Downloads] y la UI (mismo proceso). */
object DownloadBus {
    private val _status = MutableStateFlow(DownloadStatus())
    val status: StateFlow<DownloadStatus> = _status.asStateFlow()

    private val _events = MutableSharedFlow<DownloadEvent>(extraBufferCapacity = 16)
    val events: SharedFlow<DownloadEvent> = _events.asSharedFlow()

    internal fun publish(status: DownloadStatus) {
        _status.value = status
    }

    internal fun emit(event: DownloadEvent) {
        _events.tryEmit(event)
    }
}
