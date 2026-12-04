package com.xly.u_8th.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.draw.clip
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import com.xly.u_8th.ui.theme.EighthTheme
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Fila de la cola (ficha del reproductor y pestaña Cola), plana como las
 * pistas del álbum: tocar salta a la canción, pulsación larga o el tirador
 * reordenan y el menú ··· la quita.
 */
@Composable
fun QueueTrackRow(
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

/** "3 de 20 canciones · quedan 48 min". */
fun queueSummary(queue: List<Song>, queueIndex: Int): String = buildString {
    append("${(queueIndex + 1).coerceAtMost(queue.size)} de ${queue.size}")
    append(if (queue.size == 1) " canción" else " canciones")
    val remainingMs = queue.drop(queueIndex + 1).sumOf { it.durationMs ?: 0L }
    if (remainingMs > 0) append(" · quedan ").append(formatListLength(remainingMs))
}
