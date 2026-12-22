package com.xly.u_8th.ui.components

import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.SwapVert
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xly.u_8th.R
import com.xly.u_8th.domain.AlbumSort
import com.xly.u_8th.ui.theme.EighthTheme
import com.xly.u_8th.ui.theme.animatedAura
import androidx.compose.foundation.layout.RowScope
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.ImportExport
import androidx.compose.material.icons.rounded.RocketLaunch
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import com.xly.u_8th.EighthApplication
import com.xly.u_8th.data.Prefs
import com.xly.u_8th.data.backup.Backup
import com.xly.u_8th.data.backup.BackupState
import com.xly.u_8th.domain.StartScreen
import com.xly.u_8th.playback.PlaybackOutput
import com.xly.u_8th.playback.SleepTimer
import com.xly.u_8th.ui.MainUiState
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/** Lo que se puede hacer desde Ajustes; MainScreen lo conecta. */
class SettingsActions(
    val onStats: () -> Unit,
    val onSleepTimer: () -> Unit,
    val onBackup: () -> Unit,
    val onPickFolder: () -> Unit,
    val onSyncLyrics: () -> Unit,
    val onRemoteAccess: () -> Unit,
    val onShowInfo: () -> Unit,
    /** null donde no se pueden arrastrar álbumes (tablet). */
    val onToggleReorder: (() -> Unit)?,
    val onSetGridColumns: (Int?) -> Unit,
    val onSetAlbumSort: (AlbumSort) -> Unit,
    val onSetStartScreen: (StartScreen) -> Unit,
)

private val GRID_COLUMN_OPTIONS: List<Pair<String, Int?>> = listOf("Auto" to null, "5" to 5, "6" to 6, "7" to 7)

private val ALBUM_SORT_OPTIONS = listOf(
    "A mano" to AlbumSort.MANUAL,
    "Nombre" to AlbumSort.NAME,
    "Artista" to AlbumSort.ARTIST,
    "Año" to AlbumSort.YEAR,
    "Recientes" to AlbumSort.ADDED,
)

private val START_OPTIONS = listOf(
    "Última" to StartScreen.LAST,
    "Inicio" to StartScreen.HOME,
    "Álbumes" to StartScreen.ALBUMS,
    "Canciones" to StartScreen.SONGS,
    "Listas" to StartScreen.PLAYLISTS,
)

/** Ajuste desplegado: solo uno a la vez, para que la hoja quepa sin desplazarse. */
private enum class Setting { START, SORT, COLUMNS, CROSSFADE }

/**
 * Hoja de ajustes: arriba, las herramientas en una rejilla; debajo, los
 * ajustes en una línea cada uno con su valor. Tocar uno despliega sus
 * opciones ahí mismo. Cabe entera en la pantalla de un móvil.
 */
