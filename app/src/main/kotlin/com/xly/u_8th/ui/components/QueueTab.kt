package com.xly.u_8th.ui.components

import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xly.u_8th.domain.Song
import com.xly.u_8th.ui.theme.EighthTheme
import com.xly.u_8th.ui.theme.animatedAura

/**
 * Cola de reproducción: cabecera con título, resumen y aleatorio; filas
 * planas como las de la ficha de la cola (reordenar y quitar).
 */
@Composable
fun QueueTab(
    queue: List<Song>,
    queueIndex: Int,
    queueLabel: String,
    isShuffled: Boolean,
    onToggleShuffle: () -> Unit,
    onReorder: (oldIndex: Int, newIndex: Int) -> Unit,
    onRemove: (Int) -> Unit,
    onTapRow: (Int) -> Unit,
    modifier: Modifier = Modifier,
    /** Espacio reservado bajo la última fila (p. ej. el mini player flotante). */
    bottomContentPadding: Dp = 8.dp,
) {
    val aura = animatedAura()
    if (queue.isEmpty()) {
        Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(
                    Icons.AutoMirrored.Rounded.QueueMusic,
                    null,
                    tint = EighthTheme.TextTertiary,
                    modifier = Modifier.size(44.dp),
                )
                Spacer(Modifier.height(12.dp))
                Text("Cola vacía", color = EighthTheme.TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(4.dp))
                Text("Abre un álbum y pulsa Reproducir", color = EighthTheme.TextSecondary, fontSize = 13.sp)
            }
        }
        return
    }
    val accent = EighthTheme.accent(aura)
    Column(modifier.fillMaxSize()) {
        // Cabecera con el lenguaje de las fichas (álbum, cola del reproductor):
        // título en grande, resumen discreto y la pastilla de aleatorio.
        Row(
            Modifier.padding(start = 20.dp, end = 16.dp, top = 6.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    queueLabel.ifEmpty { "Cola actual" },
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.4).sp,
                    color = EighthTheme.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    queueSummary(queue, queueIndex),
                    fontSize = 12.sp,
                    color = EighthTheme.TextTertiary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(12.dp))
            PillButton(
                label = "Aleatorio",
                onClick = onToggleShuffle,
                icon = Icons.Rounded.Shuffle,
                primary = isShuffled,
                color = accent,
            )
        }
        QueueList(
            queue = queue,
            queueIndex = queueIndex,
            accent = accent,
            onReorder = onReorder,
            onRemove = onRemove,
            onTapRow = onTapRow,
            bottomContentPadding = bottomContentPadding,
            modifier = Modifier
                .fillMaxSize()
                .weight(1f),
        )
    }
}

@Composable
private fun QueueList(
    queue: List<Song>,
    queueIndex: Int,
    accent: Color,
    onReorder: (Int, Int) -> Unit,
    onRemove: (Int) -> Unit,
    onTapRow: (Int) -> Unit,
    bottomContentPadding: Dp,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    // Orden local: durante el arrastre solo se mueve esta lista y al soltar
    // se manda UN movimiento. Antes cada paso era un IPC y la fila cambiaba
    // de índice bajo el dedo, con lo que el gesto se cortaba.
    var localList by remember { mutableStateOf(queue) }
    var dragFrom by remember { mutableStateOf<Int?>(null) }
    var draggingIndex by remember { mutableStateOf<Int?>(null) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(queue) {
        if (draggingIndex == null) localList = queue
    }

    fun dragStep(dy: Float) {
        val from = draggingIndex ?: return
        dragOffsetY += dy
        val info = listState.layoutInfo
        val dragged = info.visibleItemsInfo.firstOrNull { it.index == from } ?: return
        val center = dragged.offset + dragOffsetY + dragged.size / 2f
        val target = info.visibleItemsInfo
            .firstOrNull { center >= it.offset && center < it.offset + it.size }
            ?.index
        if (target == null || target == from) return
        val reordered = localList.toMutableList()
        reordered.add(target, reordered.removeAt(from))
        localList = reordered
        dragOffsetY -= (target - from) * dragged.size
        draggingIndex = target
    }

    fun endDrag() {
        val from = dragFrom
        val to = draggingIndex
        dragFrom = null
        draggingIndex = null
        dragOffsetY = 0f
        if (from != null && to != null && from != to) {
            // RAW drop index (insertion point pre-removal): QueueManager hace el ajuste -1.
            onReorder(from, if (to > from) to + 1 else to)
        } else if (localList != queue) {
            localList = queue
        }
    }

    // `Song.queueEntryKey` recorre 0 until index para contar repeticiones:
    // invocarlo desde `key =` costs O(n²) en cada pasada de layout. Aquí se
    // precalcula una vez por identidad de cola.
    // Lista y claves fijadas en esta composición: el contenido del LazyColumn
    // se re-evalúa fuera de ella y, leyendo `localList` directamente, podía
    // ver la cola nueva (aleatorio total) con las claves de la vieja y salir
    // del índice.
    val rows = localList
    val entryKeys = remember(rows) { Song.queueEntryKeys(rows) }
    // "Sonando" por identidad de entrada: la lista local puede ir por
    // delante del índice del servicio.
    val playingKey = remember(queue, queueIndex) { Song.queueEntryKeys(queue).getOrNull(queueIndex) }
    val playingIndex = entryKeys.indexOf(playingKey)

    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = 4.dp,
            bottom = 4.dp + bottomContentPadding,
        ),
        modifier = modifier,
    ) {
        items(
            count = rows.size,
            key = { entryKeys[it] },
        ) { index ->
            QueueTrackRow(
                song = rows[index],
                isPlaying = entryKeys[index] == playingKey,
                played = playingIndex >= 0 && index < playingIndex,
                accent = accent,
                isDragging = draggingIndex == index,
                dragOffset = { dragOffsetY },
                onStartDrag = {
                    dragFrom = index
                    draggingIndex = index
                    dragOffsetY = 0f
                },
                onDragStep = { dragStep(it) },
                onEndDrag = { endDrag() },
                onTap = { onTapRow(index) },
                onRemove = { onRemove(index) },
            )
        }
    }
}
