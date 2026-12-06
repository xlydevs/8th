package com.xly.u_8th.ui.screens.tablet

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xly.u_8th.data.Artists
import com.xly.u_8th.domain.Song
import com.xly.u_8th.ui.components.EqualizerBars
import com.xly.u_8th.ui.components.PillButton
import com.xly.u_8th.ui.components.SongMenuButton
import com.xly.u_8th.ui.components.pressClickable
import com.xly.u_8th.ui.components.rememberArtBitmap
import com.xly.u_8th.ui.theme.EighthTheme
import com.xly.u_8th.ui.theme.animatedAura
import com.xly.u_8th.util.fmtMs

/** Relleno del panel central, como `#view` en la web. */
internal val ViewPadding = 28.dp

/** Alto del reproductor inferior y su separación de los bordes. */
internal val PlayerBarHeight = 88.dp
internal val PlayerBarGap = 14.dp

/** Hueco bajo el contenido para que el reproductor flotante no tape la última fila. */
internal val ContentBottomInset = PlayerBarHeight + PlayerBarGap * 2 + 16.dp

internal fun countLabel(n: Int, one: String, many: String): String = if (n == 1) "1 $one" else "$n $many"

internal fun totalLabel(songs: List<Song>): String {
    val total = songs.sumOf { it.durationMs ?: 0L }
    val count = countLabel(songs.size, "canción", "canciones")
    return if (total > 0) "$count · ${com.xly.u_8th.ui.components.formatListLength(total)}" else count
}

/** Portada cuadrada; sin arte, el nombre en gris sobre el cristal (como `.cover .ph`). */
@Composable
internal fun Cover(
    art: ByteArray?,
    label: String,
    size: Dp,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(EighthTheme.RadiusL),
    highlight: Color? = null,
) {
    val bitmap = rememberArtBitmap(art, size)
    Box(
        modifier
            .aspectRatio(1f)
            .clip(shape)
            .background(EighthTheme.GlassSurface.copy(alpha = 0.54f))
            .border(BorderStroke(if (highlight != null) 1.5.dp else 0.8.dp, highlight ?: EighthTheme.GlassBorder), shape),
        contentAlignment = Alignment.Center,
    ) {
        if (bitmap != null) {
            Image(bitmap, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else if (label.isNotEmpty()) {
            Text(
                label,
                color = EighthTheme.TextTertiary,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(12.dp),
            )
        }
    }
}

/** Título grande de una vista con su subtítulo y acciones a la derecha. */
@Composable
internal fun ViewHead(title: String, subtitle: String?, actions: @Composable RowScope.() -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().padding(bottom = 22.dp),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                title,
                color = EighthTheme.TextPrimary,
                fontSize = 28.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.7).sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrEmpty()) {
                Text(subtitle, color = EighthTheme.TextSecondary, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), content = actions)
    }
}

@Composable
internal fun BackLink(onBack: () -> Unit) {
    Row(
        Modifier
            .padding(bottom = 14.dp)
            .clip(CircleShape)
            .clickable(onClick = onBack)
            .padding(start = 2.dp, end = 10.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.AutoMirrored.Rounded.ArrowBack, null, tint = EighthTheme.TextSecondary, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(4.dp))
        Text("Atrás", color = EighthTheme.TextSecondary, fontSize = 13.sp)
    }
}

@Composable
internal fun SectionTitle(text: String) {
    Text(
        text,
        color = EighthTheme.TextPrimary,
        fontSize = 18.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.4).sp,
        modifier = Modifier.padding(top = 10.dp, bottom = 14.dp),
    )
}

/** Reproducir + Aleatorio, como `playButtons()` de la web. */
@Composable
internal fun PlayButtons(enabled: Boolean, onPlay: () -> Unit, onShuffle: () -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PillButton("Reproducir", onPlay, icon = Icons.Rounded.PlayArrow, primary = true, enabled = enabled)
        PillButton("Aleatorio", onShuffle, icon = Icons.Rounded.Shuffle, enabled = enabled)
    }
}

/** Cabecera de álbum, artista o playlist: portada grande e información abajo. */
@Composable
internal fun Hero(
    kind: String,
    title: String,
    art: ByteArray?,
    round: Boolean = false,
    subtitle: @Composable () -> Unit,
    actions: @Composable () -> Unit,
) {
    Row(Modifier.fillMaxWidth().padding(bottom = 26.dp), verticalAlignment = Alignment.Bottom) {
        Cover(
            art = art,
            label = if (round) "" else title,
            size = 220.dp,
            shape = if (round) CircleShape else RoundedCornerShape(EighthTheme.RadiusL),
            modifier = Modifier.width(220.dp),
        )
        Spacer(Modifier.width(28.dp))
        Column(Modifier.weight(1f).padding(bottom = 6.dp)) {
            Text(
                kind.uppercase(),
                color = EighthTheme.TextTertiary,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.6.sp,
            )
            Text(
                title,
                color = EighthTheme.TextPrimary,
                fontSize = 36.sp,
                lineHeight = 40.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-1).sp,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(vertical = 6.dp),
            )
            Box(Modifier.padding(bottom = 18.dp)) { subtitle() }
            actions()
        }
    }
}

