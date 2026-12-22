package com.xly.u_8th.ui.theme

import android.graphics.BitmapFactory
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import com.xly.u_8th.util.fnv1aBytesSampled
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import androidx.palette.graphics.Palette
import kotlinx.coroutines.delay

/**
 * "Liquid glass" dark theme tokens. Chrome uses translucent fills without true backdrop blur (the
 * background is a near-solid dark gradient, so the visual result matches).
 */
object EighthTheme {
    val Background = Color(0xFF09090B) // zinc-950, OLED black
    val BackgroundGradientTop = Color(0xFF0F0F12)
    val BackgroundGradientBottom = Color(0xFF09090B)

    val GlassSurface = Color(0xFF1C1C1E) // iOS dark surface
    val GlassSurfaceLight = Color(0xFF2C2C2E) // iOS secondary
    val GlassBorder = Color(0x0FFFFFFF) // white 6%
    val GlassBorderStrong = Color(0x14FFFFFF) // white 8%

    val Primary = Color(0xFFFF3B30) // default aura
    val PrimarySoft = Color(0xFFFF6B6B)
    val TextPrimary = Color(0xFFF5F5F7) // Apple off-white
    val TextSecondary = Color(0xFF8E8E93) // iOS secondary label
    val TextTertiary = Color(0xFF636366) // iOS tertiary

    val Danger = Color(0xFFFF6B6B)

    val RadiusXL = 26.dp
    val RadiusL = 18.dp
    val RadiusM = 14.dp
    val RadiusS = 10.dp

    val EasingStandard = CubicBezierEasing(0.4f, 0f, 0.2f, 1f) // easeInOutCubic-ish
    val EasingOutCubic = CubicBezierEasing(0.215f, 0.61f, 0.355f, 1f)
    val EasingInCubic = CubicBezierEasing(0.55f, 0.055f, 0.675f, 0.19f)
    val EasingOutBack = CubicBezierEasing(0.175f, 0.885f, 0.32f, 1.275f)

    /** Aura color with reduced saturation, for selected text/icons. */
    fun desaturated(color: Color, amount: Float = 0.45f): Color {
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(
            android.graphics.Color.argb(
                (color.alpha * 255).toInt(), (color.red * 255).toInt(),
                (color.green * 255).toInt(), (color.blue * 255).toInt(),
            ),
            hsv,
        )
        hsv[1] = (hsv[1] * (1 - amount)).coerceIn(0f, 1f)
        return Color(android.graphics.Color.HSVToColor(hsv))
    }

    // --- Un único relleno para toda la app ---------------------------------
    // Blanco translúcido, plano y sin filo: toma el tono de lo que tenga
    // detrás. Lo usan botones, cápsulas, campos y buscadores.
    val Fill = Color.White.copy(alpha = 0.09f)
    val FillPressed = Color.White.copy(alpha = 0.07f)

    /** Relleno plano de filas y tarjetas de lista (sin filo). */
    val RowFill = Color.White.copy(alpha = 0.05f)

    /** Selección neutra: pestaña activa, opción elegida. */
    val SelectedFill = Color.White.copy(alpha = 0.12f)

    /**
     * Acción principal (reproducir, confirmar): relleno claro con tinta
     * oscura. El acento sale de la portada y a veces es amarillo o cian,
     * donde un texto blanco no se leía; el claro contrasta siempre y deja
     * el acento para lo que está activo.
     */
    val Solid = TextPrimary
    val OnSolid = Color(0xFF0B0B0D)

    /** Base del mini reproductor y de la fila que se arrastra (encima va el tinte). */
    val PopupSurface = Color(0xFF131316)

    /**
     * Fondo opaco de menús, diálogos y hojas: el negro de la app teñido con
     * el color de la portada, nunca un gris fijo.
     */
    fun popupSurface(aura: Color): Color = lerpColor(Background, accent(aura), 0.07f)

    // Un solo alto para todos los botones, redondos o en cápsula, y uno
    // pequeño para los que van dentro de una barra o una fila.
    val ButtonSize = 44.dp
    val ButtonSizeSmall = 36.dp

    /** Acento de portadas sin color (blanco y negro, grises): gris claro neutro. */
    val NeutralAccent = Color(0xFFD1D1D6)
    private val SoftWhite = Color(0xFFE5E5EA)

