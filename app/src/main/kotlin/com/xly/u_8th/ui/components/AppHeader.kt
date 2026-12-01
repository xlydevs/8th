package com.xly.u_8th.ui.components

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xly.u_8th.R
import com.xly.u_8th.domain.ViewTab
import com.xly.u_8th.ui.theme.EighthTheme
import com.xly.u_8th.ui.theme.animatedAura

/**
 * Top app bar: logo + title + action buttons + overflow menu.
 */
@Composable
fun AppHeader(
    isSearching: Boolean,
    hasSongs: Boolean,
    currentTab: ViewTab,
    isReorderingAlbums: Boolean,
    selectedAlbumCount: Int,
    isSyncing: Boolean,
    syncDone: Int,
    syncTotal: Int,
    downloading: Boolean,
    downloadProgress: Float?,
    onSearchToggle: () -> Unit,
    onDownload: () -> Unit,
    onShuffle: () -> Unit,
    onPlaySelected: () -> Unit,
    onPickFolder: () -> Unit,
    onShowInfo: () -> Unit,
    onToggleReorder: () -> Unit,
    onSyncLyrics: () -> Unit,
    gridColumns: Int?,
    onSetGridColumns: (Int?) -> Unit,
    onRemoteAccess: () -> Unit,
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
                    .background(aura, RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    painter = painterResource(R.drawable.logo_disc),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(12.dp)),
                )
            }
            Spacer(Modifier.width(12.dp))
            Text(
                "8th",
                fontSize = 24.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = (-0.8).sp,
                color = EighthTheme.TextPrimary,
            )
            Spacer(Modifier.weight(1f))
            if (selectedAlbumCount > 0) {
                // Acción contextual destacada, fuera de la cápsula.
                Box(
                    Modifier
                        .size(HeaderButtonSize)
                        .clip(CircleShape)
                        .background(EighthTheme.Solid)
                        .pressClickable(pressedScale = 0.88f, onClick = onPlaySelected),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Rounded.Shuffle,
                        contentDescription = "Aleatorio de $selectedAlbumCount álbumes",
                        tint = EighthTheme.OnSolid,
                        modifier = Modifier.size(HeaderIconSize),
                    )
                }
                Spacer(Modifier.width(8.dp))
            }
            HeaderToolbar {
                ToolbarButton(
                    index = 0,
                    icon = Icons.Rounded.Search,
                    contentDescription = "Buscar",
                    active = isSearching,
                    enabled = hasSongs,
                    onClick = onSearchToggle,
                )
                ToolbarButton(
                    index = 1,
                    icon = Icons.Rounded.Shuffle,
                    contentDescription = "Aleatorio todo",
                    enabled = hasSongs,
                    onClick = onShuffle,
                )
                ToolbarButton(
                    index = 2,
                    icon = Icons.Rounded.Download,
                    contentDescription = "Descargar de YouTube",
                    active = downloading,
                    onClick = onDownload,
                    content = if (downloading) {
                        { DownloadRing(downloadProgress) }
                    } else {
                        null
                    },
                )
                OverflowMenuButton(
                    hasSongs = hasSongs,
                    currentTab = currentTab,
                    isReorderingAlbums = isReorderingAlbums,
                    isSyncing = isSyncing,
                    syncDone = syncDone,
                    syncTotal = syncTotal,
                    onPickFolder = onPickFolder,
                    onShowInfo = onShowInfo,
                    onToggleReorder = onToggleReorder,
                    onSyncLyrics = onSyncLyrics,
                    gridColumns = gridColumns,
                    onSetGridColumns = onSetGridColumns,
                    onRemoteAccess = onRemoteAccess,
                )
            }
        }
    }
}

/** Icono de descarga rodeado por el progreso (indeterminado sin %). */
@Composable
private fun DownloadRing(progress: Float?) {
    val accent = EighthTheme.accent(animatedAura())
    Box(contentAlignment = Alignment.Center) {
        if (progress == null) {
            CircularProgressIndicator(strokeWidth = 2.dp, color = accent, modifier = Modifier.size(26.dp))
        } else {
            CircularProgressIndicator(
                progress = { progress },
                strokeWidth = 2.dp,
                color = accent,
                trackColor = Color.White.copy(alpha = 0.12f),
                gapSize = 0.dp,
                modifier = Modifier.size(26.dp),
            )
        }
        Icon(Icons.Rounded.Download, contentDescription = "Descargando", tint = accent, modifier = Modifier.size(15.dp))
    }
}

