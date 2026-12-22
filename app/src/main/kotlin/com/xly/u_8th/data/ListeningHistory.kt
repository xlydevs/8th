package com.xly.u_8th.data

import com.xly.u_8th.domain.Play
import com.xly.u_8th.domain.PlayCodec
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Historial de escuchas, solo en el teléfono: un archivo de texto al que se
 * añade una línea por escucha. Una escucha que crece (pausa y sigue) se
 * vuelve a escribir con el mismo inicio; al cargar vale la última y el
 * archivo se compacta si hace falta.
 */
class ListeningHistory(private val file: File, private val scope: CoroutineScope) {

    /** Un solo hilo y en orden: la carga va primero y las líneas no se cruzan. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private val disk = Dispatchers.IO.limitedParallelism(1)
    private val state = MutableStateFlow<List<Play>>(emptyList())

    /** De la más antigua a la más reciente. */
    val plays: StateFlow<List<Play>> = state.asStateFlow()

    init {
        scope.launch(disk) { load() }
    }

    private fun load() {
        val lines = runCatching { file.readLines() }.getOrDefault(emptyList())
        val saved = LinkedHashMap<Long, Play>()
        for (line in lines) PlayCodec.decode(line)?.let { saved[it.startedAt] = it }
        state.update { recent -> merge(saved, recent) }
        if (lines.size > saved.size) runCatching { rewrite(saved.values) }
    }

    private fun merge(saved: Map<Long, Play>, recent: List<Play>): List<Play> =
        (saved + recent.associateBy { it.startedAt }).values.sortedBy { it.startedAt }

    private fun rewrite(plays: Collection<Play>): Boolean {
        val tmp = File(file.path + ".tmp")
        tmp.writeText(plays.joinToString("") { PlayCodec.encode(it) + "\n" })
        return tmp.renameTo(file).also { if (!it) tmp.delete() }
    }

    fun record(play: Play) {
        state.update { all ->
            // Casi siempre es la última: se busca desde el final.
            val i = all.indexOfLast { it.startedAt == play.startedAt }
            if (i >= 0) all.toMutableList().also { it[i] = play } else all + play
        }
        scope.launch(disk) { runCatching { file.appendText(PlayCodec.encode(play) + "\n") } }
    }

    /** El historial completo, ya leído del disco. */
    suspend fun snapshot(): List<Play> = withContext(disk) { state.value }

    /** Suma las escuchas de una copia; las que ya estaban se quedan como están. */
    suspend fun import(plays: List<Play>) = withContext(disk) {
        if (plays.isEmpty()) return@withContext
        state.update { here -> merge(plays.associateBy { it.startedAt }, here) }
        if (!rewrite(state.value)) throw IOException("no se pudo guardar el historial")
    }

    fun clear() {
        val until = System.currentTimeMillis()
        fun forget() = state.update { all -> all.filter { it.startedAt > until } }
        forget()
        scope.launch(disk) {
            file.delete()
            // Otra vez: la carga inicial pudo terminar entre medias.
            forget()
        }
    }
}
