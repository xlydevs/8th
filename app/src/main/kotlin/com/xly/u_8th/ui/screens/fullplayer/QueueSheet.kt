package com.xly.u_8th.ui.screens.fullplayer

import com.xly.u_8th.ui.components.RowMoreButton
import com.xly.u_8th.ui.components.GlassBottomSheet
import com.xly.u_8th.ui.components.GlassDropdownMenu
import com.xly.u_8th.ui.components.GlassMenuItem
import com.xly.u_8th.ui.components.PillButton
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import com.xly.u_8th.ui.components.CollapsedSheetBar
import com.xly.u_8th.ui.components.LibraryBackdrop
import com.xly.u_8th.ui.components.SHEET_HEADER_KEY
import com.xly.u_8th.ui.components.SheetHeroCover
import com.xly.u_8th.ui.components.fadeUnderBar
import com.xly.u_8th.ui.components.formatListLength
import com.xly.u_8th.ui.components.rememberCoverColor
import com.xly.u_8th.ui.components.rememberSheetCollapseState
import com.xly.u_8th.ui.components.rememberWithCatalogArt
import com.xly.u_8th.util.AppStrings
import com.xly.u_8th.util.fmtMs
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.xly.u_8th.domain.Song
import com.xly.u_8th.playback.PlayerBus
import com.xly.u_8th.ui.components.SongArtThumb
import com.xly.u_8th.ui.theme.EighthTheme
import com.xly.u_8th.ui.theme.animatedAura
import kotlinx.coroutines.withTimeoutOrNull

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
    val shuffleEnabled by PlayerBus.shuffleEnabled.collectAsStateWithLifecycle()
    val queueLabel by PlayerBus.queueLabel.collectAsStateWithLifecycle()
    val aura = animatedAura()
    // Abre con la canción que suena arriba (con una ya escuchada encima);
    // al principio de la cola, con la cabecera a la vista.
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
        // Índices de la LazyColumn = fila + HEAD_ITEMS (cabecera y acciones).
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

    // Mismo lenguaje que la ficha del álbum: fondo y acento salen de la
    // portada de lo que suena, cabecera grande que se recoge en una barra.
    val coverArt = queue.getOrNull(queueIndex)?.rememberWithCatalogArt()?.albumArt
    val coverColor = rememberCoverColor(coverArt) ?: aura
    val accent by animateColorAsState(EighthTheme.accent(coverColor), tween(300), label = "queueAccent")
    val collapse = rememberSheetCollapseState(listState)
    val position = "${(queueIndex + 1).coerceAtMost(queue.size)} de ${queue.size}"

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
                modifier = Modifier
                    .fillMaxSize()
                    .fadeUnderBar { collapse.barReveal },
            ) {
                item(key = SHEET_HEADER_KEY) {
                    QueueHeader(
                        progress = { collapse.headerProgress },
                        coverArt = coverArt,
                        coverColor = coverColor,
                        queueLabel = queueLabel,
                        accent = accent,
                        summary = buildString {
                            append(position)
                            append(if (queue.size == 1) " canción" else " canciones")
                            val remainingMs = queue.drop(queueIndex + 1).sumOf { it.durationMs ?: 0L }
                            if (remainingMs > 0) append(" · quedan ").append(formatListLength(remainingMs))
                        },
                    )
                }
                item(key = "actions") {
                    Row(Modifier.padding(top = 18.dp, bottom = 14.dp)) {
                        PillButton(
                            label = "Aleatorio",
                            onClick = { connection.launch { setShuffled(!shuffleEnabled) } },
                            modifier = Modifier.weight(1f),
                            icon = Icons.Rounded.Shuffle,
                            primary = shuffleEnabled,
                            color = accent,
                            enabled = queue.isNotEmpty(),
                        )
                    }
                }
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
                    QueueRow(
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
            CollapsedSheetBar(
                reveal = collapse.barReveal,
                title = "A continuación",
                coverArt = coverArt,
                fallbackIcon = Icons.AutoMirrored.Rounded.QueueMusic,
                trailing = position.takeIf { queue.isNotEmpty() },
            )
        }
    }
}

/** Items de la lista antes de la primera fila de la cola: cabecera y acciones. */
private const val HEAD_ITEMS = 2

@Composable
private fun QueueHeader(
    progress: () -> Float,
    coverArt: ByteArray?,
    coverColor: Color,
    queueLabel: String,
    accent: Color,
    summary: String,
) {
    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        // Algo menor que la del álbum: aquí lo importante es la lista.
        val coverSize = (maxWidth * 0.5f).coerceAtMost(210.dp)
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
            Spacer(Modifier.height(4.dp))
            SheetHeroCover(
                progress = progress,
                art = coverArt,
                color = coverColor,
                size = coverSize,
                fallbackIcon = Icons.AutoMirrored.Rounded.QueueMusic,
            )
            Spacer(Modifier.height(20.dp))
            Text(
                "A continuación",
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.5).sp,
                lineHeight = 26.sp,
                color = EighthTheme.TextPrimary,
                textAlign = TextAlign.Center,
                maxLines = 1,
            )
            if (queueLabel.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    queueLabel,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = accent,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 6.dp),
                )
            }
            Spacer(Modifier.height(2.dp))
            Text(summary, fontSize = 12.sp, color = EighthTheme.TextTertiary, maxLines = 1)
        }
    }
}

