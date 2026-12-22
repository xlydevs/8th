package com.xly.u_8th.ui.components

import com.xly.u_8th.ui.theme.animatedAura
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.xly.u_8th.ui.theme.AuraPalette
import com.xly.u_8th.ui.theme.EighthTheme

/**
 * Hoja modal de la app: el negro de la biblioteca con la portada difuminada
 * y su halo detrás ([art], [color]; sin ellos, los de lo que suena).
 * Todas son iguales, a pantalla completa ([fullScreen]) o tan altas como su
 * contenido (menús), sin marcos ni grises.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GlassBottomSheet(
    onDismiss: () -> Unit,
    fullScreen: Boolean = true,
    art: ByteArray? = null,
    color: Color? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val nowArt by AuraPalette.art.collectAsStateWithLifecycle()
    val tint = color ?: animatedAura()
    val flingGuard = remember { FlingToSheetGuard() }
    val radius = if (fullScreen) EighthTheme.RadiusL else EighthTheme.RadiusXL
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        // Un menú va sobre otra pantalla igual de oscura: algo más de tinte
        // y de velo lo separan sin necesitar un marco.
        containerColor = if (fullScreen) EighthTheme.Background else EighthTheme.popupSurface(tint),
        contentColor = EighthTheme.TextPrimary,
        scrimColor = Color.Black.copy(alpha = if (fullScreen) 0.32f else 0.55f),
        shape = RoundedCornerShape(topStart = radius, topEnd = radius),
        tonalElevation = 0.dp,
        dragHandle = null,
        // En un menú el fondo llega hasta abajo, bajo la barra de gestos.
        contentWindowInsets = { if (fullScreen) BottomSheetDefaults.windowInsets else WindowInsets(0) },
    ) {
        Box(if (fullScreen) Modifier.fillMaxHeight() else Modifier) {
            // Detrás de TODA la hoja, tirador incluido.
            Box(Modifier.matchParentSize()) { LibraryBackdrop(art = art ?: nowArt.takeIf { color == null }, aura = { tint }) }
            Column(if (fullScreen) Modifier.fillMaxHeight() else Modifier.navigationBarsPadding()) {
                Box(
                    // A pantalla completa el tirador baja bajo la barra de estado / notch.
                    Modifier.fillMaxWidth().then(if (fullScreen) Modifier.windowInsetsPadding(TopSafeInsets) else Modifier),
                    contentAlignment = Alignment.Center,
                ) {
                    SheetHandle(Modifier.padding(bottom = 14.dp))
                }
                Column(
                    Modifier
                        .then(if (fullScreen) Modifier.weight(1f) else Modifier)
                        .nestedScroll(flingGuard)
                        .padding(horizontal = if (fullScreen) 16.dp else 12.dp),
                    content = content,
                )
            }
        }
    }
}

/**
 * Reparto del gesto entre la lista y la hoja de Material, como en iOS: un
 * gesto que empezó desplazando la lista no mueve la hoja aunque la lista
 * llegue arriba a mitad de camino, y el impulso sobrante de un fling
 * tampoco le llega. Antes, al subir rápido por un álbum largo, el resto
 * del gesto arrastraba la hoja hacia abajo y la cerraba. Con la lista ya
 * arriba, tirar hacia abajo sigue cerrándola.
 */
private class FlingToSheetGuard : NestedScrollConnection {
    private var listScrolled = false
    private var draggingSheet = false

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (source != NestedScrollSource.UserInput) return Offset.Zero
        if (consumed.y != 0f && !draggingSheet) listScrolled = true
        if (listScrolled) return available
        if (available.y > 0f) draggingSheet = true
        return Offset.Zero
    }

    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
        // Fin del gesto: la hoja solo recibe impulso si era ella la arrastrada.
        val pass = draggingSheet
        listScrolled = false
        draggingSheet = false
        return if (pass) Velocity.Zero else available
    }
}

@Composable
internal fun SheetHandle(modifier: Modifier = Modifier) {
    Box(
        modifier
            .padding(top = 8.dp)
            .width(36.dp)
            .height(4.dp)
            .background(Color.White.copy(alpha = 0.22f), RoundedCornerShape(50)),
    )
}

/** Barra de estado + recorte de pantalla (notch), solo el lado superior. */
internal val TopSafeInsets: WindowInsets
    @Composable get() = WindowInsets.statusBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Top)

/** Icono sobre un cuadrado tintado (cabeceras de hojas). */
@Composable
fun TintedIconBadge(icon: ImageVector, tint: Color, modifier: Modifier = Modifier) {
    Box(
        modifier
            .size(36.dp)
            .background(tint.copy(alpha = 0.14f), RoundedCornerShape(EighthTheme.RadiusS)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(18.dp))
    }
}
