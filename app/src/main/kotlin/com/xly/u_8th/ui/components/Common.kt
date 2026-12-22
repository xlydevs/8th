package com.xly.u_8th.ui.components

import com.xly.u_8th.ui.theme.animatedAura
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.draw.scale
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.remember
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.sp
import com.xly.u_8th.ui.theme.EighthTheme
import com.xly.u_8th.ui.theme.auraIf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// ---------------------------------------------------------------------------
// Glass surface modifier (translucent fill + hairline border + soft shadow;
// like the original, cards never blur — only fixed chrome blurred, and the
// near-solid dark background makes the translucent fill visually equivalent).
// ---------------------------------------------------------------------------

/** El relleno común de la app: plano y sin filo. Con [accent] se tiñe (estado activo). */
fun Modifier.glass(
    shape: Shape = CircleShape,
    accent: Color? = null,
): Modifier = this
    .clip(shape)
    .background(accent?.copy(alpha = 0.18f) ?: EighthTheme.Fill)

/**
 * Tarjeta/fila de lista común (canciones, cola, playlists, álbumes): un
 * relleno plano sin filo. La activa (sonando, seleccionada) se tiñe con el
 * acento.
 */
fun Modifier.glassCard(
    active: Boolean = false,
    accent: Color = EighthTheme.Primary,
    shape: Shape = RoundedCornerShape(EighthTheme.RadiusM),
): Modifier = this
    .clip(shape)
    .background(if (active) accent.copy(alpha = 0.15f) else EighthTheme.RowFill)

/**
 * Superficie de diálogos y tarjetas flotantes: el negro de la app teñido con
 * la portada que suena y un halo arriba, como el fondo de las hojas.
 */
@Composable
fun Modifier.glassPopup(shape: Shape = RoundedCornerShape(EighthTheme.RadiusXL)): Modifier {
    val aura = animatedAura()
    return this
        .shadow(24.dp, shape, spotColor = Color.Black.copy(alpha = 0.6f), ambientColor = Color.Transparent)
        .clip(shape)
        .background(EighthTheme.popupSurface(aura))
        .drawBehind {
            drawRect(
                Brush.radialGradient(
                    listOf(EighthTheme.accent(aura).copy(alpha = 0.12f), Color.Transparent),
                    center = Offset(size.width * 0.2f, 0f),
                    radius = size.width.coerceAtLeast(1f),
                ),
            )
        }
}

/**
 * Botón de texto en cápsula. [primary]: relleno claro con tinta oscura; con
 * [color] (rojo para borrar) pasa a un tinte de ese color. Si no, el relleno
 * común. Mide de alto lo mismo que los botones redondos.
 */
