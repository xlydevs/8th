package com.xly.u_8th.ui.components

import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.text.style.TextAlign
import com.xly.u_8th.ui.theme.pickCoverColor
import com.xly.u_8th.util.fmtMs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.Image
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
    // Progreso del scroll por la cabecera, para que las transiciones sigan
    // al dedo (también al volver) en vez de saltar en un umbral:
    // headerProgress 0..1 = cuánto de la cabecera ha salido por arriba;
    // barReveal 0..1 = la barra compacta, en los últimos 56 dp de cabecera
    // (cuando el título del álbum llega arriba).
    val density = LocalDensity.current
    val revealSpanPx = with(density) { 56.dp.toPx() }
    val headerProgress by remember {
        derivedStateOf {
            val header = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == "header" }
            when {
                listState.firstVisibleItemIndex > 0 || header == null -> 1f
                header.size <= 0 -> 0f
                else -> (listState.firstVisibleItemScrollOffset.toFloat() / header.size).coerceIn(0f, 1f)
            }
        }
    }
    val barReveal by remember {
        derivedStateOf {
            val header = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == "header" }
            when {
                listState.firstVisibleItemIndex > 0 || header == null -> 1f
                else -> {
                    val start = header.size - revealSpanPx * 2
                    ((listState.firstVisibleItemScrollOffset - start) / revealSpanPx).coerceIn(0f, 1f)
                }
            }
        }
    }
    // Pista "propia": quita el número de disco que MediaStore codifica
    // como disco * 1000 + pista. Sin número, la posición en el álbum.
    val trackNumbers = remember(albumSongs) {
        albumSongs.mapIndexed { i, song -> song.trackNumber?.rem(1000)?.takeIf { it > 0 } ?: (i + 1) }
    }
    val albumArtistKey = remember(artistName) { artistName?.trim()?.lowercase() }

    GlassBottomSheet(
        onDismiss = onDismiss,
        heightFraction = 1f,
        // El mismo fondo que la biblioteca, con la portada de este álbum.
        backdrop = { LibraryBackdrop(art = coverArt, aura = { coverColor }) },
    ) {
        // La barra compacta va superpuesta y sin fondo; bajo ella la lista
        // se desvanece con una máscara. Nada cambia de tamaño: redimensionar
        // la lista a mitad de un fling hacía saltar el scroll.
        Box(Modifier.weight(1f)) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .fadeUnderBar { barReveal },
            ) {
                item(key = "header") {
                    AlbumHeader(
                        progress = { headerProgress },
                        albumName = albumName,
                        albumSongs = albumSongs,
                        coverArt = coverArt,
                        coverColor = coverColor,
                        artistName = artistName,
                        accent = accent,
                        onArtistTap = onArtistTap,
                    )
                }
                item(key = "actions") {
                    Row(Modifier.padding(top = 18.dp, bottom = 14.dp)) {
                        PillButton(
                            label = "Reproducir",
                            onClick = {
                                onDismiss()
                                onPlayAlbum(albumName, albumSongs, 0)
                            },
                            modifier = Modifier.weight(1f),
                            icon = Icons.Rounded.PlayArrow,
                            primary = true,
                        )
                        Spacer(Modifier.width(10.dp))
                        PillButton(
                            label = "Aleatorio",
                            onClick = {
                                onDismiss()
                                onPlayAlbumShuffled(albumName, albumSongs)
                            },
                            modifier = Modifier.weight(1f),
                            icon = Icons.Rounded.Shuffle,
                        )
                        if (onAddToPlaylist != null) {
                            Spacer(Modifier.width(10.dp))
                            GlassIconButton(
                                icon = Icons.AutoMirrored.Rounded.PlaylistAdd,
                                contentDescription = "Añadir álbum a playlist",
                                onClick = { onAddToPlaylist(albumSongs) },
                                size = EighthTheme.IconButtonM,
                            )
                        }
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
                            onDismiss()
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
            CollapsedAlbumBar(
                reveal = barReveal,
                albumName = albumName,
                coverArt = coverArt,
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
    coverColor: Color,
    artistName: String?,
    accent: Color,
    onArtistTap: (String) -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        val coverSize = (maxWidth * 0.62f).coerceAtMost(260.dp)
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
            Spacer(Modifier.height(4.dp))
            val cover = rememberArtBitmap(coverArt, coverSize)
            val shape = RoundedCornerShape(EighthTheme.RadiusL)
            Box(
                Modifier
                    .size(coverSize)
                    // La portada se encoge y se desvanece al subir, anclada
                    // abajo para que no se separe del título.
                    .graphicsLayer {
                        val p = progress()
                        val scale = 1f - 0.22f * p
                        scaleX = scale
                        scaleY = scale
                        alpha = (1f - p * 1.4f).coerceIn(0f, 1f)
                        transformOrigin = TransformOrigin(0.5f, 1f)
                    }
                    .shadow(28.dp, shape, spotColor = coverColor, ambientColor = coverColor.copy(alpha = 0.4f))
                    .clip(shape)
                    .background(EighthTheme.GlassSurfaceLight),
                contentAlignment = Alignment.Center,
            ) {
                if (cover != null) {
                    Image(cover, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                } else {
                    Icon(Icons.Rounded.Album, null, tint = EighthTheme.TextTertiary, modifier = Modifier.size(64.dp))
                }
            }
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
                    if (totalMs > 0) append(" · ").append(formatAlbumLength(totalMs))
                },
                fontSize = 12.sp,
                color = EighthTheme.TextTertiary,
            )
        }
    }
}