private val HeaderButtonSize = 40.dp
private val HeaderIconSize = 21.dp

/**
 * Qué botón de la cápsula manda: el que se está pulsando, el recién pulsado
 * (un instante, para que el gesto se vea aunque el toque sea corto) o el
 * que está activo (búsqueda abierta, menú desplegado). Ese crece y los
 * demás encogen.
 */
@Stable
private class ToolbarFocus {
    var pressed by mutableStateOf<Int?>(null)
    var pulse by mutableStateOf<Int?>(null)
    val active = mutableStateMapOf<Int, Boolean>()
    val focused: Int? get() = pressed ?: pulse ?: active.entries.firstOrNull { it.value }?.key
}

private val LocalToolbarFocus = compositionLocalOf { ToolbarFocus() }

/**
 * Cápsula de cristal que agrupa las acciones de la cabecera: el mismo
 * cristal que el resto de controles, sin sombra.
 */
@Composable
private fun HeaderToolbar(content: @Composable RowScope.() -> Unit) {
    val focus = remember { ToolbarFocus() }
    CompositionLocalProvider(LocalToolbarFocus provides focus) {
        Row(
            Modifier
                .height(HeaderButtonSize + 4.dp)
                .glass()
                .padding(horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )
    }
}

/**
 * Botón de la cápsula: sin caja propia, solo un halo. Con muelle, el
 * enfocado se ensancha y agranda el icono mientras los otros encogen.
 */
@Composable
private fun ToolbarButton(
    index: Int,
    icon: ImageVector?,
    contentDescription: String?,
    onClick: () -> Unit,
    active: Boolean = false,
    enabled: Boolean = true,
    content: (@Composable () -> Unit)? = null,
) {
    val aura = animatedAura()
    val focus = LocalToolbarFocus.current
    val scope = rememberCoroutineScope()
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    LaunchedEffect(pressed) {
        if (pressed) focus.pressed = index else if (focus.pressed == index) focus.pressed = null
    }
    LaunchedEffect(active) { focus.active[index] = active }

    val focused = focus.focused
    val springSpec = spring<Float>(dampingRatio = 0.6f, stiffness = 520f)
    val width by animateDpAsState(
        when (focused) {
            null -> HeaderButtonSize
            index -> HeaderButtonSize + 14.dp
            else -> HeaderButtonSize - 6.dp
        },
        spring(dampingRatio = 0.6f, stiffness = 520f), label = "toolbarWidth",
    )
    val iconScale by animateFloatAsState(
        when (focused) {
            null -> 1f
            index -> 1.15f
            else -> 0.82f
        },
        springSpec, label = "toolbarIcon",
    )
    val halo by animateColorAsState(
        when {
            pressed -> EighthTheme.GlassPressed
            active -> EighthTheme.SelectedFill
            focused == index -> Color.White.copy(alpha = 0.08f)
            else -> Color.Transparent
        },
        tween(160), label = "toolbarHalo",
    )
    val tint by animateColorAsState(
        when {
            !enabled -> EighthTheme.TextTertiary
            active -> EighthTheme.accent(aura)
            else -> EighthTheme.TextPrimary.copy(alpha = 0.9f)
        },
        tween(220), label = "toolbarTint",
    )
    Box(
        Modifier
            .width(width)
            .height(HeaderButtonSize)
            .clip(CircleShape)
            .background(halo)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                role = Role.Button,
            ) {
                focus.pulse = index
                scope.launch {
                    delay(TOOLBAR_PULSE_MS)
                    if (focus.pulse == index) focus.pulse = null
                }
                onClick()
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.graphicsLayer {
                scaleX = iconScale
                scaleY = iconScale
            },
        ) {
            if (content != null) {
                content()
            } else if (icon != null) {
                Icon(icon, contentDescription = contentDescription, tint = tint, modifier = Modifier.size(HeaderIconSize))
            }
        }
    }
}