@Composable
private fun QueueRow(
    song: Song,
    isPlaying: Boolean,
    played: Boolean,
    accent: Color,
    isDragging: Boolean,
    dragOffset: () -> Float,
    onStartDrag: () -> Unit,
    onDragStep: (Float) -> Unit,
    onEndDrag: () -> Unit,
    onTap: () -> Unit,
    onRemove: () -> Unit,
) {
    // La fila conserva su composición al cambiar de índice (clave estable):
    // los detectores no se reinician y leen siempre los callbacks actuales.
    val startDrag by rememberUpdatedState(onStartDrag)
    val dragStep by rememberUpdatedState(onDragStep)
    val endDrag by rememberUpdatedState(onEndDrag)
    val tap by rememberUpdatedState(onTap)
    val rowShape = RoundedCornerShape(EighthTheme.RadiusM)
    Box(
        Modifier
            .zIndex(if (isDragging) 1f else 0f)
            .graphicsLayer {
                // Lo ya escuchado queda atenuado por encima de la actual.
                alpha = if (played && !isDragging) 0.45f else 1f
                if (isDragging) {
                    translationY = dragOffset()
                    val s = 1.03f
                    scaleX = s
                    scaleY = s
                    shape = rowShape
                    shadowElevation = 8.dp.toPx()
                }
            }
            // Combined tap + long-press-drag detector. Runs only when no child
            // (remove button) consumed the down, so buttons never start drags.
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    if (down.isConsumed) return@awaitEachGesture
                    var gesture = 0 // 1 = tap; 0 = scroll/cancel
                    val timedOut: Unit? = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                        var moved = 0f
                        val slop = viewConfiguration.touchSlop
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (change.isConsumed) break
                            if (!change.pressed) {
                                if (!change.isConsumed) gesture = 1
                                break
                            }
                            moved += change.positionChange().getDistance()
                            if (moved > slop) break
                        }
                    }
                    if (timedOut == null) {
                        // Long press: drag mode. Consume so the list never scrolls.
                        startDrag()
                        try {
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                change.consume()
                                if (!change.pressed) break
                                dragStep(change.positionChange().y)
                            }
                        } finally {
                            endDrag()
                        }
                    } else if (gesture == 1) {
                        tap()
                    }
                }
            },
    ) {
        // Fila plana como las pistas del álbum: sin tarjeta, la que suena con
        // un velo del acento. Al arrastrarla toma un fondo sólido para leerse
        // sobre las demás. No se usa SongTile: su clickable consumiría el down
        // y anularía el arrastre por pulsación larga.
        Row(
            Modifier
                .fillMaxWidth()
                .clip(rowShape)
                .background(
                    when {
                        isDragging -> EighthTheme.PopupSurface
                        isPlaying -> accent.copy(alpha = 0.12f)
                        else -> Color.Transparent
                    },
                )
                .heightIn(min = 56.dp)
                .padding(start = 4.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SongArtThumb(song, isCurrent = isPlaying, size = 44.dp, radius = EighthTheme.RadiusS)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    song.displayTitle,
                    color = if (isPlaying) accent else EighthTheme.TextPrimary,
                    fontSize = 15.sp,
                    fontWeight = if (isPlaying) FontWeight.SemiBold else FontWeight.Medium,
                    letterSpacing = (-0.2).sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    song.artist ?: song.album ?: AppStrings.UNKNOWN,
                    color = EighthTheme.TextSecondary,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            song.durationMs?.takeIf { it > 0 }?.let { d ->
                Spacer(Modifier.width(8.dp))
                Text(fmtMs(d), fontSize = 13.sp, color = EighthTheme.TextTertiary, maxLines = 1)
            }
            // GlassIconButton consume el down (pressClickable), así que abrir
            // el menú nunca inicia el arrastre de la fila.
            var menuOpen by remember { mutableStateOf(false) }
            Box {
                RowMoreButton(
                    open = menuOpen,
                    onClick = { menuOpen = true },
                    contentDescription = "Opciones de la canción",
                )
                GlassDropdownMenu(
                    expanded = menuOpen,
                    onDismissRequest = { menuOpen = false },
                ) {
                    GlassMenuItem(
                        label = "Quitar de la cola",
                        icon = Icons.Rounded.RemoveCircleOutline,
                        onClick = {
                            menuOpen = false
                            onRemove()
                        },
                    )
                }
            }
            Box(
                Modifier
                    .size(EighthTheme.IconButtonS)
                    .pointerInput(Unit) {
                        detectDragGestures(
                            onDragStart = { startDrag() },
                            onDrag = { change, amount ->
                                change.consume()
                                dragStep(amount.y)
                            },
                            onDragEnd = { endDrag() },
                            onDragCancel = { endDrag() },
                        )
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Rounded.DragHandle,
                    contentDescription = "Reordenar",
                    tint = EighthTheme.TextTertiary,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}
