package com.xly.u_8th.ui.components

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xly.u_8th.ui.theme.EighthTheme
import com.xly.u_8th.ui.theme.pickCoverColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/*
 * Piezas compartidas por las fichas a pantalla completa con cabecera
 * grande (álbum, cola): portada que se encoge al subir, barra compacta que
 * aparece cuando la cabecera sale y el color de la portada para el fondo.
 */

/** Clave del item de cabecera en la LazyColumn de la ficha. */
const val SHEET_HEADER_KEY = "header"

/** "48 min" o "1 h 12 min". */
fun formatListLength(ms: Long): String {
    val min = (ms / 60_000).coerceAtLeast(1)
    return if (min < 60) "$min min" else "${min / 60} h ${min % 60} min"
}

/** Alto de la barra compacta: 8 + 32 (portada) + 8. */
private val COLLAPSED_BAR_HEIGHT = 48.dp

/**
 * Progreso del scroll por la cabecera, para que las transiciones sigan al
 * dedo (también al volver) en vez de saltar en un umbral.
 */
@Stable
class SheetCollapseState internal constructor(
    headerProgress: State<Float>,
    barReveal: State<Float>,
    private val listState: LazyListState,
) {
    /** 0..1: cuánto de la cabecera ha salido por arriba. */
    val headerProgress: Float by headerProgress

    /** 0..1: la barra compacta, en los últimos 56 dp de cabecera. */
    val barReveal: Float by barReveal

    /** Píxeles que ha subido la cabecera (solo mientras sigue a la vista). */
    internal val headerOffset: Int
        get() = if (listState.firstVisibleItemIndex == 0) listState.firstVisibleItemScrollOffset else 0
}

@Composable
fun rememberSheetCollapseState(listState: LazyListState): SheetCollapseState {
    val revealSpanPx = with(LocalDensity.current) { 56.dp.toPx() }
    return remember(listState, revealSpanPx) {
        val header = { listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == SHEET_HEADER_KEY } }
        SheetCollapseState(
            headerProgress = derivedStateOf {
                val h = header()
                when {
                    listState.firstVisibleItemIndex > 0 || h == null -> 1f
                    h.size <= 0 -> 0f
                    else -> (listState.firstVisibleItemScrollOffset.toFloat() / h.size).coerceIn(0f, 1f)
                }
            },
            barReveal = derivedStateOf {
                val h = header()
                when {
                    listState.firstVisibleItemIndex > 0 || h == null -> 1f
                    else -> {
                        // Cabeceras bajas (sin portada): desde el principio.
                        val start = (h.size - revealSpanPx * 2).coerceAtLeast(0f)
                        ((listState.firstVisibleItemScrollOffset - start) / revealSpanPx).coerceIn(0f, 1f)
                    }
                }
            },
            listState = listState,
        )
    }
}

/** Lado de la portada grande según el ancho de la hoja. */
fun sheetCoverSize(width: Dp): Dp = (width * 0.62f).coerceAtMost(260.dp)

/** Aire entre el borde de la lista y la portada. */
val SHEET_COVER_TOP = 4.dp

/**
 * Halo de la portada. Va DETRÁS de la lista, no dentro: la lista recorta en
 * su borde superior y el halo quedaba cortado en línea recta sobre la
 * portada. Sigue a la portada al desplazar y se apaga enseguida, antes de
 * que asome por encima de una portada ya recortada.
 */
@Composable
fun SheetCoverGlow(collapse: SheetCollapseState, color: Color, visible: () -> Float = { 1f }) {
    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        Box(
            Modifier
                .padding(top = SHEET_COVER_TOP)
                .size(sheetCoverSize(maxWidth))
                .graphicsLayer {
                    translationY = -collapse.headerOffset.toFloat()
                    alpha = (1f - collapse.headerProgress * 6f).coerceIn(0f, 1f) * visible()
                    shadowElevation = 28.dp.toPx()
                    shape = RoundedCornerShape(EighthTheme.RadiusL)
                    spotShadowColor = color
                    ambientShadowColor = color.copy(alpha = 0.4f)
                },
        )
    }
}

/** Lo que se ve de la portada grande según lo que ha subido la cabecera. */
internal fun heroAlpha(progress: Float): Float = (1f - progress * 1.4f).coerceIn(0f, 1f)

/**
 * Marco de la portada grande de la cabecera: se encoge y se desvanece al
 * subir, anclado abajo para que no se separe del título. [content] pinta
 * dentro, ya recortado.
 */