private const val TOOLBAR_PULSE_MS = 420L

@Composable
private fun OverflowMenuButton(
    hasSongs: Boolean,
    currentTab: ViewTab,
    isReorderingAlbums: Boolean,
    isSyncing: Boolean,
    syncDone: Int,
    syncTotal: Int,
    onPickFolder: () -> Unit,
    onShowInfo: () -> Unit,
    onToggleReorder: () -> Unit,
    onSyncLyrics: () -> Unit,
    gridColumns: Int?,
    onSetGridColumns: (Int?) -> Unit,
    onRemoteAccess: () -> Unit,
) {
    val aura = animatedAura()
    var open by remember { mutableStateOf(false) }
    var showColumnsDialog by remember { mutableStateOf(false) }
    var showCrossfadeDialog by remember { mutableStateOf(false) }
    Box {
        ToolbarButton(
            index = 3,
            icon = Icons.Rounded.MoreHoriz,
            contentDescription = "Menú",
            active = open,
            onClick = { open = true },
            content = if (isSyncing) {
                {
                    CircularProgressIndicator(
                        progress = { if (syncTotal > 0) (syncDone.toFloat() / syncTotal).coerceIn(0f, 1f) else 0f },
                        strokeWidth = 2.dp,
                        color = aura,
                        modifier = Modifier.size(18.dp),
                    )
                }
            } else {
                null
            },
        )
        GlassDropdownMenu(
            expanded = open,
            onDismissRequest = { open = false },
        ) {
            GlassMenuItem(
                label = "Carpeta de música",
                icon = Icons.Rounded.FolderOpen,
                onClick = {
                    open = false
                    onPickFolder()
                },
            )
            GlassMenuItem(
                label = "Sincronizar letras",
                icon = Icons.Rounded.Lyrics,
                enabled = hasSongs,
                onClick = {
                    open = false
                    onSyncLyrics()
                },
            )
            if (hasSongs && currentTab == ViewTab.ALBUMS) {
                GlassMenuItem(
                    label = if (isReorderingAlbums) "Guardar orden" else "Ordenar álbumes",
                    icon = if (isReorderingAlbums) Icons.Rounded.Check else Icons.Rounded.SwapVert,
                    onClick = {
                        open = false
                        onToggleReorder()
                    },
                )
            }
            if (hasSongs) {
                // Un solo punto: abre el mini-menú centrado para elegir.
                GlassMenuItem(
                    label = "Columnas de la cuadrícula",
                    icon = Icons.Rounded.GridView,
                    onClick = {
                        open = false
                        showColumnsDialog = true
                    },
                )
            }
            GlassMenuItem(
                label = "Crossfade",
                icon = Icons.Rounded.GraphicEq,
                onClick = {
                    open = false
                    showCrossfadeDialog = true
                },
            )
            GlassMenuItem(
                label = "Usar desde el ordenador",
                icon = Icons.Rounded.Computer,
                onClick = {
                    open = false
                    onRemoteAccess()
                },
            )
            GlassMenuItem(
                label = "Información",
                icon = Icons.Rounded.Info,
                onClick = {
                    open = false
                    onShowInfo()
                },
            )
        }
        if (showColumnsDialog) {
            GridColumnsDialog(
                current = gridColumns,
                onSelect = onSetGridColumns,
                onDismiss = { showColumnsDialog = false },
            )
        }
        if (showCrossfadeDialog) {
            val app = com.xly.u_8th.EighthApplication.get(androidx.compose.ui.platform.LocalContext.current)
            val ms by com.xly.u_8th.playback.PlaybackOutput.crossfadeMs.collectAsState()
            val scope = rememberCoroutineScope()
            CrossfadeDialog(
                seconds = (ms / 1000).toInt(),
                max = com.xly.u_8th.data.Prefs.MAX_CROSSFADE_SEC,
                onChange = { sec ->
                    if (sec * 1000L != ms) {
                        com.xly.u_8th.playback.PlaybackOutput.setCrossfadeMs(sec * 1000L)
                        scope.launch { app.prefs.setCrossfadeSec(sec) }
                    }
                },
                onDismiss = { showCrossfadeDialog = false },
            )
        }
    }
}
