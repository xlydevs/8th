package com.xly.u_8th.ui.screens.fullplayer

import com.xly.u_8th.ui.components.rememberWithCatalogArt
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.padding
import com.xly.u_8th.ui.components.pressClickable
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Person
import com.xly.u_8th.data.Artists
import com.xly.u_8th.domain.LoopMode
import com.xly.u_8th.domain.Song
import com.xly.u_8th.ui.components.ActionDivider
import com.xly.u_8th.ui.components.ActionGroup
import com.xly.u_8th.ui.components.ActionRow
import com.xly.u_8th.ui.components.ActionSheet
import com.xly.u_8th.ui.components.EditTarget
import com.xly.u_8th.ui.components.LocalEditSongs
import com.xly.u_8th.ui.components.SongActionHeader
import com.xly.u_8th.playback.PlayerBus
import com.xly.u_8th.ui.components.SleepTimerSheet
import com.xly.u_8th.ui.components.sleepTimerLabel
import androidx.compose.material.icons.rounded.Bedtime
import com.xly.u_8th.ui.components.GlassIconButton
import com.xly.u_8th.ui.components.SongCarousel
import com.xly.u_8th.ui.components.rememberSongCarouselState
import com.xly.u_8th.ui.nav.LocalPlayerExpansion
import com.xly.u_8th.ui.nav.AppScreen
import com.xly.u_8th.ui.nav.NavController
import com.xly.u_8th.ui.theme.EighthTheme
import com.xly.u_8th.ui.theme.auraState
import kotlin.math.abs

/**
 * Reproductor: carátula, título con el corazón al lado, progreso, controles
 * y, abajo, letra y cola. Lo demás va en "···". Solo el botón de reproducir
 * lleva fondo. Deslizar a los lados cambia de canción, hacia arriba abre la
 * cola y hacia abajo lo cierra.
 */
