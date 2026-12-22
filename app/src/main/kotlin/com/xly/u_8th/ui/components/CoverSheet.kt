package com.xly.u_8th.ui.components

import android.os.Build
import android.graphics.Color as AndroidColor
import android.view.WindowManager
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import com.xly.u_8th.ui.theme.EighthTheme
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch

/**
 * Portada de una rejilla o una fila desde la que se abre una ficha: la
 * ficha la hace volar desde aquí y la devuelve al cerrarse. Mientras tanto
 * la de la rejilla no se ve ([hidden]): es la misma portada, que se ha ido.
 */
@Stable
class CoverOrigin(internal val size: Dp, internal val radius: Dp) {
    internal var coords by mutableStateOf<LayoutCoordinates?>(null)
    var hidden by mutableStateOf(false)
        internal set

    /** Dónde está dentro de [parent]. */
    internal fun within(parent: LayoutCoordinates): Rect? =
        coords?.takeIf { it.isAttached && parent.isAttached }
            ?.let { parent.localBoundingBoxOf(it, clipBounds = false) }
            ?.takeIf { it.width > 1f }

    /** Escala con la que se pinta (la del reproductor encoge en pausa). */
    internal fun scale(drawn: Rect): Float = drawn.width / (coords?.size?.width?.toFloat()?.takeIf { it > 0f } ?: drawn.width)

    /** Dónde está ahora, en píxeles de pantalla (la ficha vive en otra ventana). */
    internal fun onScreen(): Rect? {
        val c = coords?.takeIf { it.isAttached } ?: return null
        return Rect(
            c.localToScreen(Offset.Zero),
            c.localToScreen(Offset(c.size.width.toFloat(), c.size.height.toFloat())),
        ).takeIf { it.width > 1f && it.height > 1f }
    }
}

@Composable
fun rememberCoverOrigin(size: Dp, radius: Dp): CoverOrigin {
    val origin = remember(size, radius) { CoverOrigin(size, radius) }
    DisposableEffect(origin) { onDispose { origin.coords = null } }
    return origin
}

/** Marca la portada de la que sale el vuelo. */
fun Modifier.coverOrigin(origin: CoverOrigin): Modifier = this
    .onPlaced { origin.coords = it }
    .graphicsLayer { alpha = if (origin.hidden) 0f else 1f }

/**
 * Como [coverOrigin], en un carrusel: el origen es la portada de la canción
 * [current], y al cambiar de canción pasa a la nueva aunque nada se recoloque.
 * [away]: otro vuelo que también se la lleva.
 */
@Composable
fun Modifier.coverOrigin(origin: CoverOrigin, current: Boolean, away: () -> Boolean): Modifier {
    val own = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val isCurrent by rememberUpdatedState(current)
    SideEffect { if (current) own[0]?.let { origin.coords = it } }
    return this
        .onPlaced {
            own[0] = it
            if (isCurrent) origin.coords = it
        }
        .graphicsLayer { alpha = if (isCurrent && (origin.hidden || away())) 0f else 1f }
}

/**
 * Movimiento de una [CoverSheet]. Dos valores bastan: [flight] (0 = la
 * portada está en su origen, 1 = en la ficha), que también mueve el dedo al
 * tirar de la ficha, y [drag] (cuánto ha bajado la ficha entera), solo para
 * cuando no hay portada a la que volver.
 */
