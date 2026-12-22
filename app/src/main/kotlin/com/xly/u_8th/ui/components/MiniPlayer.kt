package com.xly.u_8th.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.draw.drawBehind
import com.xly.u_8th.ui.theme.animatedAura

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.xly.u_8th.domain.Song
import com.xly.u_8th.ui.screens.fullplayer.playerPanDetector
import com.xly.u_8th.ui.theme.EighthTheme
import kotlin.math.abs

/**
 * Mini reproductor flotante. Gestos:
 * - horizontal: carrusel con la canción anterior/siguiente que sigue al dedo;
 * - vertical hacia arriba: el reproductor completo sube con el dedo
 *   ([onExpandDrag] / [onExpandRelease]); al soltar decide abrir o volver;
 * - tap: abre el reproductor.
 * El progreso es un anillo en torno al botón de reproducir: una barra recta
 * pegada al borde de una tarjeta tan redonda no casaba con la curva ni con
 * nada de dentro. Para buscar en la canción está el reproductor completo.
 * [expandedFraction] (0 = cerrado) atenúa la tarjeta mientras la capa sube.
 */
@Composable
fun MiniPlayer(
    song: Song,
    nextSong: Song?,
    previousSong: Song?,
    playing: Boolean,
    positionMs: Long,
    durationMs: Long,
    onTap: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onTogglePlay: () -> Unit,
    onExpandDrag: (totalDy: Float) -> Unit,
    onExpandRelease: (velocityY: Float) -> Unit,
    onExpandCancel: () -> Unit,
    expandedFraction: () -> Float,
    modifier: Modifier = Modifier,
    /** Posición de la tarjeta (raíz): origen de la animación del player. */
    onCardBounds: (Rect) -> Unit = {},
    onCardTint: (Color) -> Unit = {},
    /** Para la carátula: de ella sale la del reproductor. */
    artModifier: @Composable (isCurrent: Boolean) -> Modifier = { Modifier },
    /** Abre la cola. Null: sin botón (tablet usa su propio panel). */
    onQueue: (() -> Unit)? = null,
) {
    val carousel = rememberSongCarouselState()
    var expanding by remember { mutableStateOf(false) }
    val currentTap by rememberUpdatedState(onTap)

    // Isla flotante y opaca, sin marco: el color de la portada nace en ella y se
    // apaga hacia los botones.
    val cardShape = RoundedCornerShape(EighthTheme.RadiusXL)
    val aura = animatedAura()
    val art = song.rememberWithCatalogArt().albumArt
    val coverColor = rememberCoverColor(art) ?: aura
    val tint by animateColorAsState(coverColor, tween(500), label = "miniTint")
    // La transición al reproductor parte de este mismo fondo.
    SideEffect { onCardTint(tint) }

    Box(modifier.padding(start = 10.dp, end = 10.dp, top = 6.dp, bottom = 8.dp)) {
        Box(
            Modifier
                .onGloballyPositioned { onCardBounds(it.boundsInRoot()) }
                .graphicsLayer {
                    // Se desvanece en el primer tramo de la subida del reproductor.
                    alpha = (1f - expandedFraction() * 2.5f).coerceIn(0f, 1f)
                }
                .shadow(18.dp, cardShape, spotColor = Color.Black.copy(alpha = 0.5f), ambientColor = Color.Transparent)
                .clip(cardShape)
                .background(EighthTheme.PopupSurface)
                .drawBehind { drawRect(miniPlayerBrush(tint)) }
                .semantics(mergeDescendants = true) {
                    onClick(label = "Abrir reproductor") {
                        onTap()
                        true
                    }
                    customActions = listOf(
                        CustomAccessibilityAction("Anterior") { onPrevious(); true },
                        CustomAccessibilityAction("Siguiente") { onNext(); true },
                        CustomAccessibilityAction(if (playing) "Pausa" else "Reproducir") { onTogglePlay(); true },
                    )
                }
                .pointerInput(Unit) { detectTapGestures(onTap = { currentTap() }) }
                .playerPanDetector(
                    onVerticalDrag = { dy ->
                        // Solo hacia arriba arranca la subida; una vez en
                        // marcha, el dedo puede volver a bajar.
                        if (dy < 0f || expanding) {
                            expanding = true
                            onExpandDrag(dy)
                        }
                    },
                    onHorizontalDrag = carousel::dragTo,
                    onCancel = {
                        if (expanding) onExpandCancel()
                        expanding = false
                        carousel.cancel()
                    },
                ) { vx, vy, totalDx, totalDy ->
                    if (abs(totalDx) > abs(totalDy)) {
                        carousel.release(vx, onNext = onNext, onPrevious = onPrevious)
                    } else if (expanding) {
                        onExpandRelease(vy)
                    }
                    expanding = false
                },
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(start = MiniInset, end = 6.dp, top = MiniInset, bottom = MiniInset),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Solo carátula y título se deslizan; los botones quedan fijos.
                SongCarousel(
                    state = carousel,
                    previous = previousSong,
                    current = song,
                    next = nextSong,
                    gap = 24.dp,
                    modifier = Modifier
                        .weight(1f)
                        .clip(MiniArtShape),
                ) { item, isCurrent ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        MiniArt(item, artModifier(isCurrent))
                        Spacer(Modifier.width(12.dp))
                        Box(Modifier.weight(1f)) { TitleColumn(item) }
                    }
                }
                MiniIconButton(Icons.Rounded.SkipPrevious, "Anterior", onPrevious)
                key(song.playUri) {
                    PlayRing(
                        playing = playing,
                        progress = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f,
                        color = EighthTheme.accent(tint),
                        onClick = onTogglePlay,
                    )
                }
                MiniIconButton(Icons.Rounded.SkipNext, "Siguiente", onNext)
                if (onQueue != null) {
                    MiniIconButton(Icons.AutoMirrored.Rounded.QueueMusic, "Cola", onQueue)
                }
            }
        }
    }
}
