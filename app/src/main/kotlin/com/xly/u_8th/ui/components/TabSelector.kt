package com.xly.u_8th.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xly.u_8th.domain.ViewTab
import com.xly.u_8th.ui.theme.EighthTheme
import kotlin.math.abs

/**
 * Pestañas como cápsulas: la activa en sólido (como el botón Reproducir de
 * las fichas), las demás en cristal tenue. Se reparten el ancho si caben y,
 * si no (pantalla estrecha, letra grande), la fila se desplaza sola hasta la
 * activa. El relleno sigue al pager en vivo ([pagerPosition] = página +
 * fracción), así acompaña al dedo al deslizar en vez de esperar a que la
 * página se asiente.
 */
@Composable
fun TabSelector(
    pagerPosition: () -> Float,
    onTabSelected: (ViewTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier.fillMaxWidth().padding(top = 8.dp, bottom = 10.dp)) {
        val width = maxWidth
        Row(
            Modifier
                .horizontalScroll(rememberScrollState())
                .widthIn(min = width)
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            for (tab in ViewTab.entries) {
                TabPill(tab, pagerPosition, Modifier.padding(end = if (tab == ViewTab.entries.last()) 0.dp else 6.dp)) {
                    onTabSelected(tab)
                }
            }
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
    val selected by remember(tab) { derivedStateOf { amount > 0.5f } }
    val intoView = remember { BringIntoViewRequester() }
    LaunchedEffect(selected) { if (selected) intoView.bringIntoView() }
    val fg = lerp(EighthTheme.TextPrimary, EighthTheme.OnSolid, amount)
    val bg = lerp(Color.White.copy(alpha = 0.07f), EighthTheme.Solid, amount)
    Box(
        modifier
            .bringIntoViewRequester(intoView)
            .height(36.dp)
            .clip(CircleShape)
            .background(bg)
            .selectable(
                selected = selected,
                interactionSource = remember(tab) { MutableInteractionSource() },
                indication = null,
                role = Role.Tab,
                onClick = onClick,
            )
            .padding(horizontal = 11.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            when (tab) {
                ViewTab.HOME -> "Inicio"
                ViewTab.ALBUMS -> "Álbumes"
                ViewTab.ARTISTS -> "Artistas"
                ViewTab.SONGS -> "Canciones"
                ViewTab.PLAYLISTS -> "Listas"
            },
            fontSize = 13.5.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = (-0.1).sp,
            color = fg,
            maxLines = 1,
        )
    }
}