@Stable
class CoverSheetState internal constructor(
    internal val origin: CoverOrigin?,
    private val scope: CoroutineScope,
    private val onClosed: () -> Unit,
) {
    internal val flight = Animatable(if (origin != null) 0f else 1f, visibilityThreshold = 0.001f)
    internal val drag = Animatable(0f)

    /** Alto de la ventana. */
    internal var height = 1f

    /** La portada voladora sustituye a la de la ficha. */
    internal var flying by mutableStateOf(origin != null)
        private set
    internal var closing by mutableStateOf(false)
        private set

    internal var panel: LayoutCoordinates? = null
    private var header: LayoutCoordinates? = null
    private var bar: LayoutCoordinates? = null
    private var barVisible: () -> Float = { 0f }
    private var headerAlpha: () -> Float = { 1f }

    /** Portada dentro del panel en reposo; al cerrar se mide otra vez por si se ha desplazado la lista. */
    internal var landing by mutableStateOf<Landing?>(null)
        private set

    internal class Landing(val rect: Rect, val radius: Dp, val alpha: Float)

    /** Para la portada grande de la cabecera. [alpha]: la que tiene al desplazar la lista. */
    fun heroCover(alpha: () -> Float): Modifier {
        headerAlpha = alpha
        return Modifier.onPlaced { header = it }.graphicsLayer { this.alpha = if (flying) 0f else 1f }
    }

    /** Para la portada pequeña de la barra compacta. [reveal]: 0..1, cuánto se ve la barra. */
    fun barCover(reveal: () -> Float): Modifier {
        barVisible = reveal
        return Modifier.onPlaced { bar = it }.graphicsLayer { this.alpha = if (flying) 0f else 1f }
    }

    private fun measureLanding(): Landing? {
        val p = panel?.takeIf { it.isAttached } ?: return null
        fun rect(c: LayoutCoordinates?) = c?.takeIf { it.isAttached }?.let { p.localBoundingBoxOf(it, clipBounds = false) }?.takeIf { it.width > 1f }
        val inBar = barVisible()
        if (inBar > 0f) rect(bar)?.let { return Landing(it, EighthTheme.RadiusS, inBar) }
        return rect(header)?.let { Landing(it, EighthTheme.RadiusL, headerAlpha()) }
    }

    /** Halo de la portada: aparece al llegar, no antes de que haya portada. */
    fun glowAlpha(): Float = if (origin == null) 1f else ((flight.value - 0.85f) / 0.15f).coerceIn(0f, 1f)

    /**
     * Antes de desplazar la lista en pleno vuelo: si la portada ya casi ha
     * llegado, se posa; si no, la lista espera. Devuelve si puede moverse.
     */
    internal fun landForScroll(): Boolean {
        if (closing) return false
        if (!flying) return true
        if (flight.value < 0.97f) return false
        scope.launch(start = CoroutineStart.UNDISPATCHED) { flight.snapTo(1f) }
        flying = false
        return true
    }

    internal suspend fun open() {
        if (origin == null) {
            drag.snapTo(height)
            drag.animateTo(0f, SETTLE)
            return
        }
        var tries = 0
        while (landing == null && tries++ < 20) {
            withFrameNanos { }
            landing = measureLanding()
        }
        // Primero se pinta encima de la original y luego se esconde esta: las
        // dos ventanas no se dibujan a la vez y al revés se vería el hueco.
        repeat(2) { withFrameNanos { } }
        origin.hidden = true
        flight.animateTo(1f, OPEN)
        flying = false
    }

    /** Despega la portada de la ficha. False si no tiene a dónde volver. */
    private fun takeOff(): Boolean {
        val target = origin?.takeIf { it.onScreen() != null } ?: return false
        if (!flying) landing = measureLanding()
        if (landing == null) return false
        target.hidden = true
        flying = true
        return true
    }

    /** Cierra devolviendo la portada a su sitio; si ya no está, la ficha baja. */
    fun close(velocity: Float = 0f) {
        if (closing) return
        closing = true
        pulled = 0f
        scope.launch {
            if (takeOff()) {
                flight.animateTo(0f, CLOSE, -(velocity / pullRange).coerceIn(0f, MAX_FLIGHT_SPEED))
                origin?.hidden = false
                repeat(2) { withFrameNanos { } }
            } else {
                origin?.hidden = false
                drag.animateTo(height, tween(260, easing = EighthTheme.EasingInCubic))
            }
            onClosed()
        }
    }

    /** Lo que el dedo ha bajado desde que tira de la ficha, en px. */
    internal var pulled = 0f
        private set

    /** Recorrido del dedo que equivale al vuelo entero. */
    private val pullRange get() = height * PULL_RANGE

    /**
     * El dedo tira de la ficha: recorre el mismo vuelo del cierre, hacia
     * delante o hacia atrás, así que soltar solo lo continúa.
     */
    internal fun dragBy(delta: Float): Float {
        if (closing || (pulled <= 0f && delta <= 0f)) return 0f
        val before = if (pulled > 0f) pulled else maxOf((1f - flight.value) * pullRange, drag.value, 0f)
        val flies = takeOff()
        pulled = (before + delta).coerceIn(0f, if (flies) pullRange else height)
        // UNDISPATCHED: se aplica ya, no en el siguiente frame.
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            if (flies) flight.snapTo(1f - pulled / pullRange) else drag.snapTo(pulled)
        }
        return pulled - before
    }

    internal fun release(velocity: Float) {
        if (closing) return
        if (pulled <= 0f) {
            if (!flight.isRunning && flight.value >= 1f) flying = false
            return
        }
        if (velocity > FLING_PX_S || (velocity > -FLING_PX_S && pulled > height * CLOSE_AT)) {
            close(velocity)
        } else {
            settle(velocity)
        }
    }

    /** El gesto de atrás enseña el principio del cierre. */
    internal suspend fun peek(progress: Float) {
        if (closing) return
        if (takeOff()) flight.snapTo(1f - progress * PEEK) else drag.snapTo(progress * height * 0.08f)
    }

    /** Vuelve a dejar la ficha abierta del todo. */
    internal fun settle(velocity: Float = 0f) {
        pulled = 0f
        scope.launch {
            if (flying) {
                flight.animateTo(1f, OPEN, (-velocity / pullRange).coerceIn(0f, MAX_FLIGHT_SPEED))
                flying = false
            } else {
                drag.animateTo(0f, SETTLE, velocity)
            }
        }
    }

    /** 0..1: lo que se ve de la ficha (fondo) y de lo que lleva dentro. */
    internal fun panelAlpha() = (flight.value / 0.55f).coerceIn(0f, 1f)
    internal fun contentAlpha() = ((flight.value - 0.4f) / 0.5f).coerceIn(0f, 1f)

    private companion object {
        const val FLING_PX_S = 900f
        const val CLOSE_AT = 0.13f
        const val PULL_RANGE = 0.5f
        const val PEEK = 0.35f
        const val MAX_FLIGHT_SPEED = 6f
        val OPEN = spring(dampingRatio = 0.92f, stiffness = 260f, visibilityThreshold = 0.001f)
        val CLOSE = spring(dampingRatio = 1f, stiffness = 380f, visibilityThreshold = 0.001f)
        val SETTLE = spring<Float>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)
    }
}