@Composable
fun SheetHeroFrame(
    /** 0..1, ver [SheetCollapseState.headerProgress] (lambda: sin recomponer). */
    progress: () -> Float,
    size: Dp,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val shape = RoundedCornerShape(EighthTheme.RadiusL)
    Box(
        Modifier
            .size(size)
            .graphicsLayer {
                val p = progress()
                val scale = 1f - 0.22f * p
                scaleX = scale
                scaleY = scale
                alpha = heroAlpha(p)
                transformOrigin = TransformOrigin(0.5f, 1f)
            }
            .then(modifier)
            .clip(shape)
            .background(EighthTheme.GlassSurfaceLight),
        contentAlignment = Alignment.Center,
        content = content,
    )
}

/** [SheetHeroFrame] con una carátula (o un icono si no hay). */
@Composable
fun SheetHeroCover(
    progress: () -> Float,
    art: ByteArray?,
    size: Dp,
    fallbackIcon: ImageVector,
    coverModifier: Modifier = Modifier,
) {
    val cover = rememberArtBitmap(art, size)
    SheetHeroFrame(progress, size, coverModifier) {
        if (cover != null) {
            Image(cover, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else {
            Icon(fallbackIcon, null, tint = EighthTheme.TextTertiary, modifier = Modifier.size(size * 0.28f))
        }
    }
}

/**
 * Oculta la lista bajo la barra compacta (con un borde suave de 20 dp).
 * [revealOf] 0..1 la aparece con la barra; con 0 no recorta nada.
 */
fun Modifier.fadeUnderBar(revealOf: () -> Float): Modifier = this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        val reveal = revealOf()
        if (reveal <= 0f || size.height <= 0f) return@drawWithContent
        val solid = COLLAPSED_BAR_HEIGHT.toPx() / size.height
        val edge = (COLLAPSED_BAR_HEIGHT + 20.dp).toPx() / size.height
        val hidden = Color.Black.copy(alpha = 1f - reveal)
        drawRect(
            Brush.verticalGradient(
                0f to hidden,
                solid to hidden,
                edge.coerceAtMost(1f) to Color.Black,
                1f to Color.Black,
            ),
            blendMode = BlendMode.DstIn,
        )
    }

/** Barra fija con portada mini y título, visible al bajar por la lista. */
@Composable
fun CollapsedSheetBar(
    reveal: Float,
    title: String,
    coverArt: ByteArray?,
    /** Sin icono ni portada, la barra va solo con el título. */
    fallbackIcon: ImageVector? = null,
    /** Texto a la derecha, en tono terciario (p. ej. "3 de 20"). */
    trailing: String? = null,
    /** Hueco a la derecha para un botón superpuesto (··· de la playlist). */
    endPadding: Dp = 0.dp,
    coverModifier: Modifier = Modifier,
) {
    if (reveal <= 0f) return
    Row(
        Modifier
            .fillMaxWidth()
            .padding(end = endPadding)
            .height(COLLAPSED_BAR_HEIGHT)
            // Entra subiendo 10 dp mientras aparece.
            .graphicsLayer {
                alpha = reveal
                translationY = (1f - reveal) * 10.dp.toPx()
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (coverArt != null || fallbackIcon != null) {
            val mini = rememberArtBitmap(coverArt, 32.dp)
            Box(
                Modifier
                    .size(32.dp)
                    .then(coverModifier)
                    .clip(RoundedCornerShape(EighthTheme.RadiusS))
                    .background(EighthTheme.GlassSurfaceLight),
                contentAlignment = Alignment.Center,
            ) {
                if (mini != null) {
                    Image(mini, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                } else {
                    fallbackIcon?.let { Icon(it, null, tint = EighthTheme.TextTertiary, modifier = Modifier.size(16.dp)) }
                }
            }
            Spacer(Modifier.width(10.dp))
        }
        Text(
            title,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            color = EighthTheme.TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        if (trailing != null) {
            Spacer(Modifier.weight(1f))
            Spacer(Modifier.width(10.dp))
            Text(trailing, fontSize = 13.sp, color = EighthTheme.TextTertiary, maxLines = 1)
        }
    }
}

/**
 * Color de la portada (ver [pickCoverColor]), calculado fuera del hilo
 * principal sobre una miniatura.
 */
@Composable
fun rememberCoverColor(art: ByteArray?): Color? {
    val color by produceState<Color?>(initialValue = null, art) {
        if (art == null || art.isEmpty()) {
            value = null
            return@produceState
        }
        value = withContext(Dispatchers.Default) {
            runCatching {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(art, 0, art.size, bounds)
                var sample = 1
                while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 128) sample *= 2
                val bmp = BitmapFactory.decodeByteArray(
                    art, 0, art.size,
                    BitmapFactory.Options().apply { inSampleSize = sample },
                ) ?: return@runCatching null
                val picked = pickCoverColor(bmp)
                bmp.recycle()
                Color(picked).copy(alpha = 1f)
            }.getOrNull()
        }
    }
    return color
}
