package com.xly.u_8th.ui.screens.tablet

import android.content.Context
import android.database.ContentObserver
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.xly.u_8th.R
import com.xly.u_8th.domain.LoopMode
import com.xly.u_8th.domain.Playlist
import com.xly.u_8th.domain.Song
import com.xly.u_8th.playback.PlayerBus
import com.xly.u_8th.ui.components.AnimatedPlayPauseIcon
import com.xly.u_8th.ui.components.AquaSlider
import com.xly.u_8th.ui.components.glass
import com.xly.u_8th.ui.components.glassPopup
import com.xly.u_8th.ui.components.pressClickable
import com.xly.u_8th.ui.theme.EighthTheme
import com.xly.u_8th.ui.theme.animatedAura
import com.xly.u_8th.util.fmtMs

internal val SidebarWidth = 248.dp

/** Barra lateral: marca, búsqueda, navegación, playlists y ajustes (`#sidebar`). */
@Composable
internal fun TabletSidebar(
    nav: TabletNav,
    lib: TabletLibrary,
    searchQuery: String,
    onSearchChange: (String) -> Unit,
    onCreatePlaylist: () -> Unit,
    onSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val current = nav.current
    // Una entrada de la barra lateral empieza de cero: también deja la búsqueda.
    fun goRoot(route: TabletRoute) {
        if (searchQuery.isNotEmpty()) onSearchChange("")
        nav.root(route)
    }
    Column(modifier.width(SidebarWidth).fillMaxHeight().padding(start = 18.dp, end = 14.dp, top = 22.dp, bottom = ContentBottomInset - 16.dp)) {
        Row(
            Modifier
                .clip(CircleShape)
                .clickable { goRoot(TabletRoute.Albums) }
                .padding(horizontal = 8.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Image(
                painterResource(R.drawable.logo_disc),
                null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(30.dp).clip(CircleShape).background(animatedAura()),
            )
            Spacer(Modifier.width(10.dp))
            Text("8th", color = EighthTheme.TextPrimary, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.6).sp)
        }
        Spacer(Modifier.height(18.dp))
        SearchField(searchQuery, onSearchChange)
        Spacer(Modifier.height(14.dp))
        NavItem(Icons.Rounded.Album, "Álbumes", current == TabletRoute.Albums) { goRoot(TabletRoute.Albums) }
        NavItem(Icons.Rounded.MusicNote, "Canciones", current == TabletRoute.Songs) { goRoot(TabletRoute.Songs) }
        NavItem(Icons.Rounded.Equalizer, "Reproduciendo", current == TabletRoute.Now) { goRoot(TabletRoute.Now) }
        Row(Modifier.fillMaxWidth().padding(start = 10.dp, top = 20.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "PLAYLISTS",
                color = EighthTheme.TextTertiary,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.6.sp,
                modifier = Modifier.weight(1f),
            )
            Icon(
                Icons.Rounded.Add,
                "Nueva playlist",
                tint = EighthTheme.TextSecondary,
                modifier = Modifier.size(28.dp).clip(CircleShape).clickable(onClick = onCreatePlaylist).padding(5.dp),
            )
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
            if (lib.playlists.isEmpty()) {
                item {
                    Text(
                        "Sin playlists",
                        color = EighthTheme.TextTertiary,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }
            items(lib.playlists, key = { it.id }) { p: Playlist ->
                val route = TabletRoute.Playlist(p.id)
                NavRow(selected = current == route, onClick = { goRoot(route) }) {
                    PlaylistArt(p, lib)
                    Spacer(Modifier.width(10.dp))
                    NavLabel(p.name, current == route)
                }
            }
        }
        Box(Modifier.fillMaxWidth().padding(top = 8.dp).height(0.8.dp).background(EighthTheme.GlassBorder))
        Spacer(Modifier.height(8.dp))
        NavItem(Icons.Rounded.Settings, "Ajustes", false, onClick = onSettings)
    }
}

@Composable
private fun SearchField(query: String, onChange: (String) -> Unit) {
    val focus = LocalFocusManager.current
    Row(
        Modifier.fillMaxWidth().height(40.dp).glass(CircleShape).padding(start = 12.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.Search, null, tint = EighthTheme.TextSecondary, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (query.isEmpty()) Text("Buscar", color = EighthTheme.TextSecondary, fontSize = 14.sp)
            BasicTextField(
                value = query,
                onValueChange = onChange,
                singleLine = true,
                textStyle = TextStyle(color = EighthTheme.TextPrimary, fontSize = 14.sp),
                cursorBrush = SolidColor(EighthTheme.TextPrimary),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = { focus.clearFocus() }),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (query.isNotEmpty()) {
            Icon(
                Icons.Rounded.Close,
                "Borrar búsqueda",
                tint = EighthTheme.TextSecondary,
                modifier = Modifier.size(28.dp).clip(CircleShape).clickable {
                    onChange("")
                    focus.clearFocus()
                }.padding(6.dp),
            )
        }
    }
}

@Composable
private fun NavRow(selected: Boolean, onClick: () -> Unit, content: @Composable () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(40.dp)
            .clip(RoundedCornerShape(EighthTheme.RadiusS))
            .background(if (selected) EighthTheme.SelectedFill else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) { content() }
}

@Composable
private fun NavLabel(text: String, selected: Boolean) {
    Text(
        text,
        color = if (selected) EighthTheme.TextPrimary else EighthTheme.TextSecondary,
        fontSize = 14.sp,
        fontWeight = FontWeight.Medium,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun NavItem(icon: ImageVector, label: String, selected: Boolean, onClick: () -> Unit) {
    val accent = EighthTheme.accent(animatedAura())
    NavRow(selected, onClick) {
        Icon(icon, null, tint = if (selected) accent else EighthTheme.TextSecondary, modifier = Modifier.size(19.dp))
        Spacer(Modifier.width(12.dp))
        NavLabel(label, selected)
    }
}

/** Reproductor inferior a todo el ancho (`#player`): canción, controles y volumen. */
@Composable
internal fun TabletPlayerBar(
    song: Song?,
    nowOpen: Boolean,
    queueOpen: Boolean,
    onOpenNow: () -> Unit,
    onToggleNow: () -> Unit,
    onToggleQueue: () -> Unit,
    onTogglePlay: () -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onSeek: (Long) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleLoop: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = EighthTheme.accent(animatedAura())
    val playing by PlayerBus.playing.collectAsStateWithLifecycle()
    val shuffle by PlayerBus.shuffleEnabled.collectAsStateWithLifecycle()
    val loop by PlayerBus.loopMode.collectAsStateWithLifecycle()
    Row(
        modifier
            .fillMaxWidth()
            .height(PlayerBarHeight)
            .glassPopup(RoundedCornerShape(EighthTheme.RadiusXL))
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Canción
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(60.dp).pressClickable(pressedScale = 0.94f, onClick = onOpenNow)) {
                Cover(song?.albumArt, "", 60.dp, Modifier.fillMaxSize(), shape = RoundedCornerShape(EighthTheme.RadiusM))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    song?.displayTitle ?: "Nada sonando",
                    color = EighthTheme.TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val artist = song?.artist
                if (!artist.isNullOrBlank()) {
                    Text(artist, color = EighthTheme.TextSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        // Controles y progreso
        Column(Modifier.weight(1.5f).padding(horizontal = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BarButton(Icons.Rounded.Shuffle, "Aleatorio", on = shuffle, accent = accent, enabled = song != null, onClick = onToggleShuffle)
                BarButton(Icons.Rounded.SkipPrevious, "Anterior", enabled = song != null, iconSize = 26.dp, onClick = onPrev)
                Box(
                    Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(EighthTheme.Solid)
                        .pressClickable(pressedScale = 0.9f, onClick = onTogglePlay),
                    contentAlignment = Alignment.Center,
                ) {
                    AnimatedPlayPauseIcon(playing, EighthTheme.OnSolid, 22.dp)
                }
                BarButton(Icons.Rounded.SkipNext, "Siguiente", enabled = song != null, iconSize = 26.dp, onClick = onNext)
                BarButton(
                    if (loop == LoopMode.ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                    "Repetir",
                    on = loop != LoopMode.OFF,
                    accent = accent,
                    enabled = song != null,
                    onClick = onCycleLoop,
                )
            }
            ProgressRow(enabled = song != null, onSeek = onSeek)
        }
        // Letra, cola y volumen
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
            BarButton(Icons.Rounded.Lyrics, "Letra", on = nowOpen, accent = accent, onClick = onToggleNow)
            BarButton(Icons.AutoMirrored.Rounded.QueueMusic, "Cola", on = queueOpen, accent = accent, onClick = onToggleQueue)
            VolumeControl()
        }
    }
}

@Composable
private fun ProgressRow(enabled: Boolean, onSeek: (Long) -> Unit) {
    val positionMs by PlayerBus.positionMs.collectAsStateWithLifecycle()
    val durationMs by PlayerBus.durationMs.collectAsStateWithLifecycle()
    var scrubbing by remember { mutableStateOf(false) }
    var scrub by remember { mutableFloatStateOf(0f) }
    val live = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
    val progress = if (scrubbing) scrub else live
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        TimeLabel(fmtMs(if (scrubbing) (durationMs * scrub).toLong() else positionMs), TextAlign.End)
        Spacer(Modifier.width(10.dp))
        AquaSlider(
            progress = progress,
            onSeek = { f ->
                if (scrubbing) scrub = f else if (enabled && durationMs > 0) onSeek((durationMs * f).toLong())
            },
            scrubbing = scrubbing,
            onScrubStart = { f ->
                scrubbing = true
                scrub = f
            },
            onScrubEnd = { f ->
                scrubbing = false
                if (enabled && durationMs > 0) onSeek((durationMs * f).toLong())
            },
            onScrubCancel = { scrubbing = false },
            touchHeight = 28.dp,
            compact = true,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(10.dp))
        TimeLabel(fmtMs(durationMs), TextAlign.Start)
    }
}

@Composable
private fun TimeLabel(text: String, align: TextAlign) {
    Text(text, color = EighthTheme.TextTertiary, fontSize = 11.sp, textAlign = align, modifier = Modifier.width(40.dp))
}

@Composable
private fun BarButton(
    icon: ImageVector,
    description: String,
    on: Boolean = false,
    accent: Color = EighthTheme.TextPrimary,
    enabled: Boolean = true,
    iconSize: androidx.compose.ui.unit.Dp = 20.dp,
    onClick: () -> Unit,
) {
    val tint = when {
        !enabled -> EighthTheme.TextTertiary
        on -> accent
        else -> EighthTheme.TextSecondary
    }
    Box(
        Modifier.size(40.dp).clip(CircleShape).pressClickable(enabled = enabled, pressedScale = 0.88f, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, description, tint = tint, modifier = Modifier.size(iconSize))
    }
}

/** Volumen multimedia del sistema; sigue los cambios hechos con los botones físicos. */
@Composable
private fun VolumeControl() {
    val context = LocalContext.current
    val audio = remember(context) { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val max = remember(audio) { audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1) }
    var volume by remember { mutableFloatStateOf(audio.getStreamVolume(AudioManager.STREAM_MUSIC) / max.toFloat()) }
    var beforeMute by remember { mutableFloatStateOf(0.5f) }
    DisposableEffect(audio) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                volume = audio.getStreamVolume(AudioManager.STREAM_MUSIC) / max.toFloat()
            }
        }
        context.contentResolver.registerContentObserver(Settings.System.CONTENT_URI, true, observer)
        onDispose { context.contentResolver.unregisterContentObserver(observer) }
    }
    fun set(f: Float) {
        val steps = Math.round(f.coerceIn(0f, 1f) * max)
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, steps, 0)
        volume = steps / max.toFloat()
    }
    BarButton(
        if (volume <= 0f) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
        if (volume <= 0f) "Activar sonido" else "Silenciar",
    ) {
        if (volume > 0f) {
            beforeMute = volume
            set(0f)
        } else {
            set(beforeMute.takeIf { it > 0f } ?: 0.5f)
        }
    }
    AquaSlider(
        progress = volume,
        onSeek = { set(it) },
        touchHeight = 28.dp,
        compact = true,
        modifier = Modifier.width(110.dp),
    )
}