/**
 * Ficha a pantalla completa que nace de una portada: esta vuela desde
 * [origin] hasta la cabecera mientras el fondo aparece detrás, y vuelve a
 * su sitio al cerrar (atrás, arrastrando hacia abajo o con
 * [CoverSheetState.close]). Es una ventana propia, para salir también por
 * encima de otras hojas (estadísticas, artista).
 */
@Composable
fun CoverSheet(
    origin: CoverOrigin?,
    onDismiss: () -> Unit,
    art: ByteArray?,
    color: Color,
    content: @Composable ColumnScope.(CoverSheetState) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val dismiss by rememberUpdatedState(onDismiss)
    val state = remember { CoverSheetState(origin, scope) { dismiss() } }
    DisposableEffect(state) { onDispose { state.origin?.hidden = false } }

    Dialog(
        onDismissRequest = { state.close() },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        SheetWindow(passTouches = state.closing)
        PredictiveBackHandler { progress ->
            try {
                progress.collect { state.peek(it.progress) }
                state.close()
            } catch (e: CancellationException) {
                state.settle()
                throw e
            }
        }
        LaunchedEffect(state) { state.open() }

        var root by remember { mutableStateOf<LayoutCoordinates?>(null) }
        Box(
            Modifier.fillMaxSize().onPlaced {
                root = it
                state.height = it.size.height.toFloat().coerceAtLeast(1f)
            },
            contentAlignment = Alignment.TopCenter,
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = state.panelAlpha() * (1f - state.drag.value / state.height).coerceIn(0f, 1f) }
                    .background(Color.Black.copy(alpha = 0.32f))
                    .pointerInput(state) { detectTapGestures { state.close() } },
            )
            Box(
                Modifier
                    .widthIn(max = MAX_WIDTH)
                    .fillMaxSize()
                    .graphicsLayer {
                        translationY = state.drag.value
                        alpha = state.panelAlpha()
                        shape = RoundedCornerShape(topStart = EighthTheme.RadiusL, topEnd = EighthTheme.RadiusL)
                        clip = true
                    }
                    .background(EighthTheme.Background)
                    // Lo que no es lista (tirador, márgenes) también arrastra la ficha.
                    .draggable(
                        rememberDraggableState { state.dragBy(it) },
                        Orientation.Vertical,
                        onDragStopped = { state.release(it) },
                    )
                    .pointerInput(Unit) { detectTapGestures { } },
            ) {
                LibraryBackdrop(art = art, aura = { color })
                Column(
                    Modifier
                        .fillMaxHeight()
                        .graphicsLayer {
                            val shown = state.contentAlpha()
                            alpha = shown
                            translationY = (1f - shown) * 20.dp.toPx()
                        }
                        // Por dentro de las capas: lo medido desde aquí no lleva su desplazamiento.
                        .onPlaced { state.panel = it },
                ) {
                    Box(Modifier.fillMaxWidth().windowInsetsPadding(TopSafeInsets), contentAlignment = Alignment.Center) {
                        SheetHandle(Modifier.padding(bottom = 14.dp))
                    }
                    Column(
                        Modifier
                            .weight(1f)
                            .nestedScroll(remember(state) { ListToSheetDrag(state) })
                            .padding(horizontal = 16.dp),
                    ) { content(state) }
                }
            }
            if (state.flying) root?.let { FlyingCover(state, it, art, Modifier.align(Alignment.TopStart)) }
        }
    }
}