@Composable
internal fun SettingsSheet(state: MainUiState, actions: SettingsActions, onDismiss: () -> Unit) {
    val hasSongs = state.songs.isNotEmpty()
    val timer by SleepTimer.state.collectAsStateWithLifecycle()
    val backup by Backup.state.collectAsStateWithLifecycle()
    var expanded by remember { mutableStateOf<Setting?>(null) }
    fun toggle(setting: Setting) {
        expanded = if (expanded == setting) null else setting
    }
    fun run(action: () -> Unit) {
        onDismiss()
        action()
    }
    ActionSheet(onDismiss = onDismiss) {
        ActionSheetHeader(
            title = "Ajustes",
            subtitle = null,
            art = {
                Image(
                    painter = painterResource(R.drawable.logo_disc),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(EighthTheme.RadiusS))
                        .background(animatedAura()),
                )
            },
            trailing = { GlassIconButton(Icons.Rounded.Info, "Información", { run(actions.onShowInfo) }, plain = true, size = EighthTheme.IconButtonM) },
        )
        // Solo se desplaza en pantallas muy bajas o con letra muy grande.
        val maxHeight = (LocalConfiguration.current.screenHeightDp * 0.78f).dp
        Column(Modifier.heightIn(max = maxHeight).verticalScroll(rememberScrollState())) {
            if (state.reordering && actions.onToggleReorder != null) {
                PillButton(
                    "Guardar el orden de los álbumes",
                    { run(actions.onToggleReorder) },
                    modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
                    icon = Icons.Rounded.Check,
                    primary = true,
                )
            }
            Tiles {
                Tile(Icons.Rounded.BarChart, "Estadísticas", { run(actions.onStats) })
                Tile(
                    Icons.Rounded.Bedtime,
                    sleepTimerLabel() ?: "Temporizador",
                    { run(actions.onSleepTimer) },
                    active = timer != SleepTimer.Off,
                )
                Tile(
                    Icons.Rounded.ImportExport,
                    (backup as? BackupState.Running)?.let {
                        (if (it.importing) "Importando" else "Exportando") + if (it.total > 0) " ${it.done * 100 / it.total} %" else "…"
                    } ?: "Importar y exportar",
                    { run(actions.onBackup) },
                    active = backup is BackupState.Running,
                )
            }
            Tiles {
                Tile(Icons.Rounded.FolderOpen, "Carpeta de música", { run(actions.onPickFolder) })
                Tile(
                    Icons.Rounded.Lyrics,
                    if (state.lyricsSyncing) "Letras: ${state.lyricsSyncedCount} de ${state.lyricsTotalToSync}" else "Buscar letras",
                    { run(actions.onSyncLyrics) },
                    enabled = hasSongs && !state.lyricsSyncing,
                )
                Tile(Icons.Rounded.Computer, "Usar en el ordenador", { run(actions.onRemoteAccess) })
            }
            ActionGroup {
                ChoiceRow(
                    Icons.Rounded.RocketLaunch, "Al abrir la app", START_OPTIONS, state.startScreen, actions.onSetStartScreen,
                    open = expanded == Setting.START, onToggle = { toggle(Setting.START) },
                )
                ActionDivider()
                ChoiceRow(
                    Icons.AutoMirrored.Rounded.Sort, "Orden de los álbumes", ALBUM_SORT_OPTIONS, state.albumSort, actions.onSetAlbumSort,
                    open = expanded == Setting.SORT, onToggle = { toggle(Setting.SORT) },
                ) {
                    if (actions.onToggleReorder != null && !state.reordering && state.albumSort == AlbumSort.MANUAL && hasSongs) {
                        Spacer(Modifier.height(10.dp))
                        PillButton("Arrastrar para colocarlos", { run(actions.onToggleReorder) }, icon = Icons.Rounded.SwapVert)
                    }
                }
                ActionDivider()
                ChoiceRow(
                    Icons.Rounded.GridView, "Columnas de álbumes", GRID_COLUMN_OPTIONS, state.gridColumns, actions.onSetGridColumns,
                    open = expanded == Setting.COLUMNS, onToggle = { toggle(Setting.COLUMNS) },
                )
                ActionDivider()
                CrossfadeRow(open = expanded == Setting.CROSSFADE, onToggle = { toggle(Setting.CROSSFADE) })
            }
        }
    }
}

/** Fila de herramientas a partes iguales. */
@Composable
private fun Tiles(content: @Composable RowScope.() -> Unit) {
    Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), content = content)
}

