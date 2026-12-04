package com.xly.u_8th.ui.screens.fullplayer

import com.xly.u_8th.ui.components.GlassBottomSheet
import com.xly.u_8th.ui.components.QueueTrackRow
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.ui.text.style.TextAlign
import com.xly.u_8th.ui.components.LibraryBackdrop
import com.xly.u_8th.ui.components.rememberCoverColor
import com.xly.u_8th.ui.components.rememberWithCatalogArt
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xly.u_8th.domain.Song
import com.xly.u_8th.playback.PlayerBus
import com.xly.u_8th.ui.theme.EighthTheme
import com.xly.u_8th.ui.theme.animatedAura

/**
 * Bottom sheets owned by the full player: the playback queue (tap to jump,
 * long-press or handle drag to reorder, ··· menu to remove) and the best-effort
 * artist albums sheet (the primary artist flow lives in the main screen
 * cluster, so albums here come from the played-songs catalog).
 */

@Composable
fun QueueSheetForFullPlayer(onDismiss: () -> Unit) {
    val connection = rememberPlayerConnection()
    val queue by PlayerBus.queue.collectAsStateWithLifecycle()
    val queueIndex by PlayerBus.queueIndex.collectAsStateWithLifecycle()
    val aura = animatedAura()
    // Abre con la canción que suena arriba (con una ya escuchada encima).
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = if (queueIndex <= 1) 0 else HEAD_ITEMS + queueIndex - 1,
    )

    // Orden local: durante el arrastre solo se mueve esta lista y al soltar
    // se manda UN movimiento al servicio. Antes cada paso era un IPC y la
    // fila se re-indexaba bajo el dedo, cancelando el gesto.
    var localList by remember { mutableStateOf(PlayerBus.queue.value) }
    var dragFrom by remember { mutableStateOf<Int?>(null) }
    var draggingIndex by remember { mutableStateOf<Int?>(null) }
    var dragDelta by remember { mutableFloatStateOf(0f) }

    // Mientras hay arrastre se ignora la cola entrante; al soltar, el eco del
    // servicio trae el mismo orden que ya muestra la lista local.
    LaunchedEffect(queue) {
        if (draggingIndex == null) localList = queue
    }

    fun startDrag(from: Int) {
        dragFrom = from
        draggingIndex = from
        dragDelta = 0f
    }

    fun endDrag() {
        val from = dragFrom
        val to = draggingIndex
        dragFrom = null
        draggingIndex = null
        dragDelta = 0f
        if (from != null && to != null && from != to) {
            // Raw drop index: QueueManager hace el ajuste -1.
            connection.launch { move(from, if (from < to) to + 1 else to) }
        } else if (localList != PlayerBus.queue.value) {
            localList = PlayerBus.queue.value
        }
    }

    fun dragStep(dy: Float) {
        val from = draggingIndex ?: return
        dragDelta += dy
        val info = listState.layoutInfo
        // Índices de la LazyColumn = fila + HEAD_ITEMS (margen superior).
        val dragged = info.visibleItemsInfo.firstOrNull { it.index == from + HEAD_ITEMS } ?: return
        val center = dragged.offset + dragged.size / 2f + dragDelta
        val target = info.visibleItemsInfo
            .firstOrNull {
                it.index - HEAD_ITEMS in localList.indices &&
                    center >= it.offset && center < it.offset + it.size
            }
            ?.index?.minus(HEAD_ITEMS)
        if (target != null && target != from) {
            val reordered = localList.toMutableList()
            reordered.add(target, reordered.removeAt(from))
            localList = reordered
            // Keep the card under the finger after its slot jumped.
            dragDelta -= (target - from) * dragged.size
            draggingIndex = target
        }
    }

    // "Sonando" por identidad de entrada, no por índice: la lista local puede
    // ir por delante del índice del servicio.
    val playingKey = remember(queue, queueIndex) { Song.queueEntryKeys(queue).getOrNull(queueIndex) }

    // Sin cabecera: solo la lista, con el fondo y el acento de la portada de
    // lo que suena (como la ficha del álbum).
    val coverArt = queue.getOrNull(queueIndex)?.rememberWithCatalogArt()?.albumArt
    val coverColor = rememberCoverColor(coverArt) ?: aura
    val accent by animateColorAsState(EighthTheme.accent(coverColor), tween(300), label = "queueAccent")

    GlassBottomSheet(
        onDismiss = onDismiss,
        heightFraction = 1f,
        backdrop = { LibraryBackdrop(art = coverArt, aura = { coverColor }) },
    ) {
        // Claves precalculadas: queueEntryKey() es O(index) y LazyList pide la
        // clave de cada elemento en cada pasada de layout.
        // Lista fijada en esta composición (ver QueueTab): el contenido del
        // LazyColumn no debe leer `localList` por su cuenta.
        val rows = localList
        val entryKeys = remember(rows) { Song.queueEntryKeys(rows) }
        val playingIndex = entryKeys.indexOf(playingKey)
        Box(Modifier.weight(1f)) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
            ) {
                item(key = "top") { Spacer(Modifier.height(8.dp)) }
                if (rows.isEmpty()) {
                    item(key = "empty") {
                        Text(
                            "Cola vacía",
                            color = EighthTheme.TextSecondary,
                            fontSize = 14.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp),
                        )
                    }
                }
                itemsIndexed(
                    rows,
                    key = { index, _ -> entryKeys[index] },
                ) { index, song ->
                    QueueTrackRow(
                        song = song,
                        isPlaying = entryKeys[index] == playingKey,
                        played = playingIndex >= 0 && index < playingIndex,
                        accent = accent,
                        isDragging = draggingIndex == index,
                        dragOffset = { dragDelta },
                        onStartDrag = { startDrag(index) },
                        onDragStep = { dragStep(it) },
                        onEndDrag = { endDrag() },
                        onTap = { connection.launch { seekToIndex(index) } },
                        onRemove = { connection.launch { removeAt(index) } },
                    )
                }
                item(key = "bottom") {
                    Spacer(Modifier.navigationBarsPadding().height(16.dp))
                }
            }
        }
    }
}

/** Items de la lista antes de la primera fila de la cola (margen superior). */
private const val HEAD_ITEMS = 1
