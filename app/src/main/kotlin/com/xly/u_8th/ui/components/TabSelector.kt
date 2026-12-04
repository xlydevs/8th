package com.xly.u_8th.ui.components

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.lerp
import kotlin.math.abs
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xly.u_8th.domain.ViewTab
import com.xly.u_8th.ui.theme.EighthTheme

/**
 * Pestañas Listas/Álbumes/Cola como cápsulas que se reparten el ancho: la activa en sólido
 * (como el botón Reproducir de las fichas), las demás en cristal tenue. El
 * relleno sigue al pager en vivo ([pagerPosition] = página + fracción), así
 * acompaña al dedo al deslizar en vez de esperar a que la página se asiente.
 */
@Composable
fun TabSelector(
    pagerPosition: () -> Float,
    onTabSelected: (ViewTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        for (tab in ViewTab.entries) {
            TabPill(tab, pagerPosition, Modifier.weight(1f)) { onTabSelected(tab) }
        }
    }
}

@Composable
private fun TabPill(
    tab: ViewTab,
    pagerPosition: () -> Float,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    // 1 cuando el pager está en esta pestaña, 0 a una pestaña de distancia.
    val amount by remember(tab) {
        derivedStateOf { (1f - abs(pagerPosition() - tab.ordinal)).coerceIn(0f, 1f) }
    }
    val fg = lerp(EighthTheme.TextPrimary, EighthTheme.OnSolid, amount)
    val bg = lerp(Color.White.copy(alpha = 0.07f), EighthTheme.Solid, amount)
    Row(
        modifier
            .height(38.dp)
            .clip(CircleShape)
            .background(bg)
            .selectable(
                selected = amount > 0.5f,
                interactionSource = remember(tab) { MutableInteractionSource() },
                indication = null,
                role = Role.Tab,
                onClick = onClick,
            )
            // Poco relleno: con tres partes iguales en ~360 dp "Álbumes" justo cabe.
            .padding(horizontal = 6.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            when (tab) {
                ViewTab.PLAYLISTS -> Icons.AutoMirrored.Rounded.PlaylistPlay
                ViewTab.ALBUMS -> Icons.Rounded.Album
                ViewTab.QUEUE -> Icons.AutoMirrored.Rounded.QueueMusic
            },
            null,
            tint = fg,
            modifier = Modifier.size(16.dp),
        )
        Spacer(Modifier.width(6.dp))
        Text(
            when (tab) {
                ViewTab.PLAYLISTS -> "Listas"
                ViewTab.ALBUMS -> "Álbumes"
                ViewTab.QUEUE -> "Cola"
            },
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = (-0.1).sp,
            color = fg,
            maxLines = 1,
        )
    }
}