/** "48 min" o "1 h 12 min". */
private fun formatAlbumLength(ms: Long): String {
    val min = (ms / 60_000).coerceAtLeast(1)
    return if (min < 60) "$min min" else "${min / 60} h ${min % 60} min"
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
            onAddToNext = onAddToNext,
            onAddToEnd = onAddToEnd,
            onAddToPlaylist = onAddToPlaylist,
        )
    }
}

/** Alto de la barra compacta: 8 + 32 (portada) + 8. */
private val COLLAPSED_BAR_HEIGHT = 48.dp

/**
 * Oculta la lista bajo la barra compacta (con un borde suave de 20 dp).
 * [reveal] 0..1 la aparece con la barra; con 0 no recorta nada.
 */
private fun Modifier.fadeUnderBar(revealOf: () -> Float): Modifier = this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        val reveal = revealOf()
        if (reveal <= 0f || size.height <= 0f) return@drawWithContent
        val solid = COLLAPSED_BAR_HEIGHT.toPx() / size.height
        val edge = (COLLAPSED_BAR_HEIGHT + 20.dp).toPx() / size.height
        val hidden = Color.Black.copy(alpha = 1f - reveal)
        drawRect(
            Brush.verticalGradient(
                0f to hidden,
                solid to hidden,
                edge.coerceAtMost(1f) to Color.Black,
                1f to Color.Black,
            ),
            blendMode = BlendMode.DstIn,
        )
    }