@Composable
fun FullPlayerScreen(nav: NavController) {
    val connection = rememberPlayerConnection()
    val queue by PlayerBus.queue.collectAsStateWithLifecycle()
    val queueIndex by PlayerBus.queueIndex.collectAsStateWithLifecycle()
    val queueLabel by PlayerBus.queueLabel.collectAsStateWithLifecycle()
    val playing by PlayerBus.playing.collectAsStateWithLifecycle()
    val shuffleEnabled by PlayerBus.shuffleEnabled.collectAsStateWithLifecycle()
    val loopMode by PlayerBus.loopMode.collectAsStateWithLifecycle()
    // Sin leer el aura aquí: leerla recomponía TODO el reproductor en cada
    // frame de la transición de color. Cada parte la lee donde la usa.
    val auraState = auraState()
    val expansion = LocalPlayerExpansion.current
    val carousel = rememberSongCarouselState()

    var showQueueSheet by remember { mutableStateOf(false) }
    var artistSheetName by remember { mutableStateOf<String?>(null) }
    var showAlbumSheet by remember { mutableStateOf(false) }
    var showSleepTimer by remember { mutableStateOf(false) }
    var showMenu by remember { mutableStateOf(false) }

    if (queue.isEmpty()) {
        GradientBackdrop {
            Column(Modifier.fillMaxSize().statusBarsPadding()) {
                PlayerTopBar(
                    leading = {
                        GlassIconButton(Icons.Rounded.KeyboardArrowDown, "Minimizar reproductor", onClick = { nav.pop() }, size = EighthTheme.IconButtonL, iconSize = 28.dp, plain = true)
                    },
                    title = {
                        Text(
                            "Reproductor",
                            color = EighthTheme.TextSecondary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    },
                )
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("Cola vacía", color = EighthTheme.TextSecondary, fontSize = 15.sp)
                }
            }
        }
        return
    }

    val song = queue[queueIndex.coerceIn(0, queue.size - 1)].rememberWithCatalogArt()

    val safeIndex = queueIndex.coerceIn(0, queue.size - 1)
    val loopAll = loopMode == LoopMode.ALL
    val nextSong = (queue.getOrNull(safeIndex + 1) ?: queue.first().takeIf { loopAll && queue.size > 1 })
        ?.rememberWithCatalogArt()
    val prevSong = (queue.getOrNull(safeIndex - 1) ?: queue.last().takeIf { loopAll && queue.size > 1 })
        ?.rememberWithCatalogArt()
    fun skipNext() = connection.launch { next() }
    fun skipPrev() = connection.launch { prev() }

    GradientBackdrop(art = song.albumArt, aura = { auraState.value }) {
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .playerPanDetector(
                    onVerticalDrag = expansion::dragFromExpanded,
                    onHorizontalDrag = carousel::dragTo,
                    onCancel = {
                        expansion.cancel(nav)
                        carousel.cancel()
                    },
                ) { vx, vy, totalDx, totalDy ->
                    if (abs(totalDx) > abs(totalDy)) {
                        carousel.release(vx, onNext = ::skipNext, onPrevious = ::skipPrev)
                    } else {
                        expansion.release(vy, nav)
                        // Hacia arriba no hay nada que cerrar: abre la cola.
                        if (totalDy < 0f && vy < -700f) showQueueSheet = true
                    }
                },
        ) {
            PlayerTopBar(
                leading = {
                    GlassIconButton(Icons.Rounded.KeyboardArrowDown, "Minimizar reproductor", onClick = { nav.pop() }, size = EighthTheme.IconButtonL, iconSize = 28.dp, plain = true)
                },
                title = {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .pressClickable(pressedScale = 0.97f) { showAlbumSheet = true }
                            .padding(horizontal = 10.dp, vertical = 2.dp),
                    ) {
                        Text(
                            queueLabel.ifBlank { "Cola" },
                            color = EighthTheme.TextPrimary.copy(alpha = 0.85f),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = (-0.2).sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        // Solo con el temporizador en marcha.
                        sleepTimerLabel()?.let { Text(it, color = EighthTheme.TextSecondary, fontSize = 12.sp, maxLines = 1) }
                    }
                },
                trailing = {
                    GlassIconButton(Icons.Rounded.MoreHoriz, "Más opciones", onClick = { showMenu = true }, size = EighthTheme.IconButtonL, iconSize = 24.dp, plain = true)
                },
            )
            Column(
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(horizontal = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Spacer(Modifier.weight(1f))
                SongCarousel(
                    state = carousel,
                    previous = prevSong,
                    current = song,
                    next = nextSong,
                    gap = 56.dp,
                    modifier = Modifier.fillMaxWidth(),
                ) { item, isCurrent ->
                    SongShowcase(
                        song = item,
                        playing = playing && isCurrent,
                        onArtistTap = { artistSheetName = it },
                        onTitleTap = { showAlbumSheet = true },
                    )
                }
                Spacer(Modifier.height(22.dp))

                // Seek row: while scrubbing show the drag value, on end (or tap) seek.
                SeekRow(
                    gestureKey = song.playUri,
                    connection = connection,
                    timeFontSize = 12.sp,
                    timeFontWeight = FontWeight.Medium,
                    modifier = Modifier.fillMaxWidth(),
                )

                Spacer(Modifier.height(18.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ModeIcon(
                        Icons.Rounded.Shuffle,
                        if (shuffleEnabled) "Restaurar orden original" else "Aleatorio",
                        active = shuffleEnabled,
                    ) { connection.launch { setShuffled(!shuffleEnabled) } }
                    TransportIcon(Icons.Rounded.SkipPrevious, "Anterior") { skipPrev() }
                    PlayPauseButton(playing = playing) {
                        connection.launch { togglePlay() }
                    }
                    TransportIcon(Icons.Rounded.SkipNext, "Siguiente") { skipNext() }
                    ModeIcon(
                        if (loopMode == LoopMode.ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                        when (loopMode) {
                            LoopMode.OFF -> "Repetir: desactivado"
                            LoopMode.ALL -> "Repetir: toda la cola"
                            LoopMode.ONE -> "Repetir: esta canción"
                        },
                        active = loopMode != LoopMode.OFF,
                    ) { connection.launch { cycleLoop() } }
                }
                Spacer(Modifier.weight(1f))
                // Sin fondo, su margen interior los metería hacia dentro: se alinean con el título.
                Row(
                    Modifier.fillMaxWidth().padding(bottom = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    QuietButton(Icons.Rounded.Lyrics, "Letra", Modifier.offset(x = (-10).dp)) { nav.push(AppScreen.Lyrics) }
                    QuietButton(Icons.AutoMirrored.Rounded.QueueMusic, "Cola", Modifier.offset(x = 10.dp)) { showQueueSheet = true }
                }
            }
        }
    }

    if (showMenu) {
        PlayerMenu(
            song = song,
            onSleepTimer = { showSleepTimer = true },
            onAlbum = { showAlbumSheet = true },
            onArtist = { artistSheetName = it },
            onDismiss = { showMenu = false },
        )
    }
    if (showSleepTimer) {
        SleepTimerSheet(onDismiss = { showSleepTimer = false })
    }
    if (showQueueSheet) {
        QueueSheetForFullPlayer(onDismiss = { showQueueSheet = false })
    }
    if (showAlbumSheet) {
        AlbumSheetForFullPlayer(
            song = song,
            onArtistTap = { name ->
                showAlbumSheet = false
                artistSheetName = name
            },
            onDismiss = { showAlbumSheet = false },
        )
    }
    artistSheetName?.let { name ->
        ArtistSheetForFullPlayer(artist = name, onDismiss = { artistSheetName = null })
    }
}

/** Lo que no hace falta tener siempre a la vista en el reproductor. */
@Composable
private fun PlayerMenu(
    song: Song,
    onSleepTimer: () -> Unit,
    onAlbum: () -> Unit,
    onArtist: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val edit = LocalEditSongs.current
    fun run(action: () -> Unit) {
        onDismiss()
        action()
    }
    ActionSheet(onDismiss) {
        SongActionHeader(song)
        ActionGroup {
            ActionRow(Icons.Rounded.Bedtime, "Temporizador", { run(onSleepTimer) }, subtitle = sleepTimerLabel())
        }
        ActionGroup {
            ActionRow(Icons.Rounded.Album, "Ver el álbum", { run(onAlbum) })
            Artists.primaryArtist(song.artist)?.let { artist ->
                ActionDivider()
                ActionRow(Icons.Rounded.Person, "Ver a $artist", { run { onArtist(artist) } })
            }
        }
        if (edit != null) {
            ActionGroup {
                ActionRow(
                    Icons.Rounded.Edit,
                    "Editar información",
                    { run { edit(EditTarget(listOf(song), song.displayTitle, isAlbum = false)) } },
                )
            }
        }
    }
}
