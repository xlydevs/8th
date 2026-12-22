package com.xly.u_8th.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xly.u_8th.domain.Song
import com.xly.u_8th.ui.theme.EighthTheme

/*
 * Hojas de acciones: sustituyen a los menús desplegables de los "···".
 * Suben desde abajo como un panel flotante, con una cabecera que dice sobre
 * qué se actúa (canción, playlist…) y las acciones en grupos de filas
 * grandes, fáciles de tocar con el pulgar.
 */

/** Hoja de acciones, tan alta como su contenido. */
@Composable
fun ActionSheet(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    GlassBottomSheet(onDismiss = onDismiss, heightFraction = 0f) {
        Column(Modifier.padding(bottom = 4.dp), content = content)
    }
}

/** Cabecera con miniatura (o icono), título y subtítulo. */
@Composable
fun ActionSheetHeader(
    title: String,
    subtitle: String?,
    art: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 4.dp, end = 4.dp, bottom = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (art != null) {
            art()
            Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(
                title,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = (-0.3).sp,
                color = EighthTheme.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    subtitle,
                    fontSize = 13.sp,
                    color = EighthTheme.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        trailing?.invoke()
    }
}

/** Cabecera de canción: carátula, título y artista. */
@Composable
fun SongActionHeader(song: Song) {
    ActionSheetHeader(
        title = song.displayTitle,
        subtitle = listOfNotNull(song.artist, song.album).joinToString(" · ").ifEmpty { null },
        art = { SongArtThumb(song, isCurrent = false, size = 52.dp, radius = EighthTheme.RadiusM) },
    )
}

/** Grupo de filas sobre una tarjeta; entre grupos queda un hueco. */
@Composable
fun ActionGroup(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier
            .padding(bottom = 10.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(EighthTheme.RadiusL))
            .background(Color.White.copy(alpha = 0.05f)),
        content = content,
    )
}

/**
 * Fila de acción: icono, texto (y subtítulo opcional) y, a la derecha,
 * [trailing] (valor, interruptor…). [below] va debajo, dentro de la misma
 * fila (selector de columnas, deslizador del crossfade).
 */
@Composable
fun ActionRow(
    icon: ImageVector,
    label: String,
    onClick: (() -> Unit)?,
    subtitle: String? = null,
    enabled: Boolean = true,
    destructive: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
    below: (@Composable () -> Unit)? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val bg by animateColorAsState(
        if (pressed) Color.White.copy(alpha = 0.07f) else Color.Transparent,
        tween(120),
        label = "actionRow",
    )
    val fg = when {
        !enabled -> EighthTheme.TextTertiary
        destructive -> EighthTheme.Danger
        else -> EighthTheme.TextPrimary
    }
    Column(
        Modifier
            .fillMaxWidth()
            .background(bg)
            .then(
                if (onClick != null) {
                    Modifier.clickable(
                        interactionSource = interaction,
                        indication = null,
                        enabled = enabled,
                        role = Role.Button,
                        onClick = onClick,
                    )
                } else {
                    Modifier
                },
            )
            .padding(horizontal = 16.dp),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 54.dp)
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = fg, modifier = Modifier.size(22.dp))
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    label,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = (-0.2).sp,
                    color = fg,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (subtitle != null) {
                    Text(
                        subtitle,
                        fontSize = 12.sp,
                        color = EighthTheme.TextTertiary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (trailing != null) {
                Spacer(Modifier.width(10.dp))
                trailing()
            }
        }
        if (below != null) {
            Box(Modifier.padding(start = 38.dp, bottom = 12.dp)) { below() }
        }
    }
}

/** Separador fino entre filas de un mismo grupo (alineado con el texto). */
@Composable
fun ActionDivider() {
    Box(
        Modifier
            .padding(start = 54.dp)
            .fillMaxWidth()
            .height(0.6.dp)
            .background(Color.White.copy(alpha = 0.07f)),
    )
}