@Composable
fun PillButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    primary: Boolean = false,
    enabled: Boolean = true,
    color: Color? = null,
) {
    val fg = when {
        !primary -> EighthTheme.TextPrimary
        color != null -> color
        else -> EighthTheme.OnSolid
    }
    Row(
        modifier
            .pressClickable(enabled = enabled, pressedScale = 0.95f, onClick = onClick)
            .graphicsLayer { alpha = if (enabled) 1f else 0.45f }
            .then(
                if (primary) {
                    Modifier
                        .clip(CircleShape)
                        .background(color?.copy(alpha = 0.16f) ?: EighthTheme.Solid)
                } else {
                    Modifier.glass()
                },
            )
            .heightIn(min = EighthTheme.ButtonSize)
            // 14 dp: en pantallas de ~360 dp "Reproducir" no cabía con 18.
            .padding(horizontal = 14.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(label, color = fg, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

// ---------------------------------------------------------------------------
// Press feedback: the app draws no ripples (glass look), so tappable chrome
// shrinks slightly on press and springs back instead.
// ---------------------------------------------------------------------------

/**
 * [clickable] sin ripple con un leve encogimiento elástico al pulsar.
 * [pressedScale] 1f desactiva la escala (filas largas donde molestaría).
 */
@Composable
fun Modifier.pressClickable(
    enabled: Boolean = true,
    pressedScale: Float = 0.9f,
    role: Role? = Role.Button,
    onClickLabel: String? = null,
    onClick: () -> Unit,
): Modifier {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) pressedScale else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "pressScale",
    )
    return this
        .scale(scale)
        .clickable(
            interactionSource = source,
            indication = null,
            enabled = enabled,
            role = role,
            onClickLabel = onClickLabel,
            onClick = onClick,
        )
}

// ---------------------------------------------------------------------------
// Botón de icono redondo, el mismo en toda la app.
// ---------------------------------------------------------------------------

@Composable
fun GlassIconButton(
    icon: ImageVector,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = EighthTheme.ButtonSize,
    iconSize: Dp = size * 0.5f,
    active: Boolean = false,
    enabled: Boolean = true,
    tint: Color = EighthTheme.TextPrimary.copy(alpha = 0.9f),
    // Sin círculo de cristal: para acciones secundarias dentro de una fila.
    plain: Boolean = false,
    /** Sustituye al icono (p. ej. un progreso). */
    content: (@Composable () -> Unit)? = null,
) {
    val accent = EighthTheme.accent(auraIf(active))
    val iconColor by animateColorAsState(
        when {
            !enabled -> EighthTheme.TextTertiary
            active -> accent
            else -> tint
        },
        tween(220), label = "glassIcon",
    )
    Box(
        modifier = modifier
            .size(size)
            .pressClickable(enabled = enabled, pressedScale = 0.86f, onClick = onClick)
            .graphicsLayer { alpha = if (enabled) 1f else 0.55f }
            .then(if (plain) Modifier else Modifier.glass(accent = if (active) accent else null)),
        contentAlignment = Alignment.Center,
    ) {
        if (content != null) content() else Icon(
            icon,
            contentDescription = contentDescription,
            tint = iconColor,
            modifier = Modifier.size(iconSize),
        )
    }
}

// ---------------------------------------------------------------------------
// Barra de progreso: pista fina sin pulgar que engorda al agarrarla.
// Toque para saltar; arrastre para buscar.
// ---------------------------------------------------------------------------

@Composable
fun AquaSlider(
    progress: Float,
    onSeek: (Float) -> Unit,
    modifier: Modifier = Modifier,
    scrubbing: Boolean = false,
    /**
     * Recibe la fracción (0..1) del punto tocado: quien lo use puede fijar
     * ahí el valor inicial del arrastre en vez de esperar al primer
     * [onSeek] (si no, la barra vuelve a pintar la posición viva del
     * reproductor y salta hacia atrás en cada agarre).
     */
    onScrubStart: (fraction: Float) -> Unit = {},
    onScrubEnd: (Float) -> Unit = {},
    activeColor: Color? = null,
    touchHeight: Dp = 48.dp,
    compact: Boolean = false,
    gestureKey: Any? = Unit,
    onScrubCancel: () -> Unit = {},
) {
    val currentSeek by rememberUpdatedState(onSeek)
    val currentStart by rememberUpdatedState(onScrubStart)
    val currentEnd by rememberUpdatedState(onScrubEnd)
    val currentCancel by rememberUpdatedState(onScrubCancel)
    var width by remember { mutableFloatStateOf(0f) }

    fun fractionAt(x: Float): Float = (if (width > 0f) x / width else 0f).coerceIn(0f, 1f)

    // Latest fraction seen this gesture: onScrubEnd gets the live value,
    // not the `progress` captured when the callback was created. No hace
    // falta indexar por `progress`: `seekTo` ya lo fija en cada gesto y en el
    // arranque, así que una clave por progreso solo generaba estado nuevo en
    // cada tick de posición del reproductor.
    var latestFraction by remember { mutableFloatStateOf(progress) }

    fun seekTo(fraction: Float) {
        latestFraction = fraction
        currentSeek(fraction)
    }

    Box(
        modifier = modifier
            .semantics {
                contentDescription = "Posición de reproducción"
                progressBarRangeInfo = ProgressBarRangeInfo(progress.coerceIn(0f, 1f), 0f..1f)
                setProgress { value ->
                    if (!value.isFinite()) false else {
                        val target = value.coerceIn(0f, 1f)
                        currentStart(target)
                        seekTo(target)
                        currentEnd(latestFraction)
                        true
                    }
                }
            }
            .onSizeChanged { width = it.width.toFloat() }
            .pointerInput(gestureKey) {
                detectTapGestures(
                    onTap = { offset -> seekTo(fractionAt(offset.x)) },
                )
            }
            .pointerInput(gestureKey) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        val fraction = fractionAt(offset.x)
                        currentStart(fraction)
                        seekTo(fraction)
                    },
                    onDragEnd = { currentEnd(latestFraction) },
                    onDragCancel = { currentCancel() },
                ) { change, _ ->
                    change.consume()
                    seekTo(fractionAt(change.position.x))
                }
            }
            .heightIn(min = touchHeight),
        contentAlignment = Alignment.CenterStart,
    ) {
        // Pista redondeada sin pulgar: al agarrarla engorda con un muelle
        // y el tramo reproducido se ilumina (estilo reproductores actuales).
        val thickness by animateDpAsState(
            when {
                compact -> 2.dp
                scrubbing -> 9.dp
                else -> 4.dp
            },
            spring(dampingRatio = 0.7f, stiffness = 600f),
            label = "sliderThickness",
        )
        val playedColor by animateColorAsState(
            if (scrubbing) Color.White else (activeColor ?: Color.White.copy(alpha = 0.85f)),
            tween(160),
            label = "sliderPlayed",
        )
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(thickness),
        ) {
            val r = CornerRadius(size.height / 2f, size.height / 2f)
            drawRoundRect(
                color = Color.White.copy(alpha = if (scrubbing) 0.22f else 0.14f),
                size = size,
                cornerRadius = r,
            )
            val played = size.width * progress.coerceIn(0f, 1f)
            if (played > 0f) {
                clipPath(Path().apply { addRoundRect(RoundRect(0f, 0f, size.width, size.height, r)) }) {
                    drawRect(color = playedColor, size = Size(played, size.height))
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Aviso propio (toast): icono + mensaje; entra subiendo, se oculta solo y
// se cierra al tocarlo.
// ---------------------------------------------------------------------------

/**
 * @param scope scope de la composición propietaria: los `delay` de auto-ocultado
 *  deben morir con ella. Un scope propio sin `Job` nunca se cancelaba, así que
 *  cada navegación al reproductor dejaba coroutines vivas sujetando este
 *  objeto y sus `MutableState` hasta que expiraban.
 */
class NotificationState(private val scope: CoroutineScope) {
    var message by mutableStateOf<String?>(null)
        private set
    var icon by mutableStateOf<ImageVector?>(null)
        private set
    var iconTint by mutableStateOf<Color?>(null)
        private set
    var visible by mutableStateOf(false)
        private set

    private val seq = mutableIntStateOf(0)

    fun show(text: String, icon: ImageVector, tint: Color? = null, durationMs: Long = 2000) {
        seq.intValue++
        message = text
        this.icon = icon
        this.iconTint = tint
        visible = true
        val mySeq = seq.intValue
        scope.launch {
            delay(durationMs)
            if (seq.intValue == mySeq) visible = false
        }
    }

    fun dismiss() {
        visible = false
    }
}

@Composable
fun GlassNotification(
    state: NotificationState,
    bottomPadding: Dp,
    modifier: Modifier = Modifier,
) {
    androidx.compose.animation.AnimatedVisibility(
        visible = state.visible && state.message != null,
        enter = androidx.compose.animation.fadeIn(
            animationSpec = androidx.compose.animation.core.tween(320, easing = EighthTheme.EasingOutCubic),
        ) + androidx.compose.animation.slideInVertically(
            animationSpec = androidx.compose.animation.core.tween(320, easing = EighthTheme.EasingOutCubic),
            initialOffsetY = { it / 8 },
        ),
        exit = androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(200)),
        modifier = modifier,
    ) {
        Box(
            Modifier
                .padding(horizontal = 12.dp)
                .padding(bottom = bottomPadding)
                .fillMaxWidth()
                .glassPopup(RoundedCornerShape(EighthTheme.RadiusL))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) { state.dismiss() }
                .padding(horizontal = 16.dp, vertical = 13.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val tint = state.iconTint ?: EighthTheme.TextSecondary
                Icon(
                    state.icon ?: Icons.Rounded.Close,
                    null,
                    tint = tint,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    state.message ?: "",
                    color = EighthTheme.TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    lineHeight = 17.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

/**
 * Botón "⋯" de las filas (canciones, cola, playlists): tres puntos finos en
 * tono discreto; al pulsar, un círculo suave, y con el menú abierto queda
 * marcado con el acento.
 */
@Composable
fun RowMoreButton(
    open: Boolean,
    onClick: () -> Unit,
    contentDescription: String,
    modifier: Modifier = Modifier,
) {
    val accent = EighthTheme.accent(auraIf(open))
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val bg by animateColorAsState(
        when {
            open -> accent.copy(alpha = 0.16f)
            pressed -> Color.White.copy(alpha = 0.08f)
            else -> Color.Transparent
        },
        tween(160), label = "moreBg",
    )
    val dots by animateColorAsState(
        if (open) accent else EighthTheme.TextTertiary,
        tween(160), label = "moreDots",
    )
    val scale by androidx.compose.animation.core.animateFloatAsState(
        if (pressed) 0.88f else 1f, tween(120), label = "moreScale",
    )
    Box(
        modifier
            .size(40.dp)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClickLabel = contentDescription,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        androidx.compose.foundation.Canvas(
            Modifier
                .size(32.dp)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .background(bg, CircleShape),
        ) {
            val r = 1.8.dp.toPx()
            val gap = 5.5.dp.toPx()
            val cy = size.height / 2
            val cx = size.width / 2
            for (i in -1..1) drawCircle(dots, radius = r, center = Offset(cx + i * gap, cy))
        }
    }
}
