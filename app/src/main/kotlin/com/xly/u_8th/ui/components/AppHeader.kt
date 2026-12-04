package com.xly.u_8th.ui.components

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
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
 * Cabecera: logo y nombre a la izquierda; a la derecha, botones redondos
 * de cristal (buscar, aleatorio, descargar, ajustes).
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
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HeaderButton(
                    icon = Icons.Rounded.Search,
                    contentDescription = "Buscar",
                    active = isSearching,
                    enabled = hasSongs,
                    onClick = onSearchToggle,
                )
                HeaderButton(
                    icon = Icons.Rounded.Shuffle,
                    contentDescription = "Aleatorio todo",
                    enabled = hasSongs,
                    onClick = onShuffle,
                )
                HeaderButton(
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
private val HeaderIconSize = 20.dp

/**
 * Botón redondo de cristal de la cabecera, el mismo que los de las fichas
 * (álbum, playlist). Activo (búsqueda abierta, menú abierto) = teñido del
 * acento.
 */
@Composable
private fun HeaderButton(
    icon: ImageVector,
    contentDescription: String?,
    onClick: () -> Unit,
    active: Boolean = false,
    enabled: Boolean = true,
    content: (@Composable () -> Unit)? = null,
) {
    val accent = EighthTheme.accent(animatedAura())
    val tint by animateColorAsState(
        when {
            !enabled -> EighthTheme.TextTertiary
            active -> accent
            else -> EighthTheme.TextPrimary
        },
        tween(220), label = "headerTint",
    )
    Box(
        Modifier
            .size(HeaderButtonSize)
            .pressClickable(enabled = enabled, pressedScale = 0.86f, onClick = onClick)
            .graphicsLayer { alpha = if (enabled) 1f else 0.6f }
            .glass(accent = if (active) accent else null),
        contentAlignment = Alignment.Center,
    ) {
        if (content != null) {
            content()
        } else {
            Icon(icon, contentDescription = contentDescription, tint = tint, modifier = Modifier.size(HeaderIconSize))
        }
    }
}

/** Opciones del grid: etiqueta -> columnas (null = "Pantalla"/auto). */
private val GRID_COLUMN_OPTIONS: List<Pair<String, Int?>> = listOf(
    "Auto" to null,
    "5" to 5,
    "6" to 6,
    "7" to 7,
)

/**
 * "···" de la cabecera: abre la hoja de ajustes. Lo que antes eran
 * submenús (columnas, crossfade) se ajusta ahí mismo, sin otro diálogo.
 */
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
    val accent = EighthTheme.accent(animatedAura())
    var open by remember { mutableStateOf(false) }
    val syncFraction = if (syncTotal > 0) (syncDone.toFloat() / syncTotal).coerceIn(0f, 1f) else 0f
    HeaderButton(
        icon = Icons.Rounded.MoreHoriz,
        contentDescription = "Menú",
        active = open,
        onClick = { open = true },
        content = if (isSyncing) {
            {
                CircularProgressIndicator(
                    progress = { syncFraction },
                    strokeWidth = 2.dp,
                    color = accent,
                    modifier = Modifier.size(18.dp),
                )
            }
        } else {
            null
        },
    )
    if (!open) return
    fun run(action: () -> Unit) {
        open = false
        action()
    }
    ActionSheet(onDismiss = { open = false }) {
        ActionSheetHeader(
            title = "8th",
            subtitle = "Ajustes y herramientas",
            art = {
                Image(
                    painter = painterResource(R.drawable.logo_disc),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(EighthTheme.RadiusM))
                        .background(animatedAura()),
                )
            },
        )
        ActionGroup {
            ActionRow(
                Icons.Rounded.FolderOpen,
                "Carpeta de música",
                { run(onPickFolder) },
                subtitle = "Elige dónde está tu música",
            )
            ActionDivider()
            ActionRow(
                Icons.Rounded.Lyrics,
                "Sincronizar letras",
                { run(onSyncLyrics) },
                enabled = hasSongs && !isSyncing,
                subtitle = if (isSyncing) "Sincronizando… $syncDone de $syncTotal" else "Busca las letras que faltan",
                trailing = if (isSyncing) {
                    {
                        CircularProgressIndicator(
                            progress = { syncFraction },
                            strokeWidth = 2.dp,
                            color = accent,
                            trackColor = Color.White.copy(alpha = 0.1f),
                            gapSize = 0.dp,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                } else {
                    null
                },
            )
            if (hasSongs && currentTab == ViewTab.ALBUMS) {
                ActionDivider()
                ActionRow(
                    if (isReorderingAlbums) Icons.Rounded.Check else Icons.Rounded.SwapVert,
                    if (isReorderingAlbums) "Guardar orden" else "Ordenar álbumes",
                    { run(onToggleReorder) },
                    subtitle = if (isReorderingAlbums) null else "Arrastra las portadas para colocarlas",
                )
            }
        }
        ActionGroup {
            if (hasSongs) {
                ActionRow(
                    Icons.Rounded.GridView,
                    "Columnas de álbumes",
                    onClick = null,
                    below = {
                        SegmentedChoice(
                            options = GRID_COLUMN_OPTIONS.map { it.first },
                            selected = GRID_COLUMN_OPTIONS.indexOfFirst { it.second == gridColumns }.coerceAtLeast(0),
                            onSelect = { onSetGridColumns(GRID_COLUMN_OPTIONS[it].second) },
                        )
                    },
                )
                ActionDivider()
            }
            CrossfadeRow(accent)
        }
        ActionGroup {
            ActionRow(
                Icons.Rounded.Computer,
                "Usar desde el ordenador",
                { run(onRemoteAccess) },
                subtitle = "Controla 8th desde el navegador",
            )
            ActionDivider()
            ActionRow(Icons.Rounded.Info, "Información", { run(onShowInfo) })
        }
    }
}

/** Crossfade con su valor a la derecha y el deslizador debajo; se aplica al momento. */
@Composable
private fun CrossfadeRow(accent: Color) {
    val app = com.xly.u_8th.EighthApplication.get(androidx.compose.ui.platform.LocalContext.current)
    val ms by com.xly.u_8th.playback.PlaybackOutput.crossfadeMs.collectAsState()
    val scope = rememberCoroutineScope()
    val max = com.xly.u_8th.data.Prefs.MAX_CROSSFADE_SEC
    val seconds = (ms / 1000).toInt()
    ActionRow(
        Icons.Rounded.GraphicEq,
        "Crossfade",
        onClick = null,
        subtitle = "Fundido entre canciones",
        trailing = {
            Text(
                if (seconds == 0) "No" else "$seconds s",
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (seconds == 0) EighthTheme.TextSecondary else accent,
            )
        },
        below = {
            AquaSlider(
                progress = seconds / max.toFloat(),
                onSeek = { v ->
                    val sec = Math.round(v * max).coerceIn(0, max)
                    if (sec * 1000L != ms) {
                        com.xly.u_8th.playback.PlaybackOutput.setCrossfadeMs(sec * 1000L)
                        scope.launch { app.prefs.setCrossfadeSec(sec) }
                    }
                },
                touchHeight = 32.dp,
                modifier = Modifier.fillMaxWidth(),
            )
        },
    )
}

/** Selector en cápsulas (una activa, en sólido), para opciones cortas. */
@Composable
internal fun SegmentedChoice(options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEachIndexed { i, label ->
            val on = i == selected
            val bg by animateColorAsState(if (on) EighthTheme.Solid else Color.White.copy(alpha = 0.07f), tween(180), label = "segBg")
            val fg by animateColorAsState(if (on) EighthTheme.OnSolid else EighthTheme.TextPrimary, tween(180), label = "segFg")
            Box(
                Modifier
                    .weight(1f)
                    .height(36.dp)
                    .clip(CircleShape)
                    .background(bg)
                    .pressClickable(pressedScale = 0.92f) { onSelect(i) },
                contentAlignment = Alignment.Center,
            ) {
                Text(label, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = fg)
            }
        }
    }
}