    /**
     * Acento legible sobre fondo oscuro, manteniendo el tono de la portada.
     * Antes las portadas grises se mezclaban con el rojo de la marca y se
     * forzaba saturación mínima, así que grises y marrones acababan en el
     * mismo salmón/naranja. Ahora: sin color -> gris neutro; con color, solo
     * se sube el brillo (y se limita la saturación arriba).
     */
    fun accent(aura: Color): Color {
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(
            android.graphics.Color.rgb((aura.red * 255).toInt(), (aura.green * 255).toInt(), (aura.blue * 255).toInt()),
            hsv,
        )
        if (hsv[1] < 0.18f) return NeutralAccent
        hsv[1] = hsv[1].coerceAtMost(0.75f)
        hsv[2] = hsv[2].coerceAtLeast(0.85f)
        return Color(android.graphics.Color.HSVToColor(hsv))
    }

    /** Aura suavizada hacia blanco (0 = blanco suave, 1 = aura); conserva el tono. */
    fun softAura(aura: Color, t: Float = 0.6f): Color = lerpColor(SoftWhite, aura, t)
}

fun lerpColor(from: Color, to: Color, t: Float): Color = Color(
    red = from.red + (to.red - from.red) * t,
    green = from.green + (to.green - from.green) * t,
    blue = from.blue + (to.blue - from.blue) * t,
    alpha = from.alpha + (to.alpha - from.alpha) * t,
)

/**
 * Global palette service: extracts the accent color from the current
 * song's album art in the background, with an LRU cache keyed by sampled
 * content hash. UI animates toward [aura] with ~440ms.
 */
object AuraPalette {

    private const val FALLBACK = 0xFFFF3B30

    private val _aura = MutableStateFlow(Color(FALLBACK))
    val aura: StateFlow<Color> = _aura

    /** Portada de lo que suena: fondo de las hojas que no tienen una propia. */
    private val _art = MutableStateFlow<ByteArray?>(null)
    val art: StateFlow<ByteArray?> = _art

    private val cache = LinkedHashMap<Long, Color>()

    private fun cacheGet(hash: Long): Color? = synchronized(cache) {
        cache.remove(hash)?.also { cache[hash] = it }
    }

    private fun cachePut(hash: Long, c: Color) = synchronized(cache) {
        cache[hash] = c
        while (cache.size > 60) cache.remove(cache.keys.first())
    }

    /**
     * `lastHash`/`hasLast` se leen y escriben desde varias coroutines
     * independientes (`MainViewModel` las lanza al cambiar de canción y al
     * llegar portada), así que el trío mutable va bajo el mismo lock: sin
     * él dos decodes concurrentes podían publicar ambos y dejar el estado
     * "sin hash" con un hash no nulo (aura bloqueada en el fallback).
     */
    private val stateLock = Any()

    /** Reclamo atómico: devuelve false si este hash ya se está procesando. */
    private fun claim(hash: Long): Boolean = synchronized(stateLock) {
        if (hasLast && hash == lastHash) {
            false
        } else {
            hasLast = true
            lastHash = hash
            true
        }
    }

    private fun isCurrent(hash: Long): Boolean = synchronized(stateLock) {
        hasLast && hash == lastHash
    }

    private fun forget() = synchronized(stateLock) {
        hasLast = false
        lastHash = 0L
    }

    private var lastHash = 0L
    private var hasLast = false

