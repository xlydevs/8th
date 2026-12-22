package com.xly.u_8th.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.ui.text.style.TextAlign
import com.xly.u_8th.util.fmtMs
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xly.u_8th.data.LOOSE_SONGS_TITLE
import com.xly.u_8th.domain.Song
import com.xly.u_8th.ui.LibrarySearch
import com.xly.u_8th.ui.theme.EighthTheme
import com.xly.u_8th.ui.theme.animatedAura
import com.xly.u_8th.util.AppStrings

/**
 * Espera tras cerrar el sheet antes del trabajo pesado de reproducir: sin
 * esto compite con la animación de bajada.
 */
const val SHEET_PLAY_DELAY_MS = 200L

/**
 * Sheet de detalle de álbum, al estilo de los reproductores modernos:
 * portada grande sobre un degradado de su color, título, artista y acciones;
 * debajo las pistas en filas planas (número, título, duración, menú). La
 * portada no se repite en cada fila y el artista solo aparece cuando una
 * pista no es del artista del álbum. Al bajar, una barra compacta mantiene
 * el nombre del álbum a la vista.
 */
@Composable
fun AlbumDetailsSheet(
    albumName: String,
    albumSongs: List<Song>,
    currentSongPath: String?,
    artistName: String?,
    onArtistTap: (String) -> Unit,
    onPlayAlbum: (String, List<Song>, Int) -> Unit,
    onPlayAlbumShuffled: (String, List<Song>) -> Unit,
    onAddToNext: (Song) -> Unit,
    onAddToEnd: (Song) -> Unit,
    onDismiss: () -> Unit,
    /** Portada tocada para abrir la ficha; null si no hay (la ficha sube desde abajo). */
    origin: CoverOrigin? = null,
    /** Canciones a añadir a una playlist (una o el álbum entero); null lo oculta. */
    onAddToPlaylist: ((List<Song>) -> Unit)? = null,
) {
    val aura = animatedAura()
    val coverArt = albumSongs.firstOrNull { it.albumArt != null }?.albumArt
    val coverColor = rememberCoverColor(coverArt) ?: aura
    // Acento de ESTE álbum (artista, pista que suena), no el de la canción en
    // reproducción; animado porque el color de la portada llega tras decodificar.
    val accent by animateColorAsState(EighthTheme.accent(coverColor), tween(300), label = "albumAccent")
    val listState = rememberLazyListState()
    // Cabecera que sigue al dedo: portada que se encoge y barra compacta.
    val collapse = rememberSheetCollapseState(listState)
    // Pista "propia": quita el número de disco que MediaStore codifica
    // como disco * 1000 + pista. Sin número, la posición en el álbum.
    val trackNumbers = remember(System.identityHashCode(albumSongs)) {
        albumSongs.mapIndexed { i, song -> song.trackNumber?.rem(1000)?.takeIf { it > 0 } ?: (i + 1) }
    }
    val albumArtistKey = remember(artistName) { artistName?.trim()?.lowercase() }

    CoverSheet(
        origin = origin,
        onDismiss = onDismiss,
        art = coverArt,
        color = coverColor,
    ) { sheet ->
        // La barra compacta va superpuesta y sin fondo; bajo ella la lista
        // se desvanece con una máscara. Nada cambia de tamaño: redimensionar
        // la lista a mitad de un fling hacía saltar el scroll.
        Box(Modifier.weight(1f)) {
            SheetCoverGlow(collapse, coverColor, visible = sheet::glowAlpha)
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .fadeUnderBar { collapse.barReveal },
            ) {
                item(key = SHEET_HEADER_KEY) {
                    AlbumHeader(
                        progress = { collapse.headerProgress },
                        albumName = albumName,
                        albumSongs = albumSongs,
                        coverArt = coverArt,
                        artistName = artistName,
                        accent = accent,
                        onArtistTap = onArtistTap,
                        coverModifier = remember(sheet) { sheet.heroCover { heroAlpha(collapse.headerProgress) } },
                    )
                }
                item(key = "actions") {
                    Row(Modifier.padding(top = 18.dp, bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        PillButton(
                            label = "Reproducir",
                            onClick = {
                                sheet.close()
                                onPlayAlbum(albumName, albumSongs, 0)
                            },
                            modifier = Modifier.weight(1f),
                            icon = Icons.Rounded.PlayArrow,
                            primary = true,
                        )
                        Spacer(Modifier.width(10.dp))
                        // Solo icono: con cuatro botones los dos textos salían cortados.
                        GlassIconButton(
                            icon = Icons.Rounded.Shuffle,
                            contentDescription = "Aleatorio",
                            onClick = {
                                sheet.close()
                                onPlayAlbumShuffled(albumName, albumSongs)
                            },
                        )
                        if (onAddToPlaylist != null) {
                            Spacer(Modifier.width(10.dp))
                            GlassIconButton(
                                icon = Icons.AutoMirrored.Rounded.PlaylistAdd,
                                contentDescription = "Añadir álbum a playlist",
                                onClick = { onAddToPlaylist(albumSongs) },
                            )
                        }
                        AlbumFileMenu(albumName, albumSongs, coverArt)
                    }
                }
                // `key` por canción: sin él, el estado interno de la fila
                // (menú desplegable) se reasigna por posición.
                items(
                    count = albumSongs.size,
                    key = { index -> albumSongs[index].stableId },
                ) { index ->
                    val song = albumSongs[index]
                    val songArtist = song.artist?.trim()
                    TrackRow(
                        number = trackNumbers[index],
                        song = song,
                        // Solo si difiere del artista del álbum (feats, recopilatorios).
                        subtitle = songArtist?.takeIf { it.lowercase() != albumArtistKey },
                        isCurrent = currentSongPath != null && currentSongPath == song.playUri,
                        accent = accent,
                        onTap = {
                            sheet.close()
                            onPlayAlbum(albumName, albumSongs, index)
                        },
                        onAddToNext = { onAddToNext(song) },
                        onAddToEnd = { onAddToEnd(song) },
                        onAddToPlaylist = onAddToPlaylist?.let { add -> { add(listOf(song)) } },
                    )
                }
                item(key = "bottom") {
                    Spacer(Modifier.navigationBarsPadding().height(16.dp))
                }
            }
            CollapsedSheetBar(
                reveal = collapse.barReveal,
                title = albumName,
                coverArt = coverArt,
                fallbackIcon = Icons.Rounded.Album,
                coverModifier = remember(sheet) { sheet.barCover { collapse.barReveal } },
            )
        }
    }
}

