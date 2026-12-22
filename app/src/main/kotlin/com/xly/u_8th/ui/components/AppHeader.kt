package com.xly.u_8th.ui.components

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xly.u_8th.R
import com.xly.u_8th.ui.theme.EighthTheme
import com.xly.u_8th.ui.theme.animatedAura

/**
 * Cabecera: logo y nombre a la izquierda; a la derecha, botones redondos
 * de cristal (buscar, aleatorio, ajustes).
 */
@Composable
fun AppHeader(
    isSearching: Boolean,
    hasSongs: Boolean,
    selectedAlbumCount: Int,
    isSyncing: Boolean,
    syncDone: Int,
    syncTotal: Int,
    onSearchToggle: () -> Unit,
    onShuffle: () -> Unit,
    onPlaySelected: () -> Unit,
    onSettings: () -> Unit,
    settingsOpen: Boolean,
    modifier: Modifier = Modifier,
) {
    val aura = animatedAura()
    // Transparente: el fondo ambiental (carátula + aura) se ve detrás.
    Box(
        modifier
            .fillMaxWidth()
            .padding(start = 18.dp, end = 16.dp, top = 14.dp, bottom = 6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // Logo: disco blanco sobre contenedor con el color dinámico.
            Box(
                Modifier
                    .size(38.dp)
                    .background(aura, RoundedCornerShape(EighthTheme.RadiusM)),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    painter = painterResource(R.drawable.logo_disc),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(EighthTheme.RadiusM)),
                )
            }
            Spacer(Modifier.width(12.dp))
            Text(
                "8th",
                fontSize = 26.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-1).sp,
                color = EighthTheme.TextPrimary,
            )
            Spacer(Modifier.weight(1f))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassIconButton(
                    icon = Icons.Rounded.Search,
                    contentDescription = "Buscar",
                    active = isSearching,
                    enabled = hasSongs,
                    onClick = onSearchToggle,
                )
                // Con álbumes elegidos, el mismo botón mezcla solo esos (en sólido).
                if (selectedAlbumCount > 0) {
                    Box(
                        Modifier
                            .size(EighthTheme.ButtonSize)
                            .pressClickable(pressedScale = 0.86f, onClick = onPlaySelected)
                            .background(EighthTheme.Solid, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Rounded.Shuffle,
                            contentDescription = "Aleatorio de $selectedAlbumCount álbumes",
                            tint = EighthTheme.OnSolid,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                } else {
                    GlassIconButton(
                        icon = Icons.Rounded.Shuffle,
                        contentDescription = "Aleatorio todo",
                        enabled = hasSongs,
                        onClick = onShuffle,
                    )
                }
                GlassIconButton(
                    icon = Icons.Rounded.MoreHoriz,
                    contentDescription = "Ajustes",
                    active = settingsOpen,
                    onClick = onSettings,
                    content = if (isSyncing) {
                        {
                            CircularProgressIndicator(
                                progress = { if (syncTotal > 0) (syncDone.toFloat() / syncTotal).coerceIn(0f, 1f) else 0f },
                                strokeWidth = 2.dp,
                                color = EighthTheme.accent(aura),
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    } else {
                        null
                    },
                )
            }
        }
    }
}