private val MAX_WIDTH = 640.dp

/** Ventana transparente a pantalla completa, sin animación del sistema. */
@Composable
private fun SheetWindow(passTouches: Boolean) {
    val view = LocalView.current
    val window = (view.parent as? DialogWindowProvider)?.window ?: return
    DisposableEffect(window) {
        window.setDimAmount(0f)
        window.setWindowAnimations(0)
        window.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT)
        // También bajo la barra de estado y la cámara, como la pantalla de debajo.
        window.attributes = window.attributes.apply {
            if (Build.VERSION.SDK_INT >= 30) {
                fitInsetsTypes = 0
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            } else if (Build.VERSION.SDK_INT >= 28) {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        // El tema de los diálogos trae las barras del sistema en negro opaco.
        window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
        @Suppress("DEPRECATION")
        window.statusBarColor = AndroidColor.TRANSPARENT
        @Suppress("DEPRECATION")
        window.navigationBarColor = AndroidColor.TRANSPARENT
        if (Build.VERSION.SDK_INT >= 29) {
            window.isStatusBarContrastEnforced = false
            window.isNavigationBarContrastEnforced = false
        }
        WindowCompat.getInsetsController(window, view).run {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }
        onDispose { }
    }
    // Al cerrar, lo de debajo ya se puede tocar: no hay que esperar al vuelo.
    SideEffect {
        val flag = WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        if (passTouches) window.addFlags(flag) else window.clearFlags(flag)
    }
}

/**
 * La portada en vuelo. Se mide una vez al tamaño de la ficha y se mueve solo
 * con la capa, sin recomponer ni medir. Debajo va la miniatura de origen, ya
 * decodificada: se ve desde el primer instante y, al ser del tamaño justo,
 * al despegar y aterrizar es idéntica a la de la rejilla.
 */
@Composable
private fun FlyingCover(state: CoverSheetState, root: LayoutCoordinates, art: ByteArray?, modifier: Modifier) {
    val origin = state.origin ?: return
    val landing = state.landing ?: return
    val density = LocalDensity.current
    // La grande sale de la cabecera, no de la barra: ya está en memoria.
    val full = sheetCoverSize(with(density) { (state.panel?.size?.width ?: 0).toDp() } - 32.dp)
    val thumb = rememberArtBitmap(art, origin.size)
    val large = rememberArtBitmap(art, full)
    val last = remember { arrayOf(Rect.Zero) }
    Box(
        modifier
            .size(full)
            .graphicsLayer {
                val f = state.flight.value
                val from = origin.onScreen()?.let { r ->
                    Rect(root.screenToLocal(r.topLeft), root.screenToLocal(r.bottomRight))
                }?.also { last[0] = it } ?: last[0]
                val left = (root.size.width - (state.panel?.size?.width ?: root.size.width)) / 2f
                val to = landing.rect.translate(left, state.drag.value)
                val scale = lerp(from.width, to.width, f) / size.width
                transformOrigin = TransformOrigin(0f, 0f)
                scaleX = scale
                scaleY = scale
                translationX = lerp(from.left, to.left, f)
                translationY = lerp(from.top, to.top, f)
                alpha = lerp(1f, landing.alpha, f.coerceIn(0f, 1f))
                shape = RoundedCornerShape((lerp(origin.radius.toPx() * origin.scale(from), landing.radius.toPx(), f) / scale).coerceAtLeast(0f))
                clip = true
                // Sombra solo a mitad de camino: en los extremos no la tiene.
                shadowElevation = 14.dp.toPx() * (4f * f * (1f - f)).coerceIn(0f, 1f)
            }
            .background(EighthTheme.GlassSurfaceLight),
        contentAlignment = Alignment.Center,
    ) {
        FlyingArt(thumb, large, full) { state.flight.value }
    }
}

/** Imagen de una portada en vuelo: la miniatura y, según crece, la grande encima. */
@Composable
internal fun FlyingArt(thumb: ImageBitmap?, large: ImageBitmap?, size: Dp, progress: () -> Float) {
    if (thumb == null && large == null) {
        Icon(Icons.Rounded.Album, null, tint = EighthTheme.TextTertiary, modifier = Modifier.size(size * 0.28f))
    }
    thumb?.let { Image(it, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
    large?.let {
        Image(
            it,
            null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize().graphicsLayer {
                alpha = if (thumb == null) 1f else (progress() / 0.3f).coerceIn(0f, 1f)
            },
        )
    }
}

/**
 * Con la lista arriba del todo, seguir tirando baja la ficha; un gesto que
 * empezó desplazando la lista no la mueve, ni tampoco su impulso.
 */
private class ListToSheetDrag(private val state: CoverSheetState) : NestedScrollConnection {
    private var listScrolled = false

    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset =
        if (available.y < 0f && state.pulled <= 0f && !state.landForScroll()) {
            available
        } else if (source == NestedScrollSource.UserInput && available.y < 0f && state.pulled > 0f) {
            Offset(0f, state.dragBy(available.y))
        } else {
            Offset.Zero
        }

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (source != NestedScrollSource.UserInput) return Offset.Zero
        if (consumed.y != 0f && state.pulled <= 0f) listScrolled = true
        if (listScrolled || available.y <= 0f) return Offset.Zero
        return Offset(0f, state.dragBy(available.y))
    }

    override suspend fun onPreFling(available: Velocity): Velocity {
        listScrolled = false
        val pulling = state.pulled > 0f
        state.release(available.y)
        return if (pulling) available else Velocity.Zero
    }
}