@Composable
private fun AlbumHeader(
    /** 0..1, cuánto de la cabecera ha salido por arriba (lambda: sin recomponer). */
    progress: () -> Float,
    albumName: String,
    albumSongs: List<Song>,
    coverArt: ByteArray?,
    artistName: String?,
    accent: Color,
    onArtistTap: (String) -> Unit,
    coverModifier: Modifier,
) {
    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        val coverSize = sheetCoverSize(maxWidth)
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
            Spacer(Modifier.height(SHEET_COVER_TOP))
            SheetHeroCover(
                progress = progress,
                art = coverArt,
                size = coverSize,
                fallbackIcon = Icons.Rounded.Album,
                coverModifier = coverModifier,
            )
            Spacer(Modifier.height(20.dp))
            Text(
                albumName,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.5).sp,
                lineHeight = 26.sp,
                color = EighthTheme.TextPrimary,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            // Artista clicable -> álbumes del artista. Se guarda el valor YA
            // recortado: `canTapArtist` no permite al compilador
            // hacer smart-cast del parámetro capturado.
            val tappedArtist = artistName?.trim().orEmpty()
            val canTapArtist = tappedArtist.isNotEmpty()
            Row(
                Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .pressClickable(enabled = canTapArtist, pressedScale = 0.95f) { onArtistTap(tappedArtist) }
                    .padding(horizontal = 6.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    artistName ?: AppStrings.UNKNOWN,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (canTapArtist) accent else EighthTheme.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (canTapArtist) {
                    Icon(Icons.Rounded.ChevronRight, null, tint = accent, modifier = Modifier.size(18.dp))
                }
            }
            Spacer(Modifier.height(2.dp))
            val totalMs = albumSongs.sumOf { it.durationMs ?: 0L }
            val count = albumSongs.size
            Text(
                buildString {
                    append(if (count == 1) "1 canción" else "$count canciones")
                    if (totalMs > 0) append(" · ").append(formatListLength(totalMs))
                },
                fontSize = 12.sp,
                color = EighthTheme.TextTertiary,
            )
        }
    }
}

