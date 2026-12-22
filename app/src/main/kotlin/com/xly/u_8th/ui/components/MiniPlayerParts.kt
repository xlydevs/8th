package com.xly.u_8th.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.getValue
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xly.u_8th.domain.Song
import com.xly.u_8th.ui.theme.EighthTheme
import com.xly.u_8th.util.AppStrings

/** Color de la portada sobre la tarjeta: nace en ella y se apaga hacia los botones. */
internal fun miniPlayerBrush(tint: Color): Brush =
    Brush.horizontalGradient(listOf(tint.copy(alpha = 0.38f), tint.copy(alpha = 0.16f)))

/** Aire entre el borde de la tarjeta y la portada, igual por los tres lados. */
internal val MiniInset = 9.dp
internal val MiniArtSize = 48.dp
internal val MiniArtRadius = EighthTheme.RadiusXL - MiniInset

/** Esquina concéntrica con la de la tarjeta: su radio menos el margen. */
internal val MiniArtShape = RoundedCornerShape(MiniArtRadius)

@Composable
internal fun MiniArt(song: Song, modifier: Modifier = Modifier) {
    // Con el catálogo: la canción restaurada al arrancar llega sin portada.
    val art: ImageBitmap? = rememberArtBitmap(song.rememberWithCatalogArt().albumArt, targetSize = MiniArtSize)
    if (art != null) {
        Image(
            bitmap = art,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = modifier
                .size(MiniArtSize)
                .clip(MiniArtShape),
        )
    } else {
        ArtPlaceholder(
            modifier = modifier.size(MiniArtSize),
            radius = MiniArtRadius,
            icon = Icons.Rounded.MusicNote,
            iconTint = EighthTheme.TextSecondary,
        )
    }
}

@Composable
internal fun TitleColumn(song: Song) {
    Column {
        Text(
            song.displayTitle,
            fontWeight = FontWeight.SemiBold,
            fontSize = 15.sp,
            lineHeight = 20.sp,
            letterSpacing = (-0.2).sp,
            color = EighthTheme.TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            song.artist ?: song.album ?: AppStrings.UNKNOWN,
            color = EighthTheme.TextSecondary,
            fontSize = 13.sp,
            lineHeight = 18.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun MiniIconButton(icon: androidx.compose.ui.graphics.vector.ImageVector, description: String, onClick: () -> Unit) {
    Box(
        Modifier
            .size(38.dp)
            .pressClickable(pressedScale = 0.8f, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, description, tint = EighthTheme.TextPrimary, modifier = Modifier.size(24.dp))
    }
}

/**
 * Reproducir/pausa con el progreso de la canción alrededor. El anillo mide lo
 * que la portada y va del color de esta; el disco, claro como todos los
 * botones principales.
 */
@Composable
internal fun PlayRing(playing: Boolean, progress: Float, color: Color, onClick: () -> Unit) {
    // La posición llega a saltos: entre uno y otro, el anillo avanza seguido.
    val shown by animateFloatAsState(progress, tween(400, easing = LinearEasing), label = "miniProgress")
    Box(
        Modifier
            .size(MiniArtSize)
            .pressClickable(pressedScale = 0.88f, onClick = onClick)
            .drawBehind {
                val width = 2.5.dp.toPx()
                val topLeft = Offset(width / 2, width / 2)
                val arc = Size(size.width - width, size.height - width)
                drawArc(Color.White.copy(alpha = 0.16f), 0f, 360f, false, topLeft, arc, style = Stroke(width))
                if (shown > 0f) drawArc(color, -90f, 360f * shown, false, topLeft, arc, style = Stroke(width, cap = StrokeCap.Round))
            }
            .padding(5.5.dp)
            .background(EighthTheme.Solid, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        AnimatedPlayPauseIcon(playing, tint = EighthTheme.OnSolid, size = 23.dp)
    }
}