    /** Called when the current song's art becomes available or changes. */
    suspend fun updateForArt(art: ByteArray?) {
        _art.value = art?.takeIf { it.isNotEmpty() }
        if (art == null || art.isEmpty()) {
            forget()
            setAuraTarget(Color(FALLBACK))
            return
        }
        val hash = fnv1aBytesSampled(art)
        if (!claim(hash)) return
        cacheGet(hash)?.let {
            setAuraTarget(it)
            return
        }
        try {
            // Small delay so the navigation transition does not compete
            // with the decode, then a tiny palette for speed.
            delay(80)
            if (!isCurrent(hash)) return
            val color = withContext(Dispatchers.Default) {
                // Muestreo calculado desde las dimensiones reales: un
                // inSampleSize fijo de 8 descartaba hasta 64x de los píxeles
                // incluso para una miniatura de 40 dp.
                val opts = BitmapFactory.Options().apply { inSampleSize = 1 }
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(art, 0, art.size, bounds)
                var sample = 1
                val maxSide = maxOf(bounds.outWidth, bounds.outHeight)
                // El palette solo necesita ~128px: por encima de eso el
                // coste de decodificar crece sin mejorar el color.
                while (maxSide / sample > AURA_TARGET_PX * 2) sample *= 2
                opts.inSampleSize = sample
                val bmp = BitmapFactory.decodeByteArray(art, 0, art.size, opts) ?: return@withContext null
                val picked = pickCoverColor(bmp)
                bmp.recycle()
                picked
            } ?: return setAuraTarget(Color(FALLBACK))
            val c = Color(color).copy(alpha = 1f)
            cachePut(hash, c)
            if (isCurrent(hash)) setAuraTarget(c)
        } catch (e: CancellationException) {
            // CancellationException es un IllegalStateException: sin esto el
            // "cancelar" se convertía en un aura de fallback publicada.
            throw e
        } catch (_: Exception) {
            setAuraTarget(Color(FALLBACK))
        }
    }

    /** Lado máximo en píxeles que necesita el extractor de paleta. */
    private const val AURA_TARGET_PX = 128

    /** Animated target so color changes glide (~440ms) like the original;
     *  the UI animates toward it, here we only publish the target. */
    private fun setAuraTarget(target: Color) {
        _aura.value = target
    }
}

/** Compose helper: collect the aura flow as an animated color. */
@Composable
fun animatedAura(): Color = LocalAnimatedAura.current.value

/**
 * El aura animada solo si [needed]; si no, un color fijo sin leer el estado.
 * Leer [animatedAura] suscribe a la animación del color (440 ms al cambiar
 * de canción): en elementos repetidos (celdas del grid, filas, botones)
 * recomponía cientos de ellos en cada fotograma y daba tirones, p. ej. al
 * abrir el reproductor mientras cambiaba el color. Con esto solo se
 * recomponen los que usan el color (el que suena, el seleccionado…).
 */
/**
 * El estado del aura animada SIN leerlo: para leerlo en la fase de dibujo
 * (`{ state.value }` en un Canvas o graphicsLayer) y que la animación del
 * color solo redibuje, sin recomponer la pantalla entera.
 */
@Composable
fun auraState(): State<Color> = LocalAnimatedAura.current

@Composable
fun auraIf(needed: Boolean): Color = if (needed) LocalAnimatedAura.current.value else EighthTheme.Primary

private val LocalAnimatedAura = compositionLocalOf<State<Color>> { mutableStateOf(EighthTheme.Primary) }

@Composable
fun AuraProvider(content: @Composable () -> Unit) {
    val aura by AuraPalette.aura.collectAsStateWithLifecycle()
    val animated = animateColorAsState(
        targetValue = aura,
        animationSpec = tween(durationMillis = 440, easing = EighthTheme.EasingStandard),
        label = "aura",
    )
    CompositionLocalProvider(LocalAnimatedAura provides animated, content = content)
}

/**
 * Color representativo de una portada (miniatura ~128 px), compartido por
 * el aura y la ficha de álbum:
 * - entre los colores vivos (vibrant, light/dark vibrant) gana el que más
 *   superficie ocupa, si ocupa algo apreciable (≥ 4 %);
 * - si no, el dominante; si apenas tiene color (gris, blanco y negro),
 *   un gris neutro en vez de inventar un tono.
 */
fun pickCoverColor(bitmap: android.graphics.Bitmap): Int {
    val palette = Palette.from(bitmap).maximumColorCount(16).clearFilters().generate()
    val total = palette.swatches.sumOf { it.population }.coerceAtLeast(1)
    val vivid = listOfNotNull(palette.vibrantSwatch, palette.lightVibrantSwatch, palette.darkVibrantSwatch)
        .filter { it.population.toFloat() / total >= 0.04f }
        .maxByOrNull { it.population }
    if (vivid != null) return vivid.rgb
    val dominant = palette.dominantSwatch ?: return EighthTheme.NeutralAccent.toArgb()
    return if (dominant.hsl[1] < 0.18f || dominant.hsl[2] < 0.08f || dominant.hsl[2] > 0.92f) {
        EighthTheme.NeutralAccent.toArgb()
    } else {
        dominant.rgb
    }
}