/** Fila plana de pista: número (o ecualizador si suena), título, duración y menú. */
@Composable
private fun TrackRow(
    number: Int,
    song: Song,
    subtitle: String?,
    isCurrent: Boolean,
    accent: Color,
    onTap: () -> Unit,
    onAddToNext: () -> Unit,
    onAddToEnd: () -> Unit,
    onAddToPlaylist: (() -> Unit)?,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(EighthTheme.RadiusM))
            .background(if (isCurrent) accent.copy(alpha = 0.12f) else Color.Transparent)
            .clickable(onClick = onTap)
            .heightIn(min = 54.dp)
            .padding(start = 4.dp, end = 0.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(32.dp), contentAlignment = Alignment.Center) {
            if (isCurrent) {
                Icon(Icons.Rounded.Equalizer, "Sonando", tint = accent, modifier = Modifier.size(18.dp))
            } else {
                Text(
                    "$number",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = EighthTheme.TextTertiary,
                    maxLines = 1,
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(
                song.displayTitle,
                fontSize = 15.sp,
                fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Medium,
                letterSpacing = (-0.2).sp,
                color = if (isCurrent) accent else EighthTheme.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle != null) {
                Text(
                    subtitle,
                    fontSize = 12.sp,
                    color = EighthTheme.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        song.durationMs?.takeIf { it > 0 }?.let { d ->
            Spacer(Modifier.width(8.dp))
            Text(fmtMs(d), fontSize = 13.sp, color = EighthTheme.TextTertiary, maxLines = 1)
        }
        SongMenuButton(
            song = song,
            onAddToNext = onAddToNext,
            onAddToEnd = onAddToEnd,
            onAddToPlaylist = onAddToPlaylist,
        )
    }
}

/**
 * Sheet de álbumes de un artista: nombre, recuento ("X álbumes + N
 * canciones"), botón de reproducir y la lista de álbumes; al final, si las
 * hay, una fila con las canciones fuera de esos álbumes.
 */
@Composable
fun ArtistAlbumsSheet(
    artist: String,
    albums: List<Pair<String, List<Song>>>,
    /** Canciones del artista que no están en [albums] (ver Artists.looseSongsOf). */
    looseSongs: List<Song>,
    onOpenAlbum: (String, List<Song>, CoverOrigin) -> Unit,
    /** Reproduce todas las canciones del artista: álbumes y sueltas. */
    onPlayArtist: (String, List<Song>) -> Unit,
    /** Igual que [onPlayArtist] pero en aleatorio. */
    onPlayArtistShuffled: (String, List<Song>) -> Unit,
    onDismiss: () -> Unit,
) {
    val artistSongs = remember(System.identityHashCode(albums), System.identityHashCode(looseSongs)) { albums.flatMap { it.second } + looseSongs }
    // Foto del artista: portada de su primer álbum (o de una canción suelta).
    val photoArt = remember(System.identityHashCode(albums), System.identityHashCode(looseSongs)) {
        albums.firstNotNullOfOrNull { (_, s) -> s.firstOrNull { it.albumArt != null }?.albumArt }
            ?: looseSongs.firstOrNull { it.albumArt != null }?.albumArt
    }
    val photo = rememberArtBitmap(photoArt, 64.dp)
    GlassBottomSheet(onDismiss, art = photoArt, color = rememberCoverColor(photoArt)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (photo != null) {
                Image(
                    bitmap = photo,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(64.dp).clip(androidx.compose.foundation.shape.CircleShape),
                )
                Spacer(Modifier.width(14.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(
                    artist,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.5).sp,
                    color = EighthTheme.TextPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                val summary = LibrarySearch.artistCountLabel(albums.size, looseSongs.size)
                if (summary.isNotEmpty()) {
                    Text(summary, fontSize = 12.sp, color = EighthTheme.TextTertiary)
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        Row {
            PillButton(
                label = "Reproducir",
                onClick = {
                    onDismiss()
                    onPlayArtist(artist, artistSongs)
                },
                modifier = Modifier.weight(1f),
                icon = Icons.Rounded.PlayArrow,
                primary = true,
                enabled = artistSongs.isNotEmpty(),
            )
            Spacer(Modifier.width(10.dp))
            PillButton(
                label = "Aleatorio",
                onClick = {
                    onDismiss()
                    onPlayArtistShuffled(artist, artistSongs)
                },
                modifier = Modifier.weight(1f),
                icon = Icons.Rounded.Shuffle,
                enabled = artistSongs.isNotEmpty(),
            )
        }
        Spacer(Modifier.height(18.dp))
        if (albums.isEmpty() && looseSongs.isEmpty()) {
            Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                Text(
                    "Sin álbumes de este artista",
                    color = EighthTheme.TextSecondary,
                    fontSize = 14.sp,
                )
            }
        } else {
            LazyColumn(Modifier.weight(1f)) {
                items(
                    count = albums.size,
                    key = { index -> albums[index].first },
                ) { index ->
                    val (albumName, albumSongs) = albums[index]
                    AlbumRow(
                        albumName = albumName,
                        albumSongs = albumSongs,
                        onClick = { onOpenAlbum(albumName, albumSongs, it) },
                    )
                }
                if (looseSongs.isNotEmpty()) {
                    // Clave con prefijo: no choca con un álbum llamado igual.
                    item(key = "loose:$LOOSE_SONGS_TITLE") {
                        AlbumRow(
                            albumName = LOOSE_SONGS_TITLE,
                            albumSongs = looseSongs,
                            onClick = { onOpenAlbum(LOOSE_SONGS_TITLE, looseSongs, it) },
                        )
                    }
                }
            }
        }
    }
}

private fun countLabel(n: Int, one: String, many: String): String = if (n == 1) "1 $one" else "$n $many"

@Composable
private fun AlbumRow(
    albumName: String,
    albumSongs: List<Song>,
    onClick: (CoverOrigin) -> Unit,
) {
    val origin = rememberCoverOrigin(46.dp, EighthTheme.RadiusS)
    val art = rememberArtBitmap(albumSongs.firstOrNull { it.albumArt != null }?.albumArt, targetSize = 46.dp)
    Box(Modifier.padding(bottom = 6.dp)) {
        Row(
            Modifier
                .fillMaxWidth()
                .pressClickable(pressedScale = 0.97f) { onClick(origin) }
                .glassCard()
                .padding(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (art != null) {
                Image(
                    bitmap = art,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(46.dp)
                        .coverOrigin(origin)
                        .clip(RoundedCornerShape(EighthTheme.RadiusS)),
                )
            } else {
                Box(
                    Modifier
                        .size(46.dp)
                        .coverOrigin(origin)
                        .background(EighthTheme.GlassSurfaceLight.copy(alpha = 0.9f), RoundedCornerShape(EighthTheme.RadiusS)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.Album, null, tint = EighthTheme.TextSecondary, modifier = Modifier.size(20.dp))
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    albumName,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    letterSpacing = (-0.2).sp,
                    color = EighthTheme.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    countLabel(albumSongs.size, "canción", "canciones"),
                    color = EighthTheme.TextSecondary,
                    fontSize = 12.sp,
                )
            }
            Icon(Icons.Rounded.ChevronRight, null, tint = EighthTheme.TextTertiary, modifier = Modifier.size(20.dp))
        }
    }
}

/** "⋯" del álbum: editar sus etiquetas o borrarlo del teléfono. */
@Composable
internal fun AlbumFileMenu(albumName: String, albumSongs: List<Song>, coverArt: ByteArray?) {
    val edit = LocalEditSongs.current
    val delete = LocalDeleteSongs.current
    if (edit == null && delete == null) return
    var open by remember { mutableStateOf(false) }
    Spacer(Modifier.width(10.dp))
    GlassIconButton(
        icon = Icons.Rounded.MoreHoriz,
        contentDescription = "Opciones del álbum",
        onClick = { open = true },
        active = open,
    )
    if (!open) return
    val thumb = rememberArtBitmap(coverArt, targetSize = 52.dp)
    ActionSheet(onDismiss = { open = false }, art = coverArt) {
        ActionSheetHeader(
            title = albumName,
            subtitle = if (albumSongs.size == 1) "1 canción" else "${albumSongs.size} canciones",
            art = thumb?.let { bitmap ->
                {
                    Image(
                        bitmap,
                        null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(52.dp).clip(RoundedCornerShape(EighthTheme.RadiusM)),
                    )
                }
            },
        )
        ActionGroup {
            if (edit != null) {
                ActionRow(Icons.Rounded.Edit, "Editar álbum", {
                    open = false
                    edit(EditTarget(albumSongs, albumName, isAlbum = true))
                })
            }
            if (delete != null) {
                ActionRow(Icons.Rounded.DeleteOutline, "Borrar del teléfono", {
                    open = false
                    delete(DeleteTarget(albumSongs, albumName, isAlbum = true))
                }, destructive = true)
            }
        }
    }
}