/** Barra fija con portada mini y nombre del álbum, visible al bajar por la lista. */
@Composable
private fun CollapsedAlbumBar(reveal: Float, albumName: String, coverArt: ByteArray?) {
    if (reveal <= 0f) return
    Row(
        Modifier
            .fillMaxWidth()
            .height(COLLAPSED_BAR_HEIGHT)
            // Entra subiendo 10 dp mientras aparece.
            .graphicsLayer {
                alpha = reveal
                translationY = (1f - reveal) * 10.dp.toPx()
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val mini = rememberArtBitmap(coverArt, 32.dp)
        Box(
            Modifier
                .size(32.dp)
                .clip(RoundedCornerShape(EighthTheme.RadiusS))
                .background(EighthTheme.GlassSurfaceLight),
            contentAlignment = Alignment.Center,
        ) {
            if (mini != null) {
                Image(mini, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            } else {
                Icon(Icons.Rounded.Album, null, tint = EighthTheme.TextTertiary, modifier = Modifier.size(16.dp))
            }
        }
        Spacer(Modifier.width(10.dp))
        Text(
            albumName,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            color = EighthTheme.TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Color de la portada (ver [pickCoverColor]), calculado fuera del hilo
 * principal sobre una miniatura.
 */
@Composable
private fun rememberCoverColor(art: ByteArray?): Color? {
    val color by produceState<Color?>(initialValue = null, art) {
        if (art == null || art.isEmpty()) return@produceState
        value = withContext(Dispatchers.Default) {
            runCatching {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(art, 0, art.size, bounds)
                var sample = 1
                while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 128) sample *= 2
                val bmp = BitmapFactory.decodeByteArray(
                    art, 0, art.size,
                    BitmapFactory.Options().apply { inSampleSize = sample },
                ) ?: return@runCatching null
                val picked = pickCoverColor(bmp)
                bmp.recycle()
                Color(picked).copy(alpha = 1f)
            }.getOrNull()
        }
    }
    return color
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
    onOpenAlbum: (String, List<Song>) -> Unit,
    /** Reproduce todas las canciones del artista: álbumes y sueltas. */
    onPlayArtist: (String, List<Song>) -> Unit,
    /** Igual que [onPlayArtist] pero en aleatorio. */
    onPlayArtistShuffled: (String, List<Song>) -> Unit,
    onDismiss: () -> Unit,
) {
    val artistSongs = remember(albums, looseSongs) { albums.flatMap { it.second } + looseSongs }
    // Foto del artista: portada de su primer álbum (o de una canción suelta).
    val photoArt = remember(albums, looseSongs) {
        albums.firstNotNullOfOrNull { (_, s) -> s.firstOrNull { it.albumArt != null }?.albumArt }
            ?: looseSongs.firstOrNull { it.albumArt != null }?.albumArt
    }
    val photo = rememberArtBitmap(photoArt, 64.dp)
    GlassBottomSheet(onDismiss = onDismiss, heightFraction = 1f) {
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
        Spacer(Modifier.height(12.dp))
        SheetDivider()
        Spacer(Modifier.height(12.dp))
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
                        onClick = { onOpenAlbum(albumName, albumSongs) },
                    )
                }
                if (looseSongs.isNotEmpty()) {
                    // Clave con prefijo: no choca con un álbum llamado igual.
                    item(key = "loose:$LOOSE_SONGS_TITLE") {
                        AlbumRow(
                            albumName = LOOSE_SONGS_TITLE,
                            albumSongs = looseSongs,
                            onClick = { onOpenAlbum(LOOSE_SONGS_TITLE, looseSongs) },
                        )
                    }
                }
            }
        }
    }
}

/** Título de la fila (y de la ficha) con las canciones fuera de álbumes. */
private const val LOOSE_SONGS_TITLE = "Fuera de álbumes"

private fun countLabel(n: Int, one: String, many: String): String = if (n == 1) "1 $one" else "$n $many"

@Composable
private fun AlbumRow(
    albumName: String,
    albumSongs: List<Song>,
    onClick: () -> Unit,
) {
    val art = rememberArtBitmap(albumSongs.firstOrNull { it.albumArt != null }?.albumArt, targetSize = 46.dp)
    Box(Modifier.padding(bottom = 6.dp)) {
        Row(
            Modifier
                .fillMaxWidth()
                .pressClickable(pressedScale = 0.97f, onClick = onClick)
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
                        .clip(RoundedCornerShape(EighthTheme.RadiusS)),
                )
            } else {
                Box(
                    Modifier
                        .size(46.dp)
                        .background(EighthTheme.GlassSurfaceLight.copy(alpha = 0.9f), RoundedCornerShape(EighthTheme.RadiusS))
                        .border(BorderStroke(0.7.dp, EighthTheme.GlassBorder), RoundedCornerShape(EighthTheme.RadiusS)),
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