/** Celda de la rejilla: portada, título y artista (`albumCell` de la web). */
@Composable
internal fun AlbumCell(
    title: String,
    artist: String?,
    art: ByteArray?,
    playing: Boolean,
    onOpen: () -> Unit,
    onPlay: () -> Unit,
    onArtist: ((String) -> Unit)?,
) {
    val accent = EighthTheme.accent(animatedAura())
    Column(Modifier.pressClickable(pressedScale = 0.96f, onClick = onOpen)) {
        Box {
            Cover(art, title, 200.dp, Modifier.fillMaxWidth(), highlight = if (playing) accent else null)
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .padding(8.dp)
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(EighthTheme.Solid.copy(alpha = 0.92f))
                    .pressClickable(pressedScale = 0.88f, onClick = onPlay),
                contentAlignment = Alignment.Center,
            ) {
                if (playing) {
                    EqualizerBars(EighthTheme.OnSolid, Modifier.size(16.dp))
                } else {
                    Icon(Icons.Rounded.PlayArrow, "Reproducir", tint = EighthTheme.OnSolid, modifier = Modifier.size(22.dp))
                }
            }
        }
        Text(
            title,
            color = if (playing) accent else EighthTheme.TextPrimary,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 9.dp),
        )
        if (!artist.isNullOrBlank()) {
            Text(
                artist,
                color = EighthTheme.TextSecondary,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = if (onArtist != null) Modifier.clickable { onArtist(artist) } else Modifier,
            )
        }
    }
}

/**
 * Fila de canción en tabla (`.tr` de la web). En álbum: número, título y
 * duración; en el resto: portada, artista y álbum en columnas (el álbum se
 * oculta si [wide] es false). Un toque reproduce; "⋯" abre las acciones.
 */
@Composable
internal fun TrackRow(
    song: Song,
    number: Int,
    albumKind: Boolean,
    wide: Boolean,
    isCurrent: Boolean,
    albumArtist: String?,
    onPlay: () -> Unit,
    onArtist: (String) -> Unit,
    onAlbum: (() -> Unit)?,
    onAddToNext: () -> Unit,
    onAddToEnd: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onRemoveFromPlaylist: (() -> Unit)? = null,
    line: String? = null,
) {
    val accent = EighthTheme.accent(animatedAura())
    Row(
        Modifier
            .fillMaxWidth()
            .height(if (albumKind && line == null) 48.dp else 54.dp)
            .clip(RoundedCornerShape(EighthTheme.RadiusS))
            .background(if (isCurrent) accent.copy(alpha = 0.12f) else Color.Transparent)
            .clickable(onClick = onPlay)
            .padding(start = 8.dp, end = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(30.dp), contentAlignment = Alignment.CenterEnd) {
            if (isCurrent) {
                EqualizerBars(accent, Modifier.size(14.dp))
            } else {
                Text(number.toString(), color = EighthTheme.TextTertiary, fontSize = 13.sp)
            }
        }
        Spacer(Modifier.width(14.dp))
        if (!albumKind) {
            Cover(song.albumArt, "", 40.dp, Modifier.size(40.dp), shape = RoundedCornerShape(8.dp))
            Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1.6f)) {
            Text(
                song.displayTitle,
                color = if (isCurrent) accent else EighthTheme.TextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val sub = when {
                line != null -> "«$line»"
                albumKind && !song.artist.isNullOrBlank() && song.artist != albumArtist -> song.artist
                else -> null
            }
            if (sub != null) {
                Text(sub, color = EighthTheme.TextSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (!albumKind) {
            Spacer(Modifier.width(12.dp))
            val artist = song.artist.orEmpty()
            Text(
                artist,
                color = EighthTheme.TextSecondary,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .then(
                        Artists.primaryArtist(artist)?.let { main -> Modifier.clickable { onArtist(main) } } ?: Modifier,
                    ),
            )
            if (wide) {
                Spacer(Modifier.width(12.dp))
                val album = song.album.orEmpty()
                Text(
                    album,
                    color = EighthTheme.TextSecondary,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .then(if (onAlbum != null && album.isNotEmpty()) Modifier.clickable(onClick = onAlbum) else Modifier),
                )
            }
        }
        Text(
            song.durationMs?.takeIf { it > 0 }?.let { fmtMs(it) }.orEmpty(),
            color = EighthTheme.TextTertiary,
            fontSize = 13.sp,
            textAlign = TextAlign.End,
            modifier = Modifier.width(56.dp),
        )
        Spacer(Modifier.width(4.dp))
        SongMenuButton(
            song = song,
            onAddToNext = onAddToNext,
            onAddToEnd = onAddToEnd,
            onAddToPlaylist = onAddToPlaylist,
            onRemoveFromPlaylist = onRemoveFromPlaylist,
        )
    }
}

/** Mensaje centrado de una vista vacía (`.empty-state`). */
@Composable
internal fun EmptyView(title: String, text: String? = null, modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxWidth().padding(vertical = 80.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(title, color = EighthTheme.TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
        if (text != null) {
            Text(text, color = EighthTheme.TextSecondary, fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp))
        }
    }
}