@Composable
private fun RowScope.Tile(icon: ImageVector, label: String, onClick: () -> Unit, enabled: Boolean = true, active: Boolean = false) {
    val accent = EighthTheme.accent(animatedAura())
    val fg = when {
        !enabled -> EighthTheme.TextTertiary
        active -> accent
        else -> EighthTheme.TextPrimary
    }
    Column(
        Modifier
            .weight(1f)
            .height(84.dp)
            .pressClickable(enabled = enabled, pressedScale = 0.95f, onClick = onClick)
            .clip(RoundedCornerShape(EighthTheme.RadiusL))
            .background(if (active) accent.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.05f))
            .padding(horizontal = 6.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, null, tint = fg, modifier = Modifier.size(22.dp))
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
            Text(
                label,
                fontSize = 12.5.sp,
                lineHeight = 15.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = (-0.1).sp,
                color = fg,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Ajuste en una línea: su valor a la derecha y, desplegado, las opciones debajo. */
@Composable
private fun SettingRow(
    icon: ImageVector,
    label: String,
    value: String,
    open: Boolean,
    onToggle: () -> Unit,
    content: @Composable () -> Unit,
) {
    ActionRow(
        icon,
        label,
        onToggle,
        trailing = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(value, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = EighthTheme.TextSecondary, maxLines = 1)
                Spacer(Modifier.width(4.dp))
                Icon(
                    if (open) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    if (open) "Cerrar" else "Cambiar",
                    tint = EighthTheme.TextTertiary,
                    modifier = Modifier.size(20.dp),
                )
            }
        },
        below = if (open) content else null,
    )
}

@Composable
private fun <T> ChoiceRow(
    icon: ImageVector,
    label: String,
    options: List<Pair<String, T>>,
    selected: T,
    onSelect: (T) -> Unit,
    open: Boolean,
    onToggle: () -> Unit,
    extra: @Composable () -> Unit = {},
) {
    val index = options.indexOfFirst { it.second == selected }.coerceAtLeast(0)
    SettingRow(icon, label, options[index].first, open, onToggle) {
        Column {
            ChipChoice(options.map { it.first }, index) { onSelect(options[it].second) }
            extra()
        }
    }
}

/** Fundido entre canciones; se aplica al momento. */
@Composable
private fun CrossfadeRow(open: Boolean, onToggle: () -> Unit) {
    val app = EighthApplication.get(LocalContext.current)
    val ms by PlaybackOutput.crossfadeMs.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val max = Prefs.MAX_CROSSFADE_SEC
    val seconds = (ms / 1000).toInt()
    SettingRow(Icons.Rounded.GraphicEq, "Fundido entre canciones", if (seconds == 0) "No" else "$seconds s", open, onToggle) {
        AquaSlider(
            progress = seconds / max.toFloat(),
            onSeek = { v ->
                val sec = Math.round(v * max).coerceIn(0, max)
                if (sec * 1000L != ms) {
                    PlaybackOutput.setCrossfadeMs(sec * 1000L)
                    scope.launch { app.prefs.setCrossfadeSec(sec) }
                }
            },
            touchHeight = 32.dp,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** Selector en cápsulas de igual ancho (una activa, en sólido), para opciones cortas. */
@Composable
internal fun SegmentedChoice(options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEachIndexed { i, label -> ChoicePill(label, i == selected, Modifier.weight(1f)) { onSelect(i) } }
    }
}

/** Como [SegmentedChoice], cada cápsula a su ancho y en varias líneas si hace falta. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChipChoice(options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        options.forEachIndexed { i, label -> ChoicePill(label, i == selected, padding = 14.dp) { onSelect(i) } }
    }
}

@Composable
private fun ChoicePill(label: String, on: Boolean, modifier: Modifier = Modifier, padding: Dp = 0.dp, onClick: () -> Unit) {
    val bg by animateColorAsState(if (on) EighthTheme.Solid else Color.White.copy(alpha = 0.07f), tween(180), label = "segBg")
    val fg by animateColorAsState(if (on) EighthTheme.OnSolid else EighthTheme.TextPrimary, tween(180), label = "segFg")
    Box(
        modifier
            .height(36.dp)
            .clip(CircleShape)
            .background(bg)
            .semantics { this.selected = on }
            .pressClickable(pressedScale = 0.92f, onClick = onClick)
            .padding(horizontal = padding),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = fg, maxLines = 1)
    }
}
