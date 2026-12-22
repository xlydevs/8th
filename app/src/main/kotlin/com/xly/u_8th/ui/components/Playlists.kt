package com.xly.u_8th.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.ui.graphics.vector.ImageVector
import com.xly.u_8th.domain.LibraryInsights
import com.xly.u_8th.domain.PlaylistEdits
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.HideImage
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Search
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.style.TextAlign
import com.xly.u_8th.util.AppStrings
import com.xly.u_8th.util.fmtMs
import com.xly.u_8th.util.normSearch
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import kotlinx.coroutines.delay
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.xly.u_8th.domain.Playlist
import com.xly.u_8th.domain.Song
import com.xly.u_8th.ui.theme.EighthTheme
import com.xly.u_8th.ui.theme.animatedAura

/**
 * Canciones de [playlist] que siguen en la biblioteca, en su orden. Al
 * cachearlo, la clave es la IDENTIDAD de `songsByPath`: Song.equals solo
 * compara la ruta, así que un mapa nuevo con portadas sería "igual".
 */
fun Playlist.resolve(songsByPath: Map<String, Song>): List<Song> = songPaths.mapNotNull { songsByPath[it] }

private fun summaryOf(songs: List<Song>): String {
    val totalMs = songs.sumOf { it.durationMs ?: 0L }
    return buildString {
        append(if (songs.size == 1) "1 canción" else "${songs.size} canciones")
        if (totalMs > 0) append(" · ").append(formatListLength(totalMs))
    }
}

/**
 * Carátulas de hasta 4 álbumes distintos de la lista, para el mosaico. Sin
 * `remember`: Song.equals solo compara la ruta y una portada que llega
 * después no invalidaría la caché; parar en 4 lo deja barato.
 */
private fun mosaicArts(songs: List<Song>): List<ByteArray> {
    val seen = HashSet<String>()
    val out = ArrayList<ByteArray>(4)
    for (song in songs) {
        val art = song.albumArt ?: continue
        if (seen.add(song.album ?: song.path)) {
            out += art
            if (out.size == 4) break
        }
    }
    return out
}

/**
 * Portada de una playlist, a todo el hueco del padre: la elegida por el
 * usuario; si no, un mosaico 2×2 con 4 álbumes distintos, la única carátula
 * que haya o un icono.
 */
@Composable
private fun PlaylistArtwork(
    customCover: ByteArray?,
    songs: List<Song>,
    size: Dp,
    fallbackIcon: ImageVector = Icons.AutoMirrored.Rounded.QueueMusic,
) {
    val arts = if (customCover != null) listOf(customCover) else mosaicArts(songs)
    Box(Modifier.fillMaxSize().background(EighthTheme.GlassSurfaceLight), contentAlignment = Alignment.Center) {
        when {
            arts.size >= 4 -> Column(Modifier.fillMaxSize()) {
                for (rowArts in arts.chunked(2)) {
                    Row(Modifier.weight(1f).fillMaxWidth()) {
                        for (art in rowArts) {
                            val bmp = rememberArtBitmap(art, size / 2)
                            Box(Modifier.weight(1f).fillMaxHeight()) {
                                if (bmp != null) {
                                    Image(bmp, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                                }
                            }
                        }
                    }
                }
            }
            arts.isNotEmpty() -> {
                val bmp = rememberArtBitmap(arts.first(), size)
                if (bmp != null) {
                    Image(bmp, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                }
            }
            else -> Icon(
                fallbackIcon,
                null,
                tint = EighthTheme.TextTertiary,
                modifier = Modifier.size(size * 0.3f),
            )
        }
    }
}

/** Icono de una lista sin carátulas; las automáticas llevan el suyo. */
private fun playlistIcon(id: String): ImageVector = when (id) {
    PlaylistEdits.FAVORITES_ID -> Icons.Rounded.Favorite
    LibraryInsights.MOST_PLAYED -> Icons.Rounded.BarChart
    LibraryInsights.RECENT -> Icons.Rounded.History
    LibraryInsights.ADDED -> Icons.Rounded.NewReleases
    else -> Icons.AutoMirrored.Rounded.QueueMusic
}

/** Las hace la app sola: ni se editan ni se borran. */
val Playlist.isAutomatic: Boolean get() = id.startsWith(LibraryInsights.AUTO_PREFIX)

/** Favoritos es una playlist normal, salvo que no se renombra ni se borra. */
val Playlist.isFavorites: Boolean get() = id == PlaylistEdits.FAVORITES_ID

/** Favoritos vacía: existe en la pestaña antes de marcar la primera canción. */
val EMPTY_FAVORITES = Playlist(PlaylistEdits.FAVORITES_ID, "Favoritos", emptyList())

/** Título y consejo de una lista sin canciones. */
internal fun emptyPlaylistText(playlist: Playlist): Pair<String, String> = when {
    playlist.isFavorites -> "Aún no tienes favoritos" to "Toca el corazón del reproductor o del menú de una canción"
    playlist.id == LibraryInsights.ADDED -> "Nada por aquí" to "Saldrán las últimas canciones que añadas al teléfono"
    playlist.isAutomatic -> "Aún no hay nada" to "Se llena sola según escuchas música"
    else -> "Esta playlist está vacía" to "Busca en tu biblioteca y elige qué añadir"
}

/** Carátula representativa (fondo, color de acento): la propia o la primera. */
private fun playlistCoverArt(customCover: ByteArray?, songs: List<Song>): ByteArray? =
    customCover ?: songs.firstOrNull { it.albumArt != null }?.albumArt

// ---------------------------------------------------------------------------
// Pestaña
// ---------------------------------------------------------------------------

/**
 * Pestaña Listas: arriba Favoritos y las que hace la app sola ([auto]);
 * debajo, las del usuario, con una primera celda para crear otra.
 */
@Composable
fun PlaylistsTab(
    playlists: List<Playlist>,
    auto: List<Playlist>,
    songsByPath: Map<String, Song>,
    covers: Map<String, ByteArray>,
    onCreate: () -> Unit,
    onOpen: (Playlist) -> Unit,
    modifier: Modifier = Modifier,
    bottomContentPadding: Dp = 8.dp,
) {
    val automatic = listOf(playlists.firstOrNull { it.isFavorites } ?: EMPTY_FAVORITES) + auto
    val own = playlists.filterNot { it.isFavorites }
    BoxWithConstraints(modifier.fillMaxSize()) {
        // 2 columnas en móvil, más en pantallas anchas.
        val columns = ((maxWidth - 32.dp) / 170.dp).toInt().coerceAtLeast(2)
        val cellSize = (maxWidth - 32.dp - 14.dp * (columns - 1)) / columns
        LazyVerticalGrid(
            columns = GridCells.Fixed(columns),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 12.dp + bottomContentPadding),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item(key = "auto", span = { GridItemSpan(maxLineSpan) }) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    for (row in automatic.chunked(columns.coerceAtMost(4))) {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            for (playlist in row) {
                                val songs = remember(playlist, System.identityHashCode(songsByPath)) { playlist.resolve(songsByPath) }
                                AutoPlaylistTile(playlist, songs, covers[playlist.id], Modifier.weight(1f)) { onOpen(playlist) }
                            }
                        }
                    }
                }
            }
            item(key = "h:own", span = { GridItemSpan(maxLineSpan) }) {
                SectionHeading("Tus playlists", Modifier.padding(top = 8.dp))
            }
            item(key = "create") { NewPlaylistTile(onCreate) }
            items(own, key = { it.id }) { playlist ->
                val songs = remember(playlist, System.identityHashCode(songsByPath)) { playlist.resolve(songsByPath) }
                PlaylistTile(
                    playlist = playlist,
                    songs = songs,
                    customCover = covers[playlist.id],
                    cellSize = cellSize,
                    onClick = { onOpen(playlist) },
                )
            }
            if (own.isEmpty()) {
                item(key = "empty", span = { GridItemSpan(maxLineSpan) }) {
                    Text(
                        "Crea una playlist y añade canciones desde ella\no desde el menú ··· de cualquier canción",
                        color = EighthTheme.TextSecondary,
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(top = 24.dp),
                    )
                }
            }
        }
    }
}

/** Favoritos y automáticas, en pequeño: dejan sitio a las del usuario. */
@Composable
private fun AutoPlaylistTile(
    playlist: Playlist,
    songs: List<Song>,
    customCover: ByteArray?,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Row(
        modifier
            .pressClickable(pressedScale = 0.96f, onClick = onClick)
            .clip(RoundedCornerShape(EighthTheme.RadiusM))
            .background(Color.White.copy(alpha = 0.06f)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(60.dp)) { PlaylistArtwork(customCover, songs, 60.dp, playlistIcon(playlist.id)) }
        Text(
            playlist.name,
            fontSize = 13.5.sp,
            lineHeight = 17.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = (-0.2).sp,
            color = EighthTheme.TextPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(horizontal = 10.dp),
        )
    }
}

@Composable
private fun NewPlaylistTile(onClick: () -> Unit) {
    val shape = RoundedCornerShape(EighthTheme.RadiusL)
    Column(Modifier.pressClickable(pressedScale = 0.96f, onClick = onClick)) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(shape)
                .background(Color.White.copy(alpha = 0.05f))
                .border(BorderStroke(0.8.dp, EighthTheme.GlassBorderStrong), shape),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier
                    .size(52.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.08f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.Add, null, tint = EighthTheme.TextPrimary, modifier = Modifier.size(28.dp))
            }
        }
        TileLabels("Nueva playlist", "Crear")
    }
}

@Composable
private fun PlaylistTile(
    playlist: Playlist,
    songs: List<Song>,
    customCover: ByteArray?,
    cellSize: Dp,
    onClick: () -> Unit,
) {
    Column(Modifier.pressClickable(pressedScale = 0.96f, onClick = onClick)) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(EighthTheme.RadiusL)),
        ) {
            PlaylistArtwork(customCover, songs, cellSize)
        }
        TileLabels(playlist.name, summaryOf(songs))
    }
}

@Composable
private fun TileLabels(title: String, subtitle: String) {
    Spacer(Modifier.height(8.dp))
    Text(
        title,
        fontSize = 14.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.2).sp,
        color = EighthTheme.TextPrimary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(horizontal = 2.dp),
    )
    Text(
        subtitle,
        fontSize = 12.sp,
        color = EighthTheme.TextTertiary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(horizontal = 2.dp),
    )
}

// ---------------------------------------------------------------------------
// Ficha de playlist
// ---------------------------------------------------------------------------

/**
 * Las acciones de editar son opcionales: null las oculta (listas automáticas).
 * Ficha de playlist con el mismo lenguaje que la del álbum: fondo y acento
 * de su portada, portada grande que se recoge en una barra al bajar,
 * acciones y filas planas. La portada se cambia tocándola (o desde ···).
 */
@Composable
fun PlaylistDetailsSheet(
    playlist: Playlist,
    songs: List<Song>,
    customCover: ByteArray?,
    currentSongPath: String?,
    onPlay: (Int) -> Unit,
    onPlayShuffled: () -> Unit,
    onAddToNext: (Song) -> Unit,
    onAddToEnd: (Song) -> Unit,
    onRemove: ((Song) -> Unit)?,
    onAddSongs: (() -> Unit)?,
    onChangeCover: (() -> Unit)?,
    onRemoveCover: (() -> Unit)?,
    onRename: (() -> Unit)?,
    onDelete: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    val aura = animatedAura()
    val coverArt = playlistCoverArt(customCover, songs)
    val coverColor = rememberCoverColor(coverArt) ?: aura
    val accent by animateColorAsState(EighthTheme.accent(coverColor), tween(300), label = "playlistAccent")
    val listState = rememberLazyListState()
    val collapse = rememberSheetCollapseState(listState)

    GlassBottomSheet(
        onDismiss = onDismiss,
        heightFraction = 1f,
        backdrop = { LibraryBackdrop(art = coverArt, aura = { coverColor }) },
    ) {
        Box(Modifier.weight(1f)) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .fadeUnderBar { collapse.barReveal },
            ) {
                item(key = SHEET_HEADER_KEY) {
                    PlaylistHeader(
                        progress = { collapse.headerProgress },
                        playlist = playlist,
                        songs = songs,
                        customCover = customCover,
                        coverColor = coverColor,
                        accent = accent,
                        onChangeCover = onChangeCover,
                    )
                }
                item(key = "actions") {
                    Row(Modifier.padding(top = 18.dp, bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        PillButton(
                            label = "Reproducir",
                            onClick = {
                                onDismiss()
                                onPlay(0)
                            },
                            modifier = Modifier.weight(1f),
                            icon = Icons.Rounded.PlayArrow,
                            primary = true,
                            enabled = songs.isNotEmpty(),
                        )
                        Spacer(Modifier.width(10.dp))
                        PillButton(
                            label = "Aleatorio",
                            onClick = {
                                onDismiss()
                                onPlayShuffled()
                            },
                            modifier = Modifier.weight(1f),
                            icon = Icons.Rounded.Shuffle,
                            enabled = songs.isNotEmpty(),
                        )
                        if (onAddSongs != null) {
                            Spacer(Modifier.width(10.dp))
                            GlassIconButton(
                                icon = Icons.Rounded.Add,
                                contentDescription = "Añadir canciones",
                                onClick = onAddSongs,
                                size = EighthTheme.IconButtonM,
                            )
                        }
                    }
                }
                if (songs.isEmpty()) {
                    item(key = "empty") {
                        val (title, hint) = emptyPlaylistText(playlist)
                        Column(
                            Modifier.fillMaxWidth().padding(top = 28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                title,
                                color = EighthTheme.TextPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                hint,
                                textAlign = TextAlign.Center,
                                color = EighthTheme.TextSecondary,
                                fontSize = 13.sp,
                            )
                            if (onAddSongs != null) {
                                Spacer(Modifier.height(14.dp))
                                PillButton(
                                    label = "Añadir canciones",
                                    onClick = onAddSongs,
                                    icon = Icons.Rounded.Add,
                                    primary = true,
                                    color = accent,
                                )
                            }
                        }
                    }
                }
                items(
                    count = songs.size,
                    key = { index -> songs[index].path },
                ) { index ->
                    val song = songs[index]
                    PlaylistTrackRow(
                        song = song,
                        isCurrent = currentSongPath != null && currentSongPath == song.playUri,
                        accent = accent,
                        onTap = {
                            onDismiss()
                            onPlay(index)
                        },
                        onAddToNext = { onAddToNext(song) },
                        onAddToEnd = { onAddToEnd(song) },
                        onRemove = onRemove?.let { remove -> { remove(song) } },
                    )
                }
                item(key = "bottom") {
                    Spacer(Modifier.navigationBarsPadding().height(16.dp))
                }
            }
            CollapsedSheetBar(
                reveal = collapse.barReveal,
                title = playlist.name,
                coverArt = coverArt,
                fallbackIcon = playlistIcon(playlist.id),
                endPadding = if (onChangeCover != null) EighthTheme.IconButtonM + 8.dp else 0.dp,
            )
            // ··· arriba a la derecha, siempre a mano (también con la barra).
            if (onChangeCover != null && onRemoveCover != null) Box(Modifier.align(Alignment.TopEnd).padding(top = 4.dp)) {
                PlaylistMenu(
                    playlist = playlist,
                    songs = songs,
                    customCover = customCover,
                    onChangeCover = onChangeCover,
                    onRemoveCover = onRemoveCover,
                    onRename = onRename,
                    onDelete = onDelete,
                )
            }
        }
    }
}

@Composable
private fun PlaylistHeader(
    progress: () -> Float,
    playlist: Playlist,
    songs: List<Song>,
    customCover: ByteArray?,
    coverColor: Color,
    accent: Color,
    onChangeCover: (() -> Unit)?,
) {
    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        val coverSize = (maxWidth * 0.62f).coerceAtMost(260.dp)
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
            Spacer(Modifier.height(4.dp))
            Box(
                if (onChangeCover != null) {
                    Modifier.pressClickable(pressedScale = 0.97f, onClickLabel = "Cambiar portada", onClick = onChangeCover)
                } else {
                    Modifier
                },
            ) {
                SheetHeroFrame(progress = progress, color = coverColor, size = coverSize) {
                    PlaylistArtwork(customCover, songs, coverSize, playlistIcon(playlist.id))
                    // Pista de que la portada se puede cambiar.
                    if (onChangeCover != null) Box(
                        Modifier
                            .align(Alignment.BottomEnd)
                            .padding(10.dp)
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.45f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Rounded.Edit, null, tint = Color.White, modifier = Modifier.size(17.dp))
                    }
                }
            }
            Spacer(Modifier.height(20.dp))
            Text(
                playlist.name,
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
            Text(if (playlist.isAutomatic) "Lista automática" else "Playlist", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = accent)
            Spacer(Modifier.height(2.dp))
            Text(summaryOf(songs), fontSize = 12.sp, color = EighthTheme.TextTertiary)
        }
    }
}

@Composable
private fun PlaylistMenu(
    playlist: Playlist,
    songs: List<Song>,
    customCover: ByteArray?,
    onChangeCover: () -> Unit,
    onRemoveCover: () -> Unit,
    onRename: (() -> Unit)?,
    onDelete: (() -> Unit)?,
) {
    var open by remember { mutableStateOf(false) }
    GlassIconButton(
        icon = Icons.Rounded.MoreHoriz,
        contentDescription = "Opciones de la playlist",
        onClick = { open = true },
        size = EighthTheme.IconButtonM,
        active = open,
    )
    if (!open) return
    fun run(action: () -> Unit) {
        open = false
        action()
    }
    ActionSheet(onDismiss = { open = false }) {
        ActionSheetHeader(
            title = playlist.name,
            subtitle = summaryOf(songs),
            art = {
                Box(Modifier.size(52.dp).clip(RoundedCornerShape(EighthTheme.RadiusM))) {
                    PlaylistArtwork(customCover, songs, 52.dp)
                }
            },
        )
        ActionGroup {
            ActionRow(Icons.Rounded.Image, "Cambiar portada", { run(onChangeCover) }, subtitle = "Elige una imagen de tu galería")
            if (customCover != null) {
                ActionDivider()
                ActionRow(Icons.Rounded.HideImage, "Quitar portada", { run(onRemoveCover) }, subtitle = "Volver al mosaico de carátulas")
            }
            if (onRename != null) {
                ActionDivider()
                ActionRow(Icons.Rounded.Edit, "Renombrar", { run(onRename) })
            }
        }
        if (onDelete != null) {
            ActionGroup {
                ActionRow(Icons.Rounded.DeleteOutline, "Eliminar playlist", { run(onDelete) }, destructive = true)
            }
        }
    }
}

/** Fila plana de canción, como las pistas del álbum pero con carátula (la lista mezcla álbumes). */
@Composable
private fun PlaylistTrackRow(
    song: Song,
    isCurrent: Boolean,
    accent: Color,
    onTap: () -> Unit,
    onAddToNext: () -> Unit,
    onAddToEnd: () -> Unit,
    onRemove: (() -> Unit)?,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(EighthTheme.RadiusM))
            .background(if (isCurrent) accent.copy(alpha = 0.12f) else Color.Transparent)
            .clickable(onClick = onTap)
            .heightIn(min = 56.dp)
            .padding(start = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SongArtThumb(song, isCurrent = isCurrent, size = 44.dp, radius = EighthTheme.RadiusS)
        Spacer(Modifier.width(12.dp))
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
            Text(
                song.artist ?: song.album ?: AppStrings.UNKNOWN,
                fontSize = 12.sp,
                color = EighthTheme.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        song.durationMs?.takeIf { it > 0 }?.let { d ->
            Spacer(Modifier.width(8.dp))
            Text(fmtMs(d), fontSize = 13.sp, color = EighthTheme.TextTertiary, maxLines = 1)
        }
        SongMenuButton(
            song = song,
            onAddToNext = onAddToNext,
            onAddToEnd = onAddToEnd,
            onRemoveFromPlaylist = onRemove,
        )
    }
}

// ---------------------------------------------------------------------------
// Añadir canciones desde la playlist
// ---------------------------------------------------------------------------

/**
 * Buscador de la biblioteca para añadir canciones a una playlist: se marcan
 * varias y se añaden de una vez, en el orden en que se marcaron. Las que
 * ya están en la lista salen marcadas y no se pueden tocar.
 */
@Composable
fun AddSongsSheet(
    playlistName: String,
    library: List<Song>,
    alreadyIn: Set<String>,
    onAdd: (List<Song>) -> Unit,
    onDismiss: () -> Unit,
) {
    val accent = EighthTheme.accent(animatedAura())
    var query by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf<Set<String>>(emptySet()) }
    // Texto normalizado una vez por canción: filtrar al teclear es barato.
    val haystack = remember(System.identityHashCode(library)) {
        library.map { normSearch(listOfNotNull(it.displayTitle, it.artist, it.album).joinToString(" ")) }
    }
    val visible = remember(haystack, query) {
        val terms = normSearch(query).split(' ').filter { it.isNotEmpty() }
        if (terms.isEmpty()) library
        else library.filterIndexed { i, _ -> terms.all { it in haystack[i] } }
    }
    val focusManager = LocalFocusManager.current

    GlassBottomSheet(onDismiss = onDismiss, heightFraction = 1f) {
        Text(
            "Añadir canciones",
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.5).sp,
            color = EighthTheme.TextPrimary,
        )
        Text(
            "a $playlistName",
            fontSize = 13.sp,
            color = EighthTheme.TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(12.dp))
        Row(
            Modifier
                .fillMaxWidth()
                .glass()
                .padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.Search, null, tint = EighthTheme.TextSecondary, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
            BasicTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                textStyle = TextStyle(fontSize = 15.sp, color = EighthTheme.TextPrimary),
                cursorBrush = SolidColor(accent),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
                decorationBox = { inner ->
                    Box(contentAlignment = Alignment.CenterStart, modifier = Modifier.padding(vertical = 10.dp)) {
                        if (query.isEmpty()) {
                            Text("Canciones, artistas o álbumes", fontSize = 15.sp, color = EighthTheme.TextTertiary, maxLines = 1)
                        }
                        inner()
                    }
                },
                modifier = Modifier.weight(1f),
            )
            if (query.isNotEmpty()) {
                Box(
                    Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .clickable { query = "" },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.Close, "Limpiar", tint = EighthTheme.TextSecondary, modifier = Modifier.size(18.dp))
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        if (visible.isEmpty()) {
            Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                Text(
                    if (library.isEmpty()) "Tu biblioteca está vacía" else "Sin resultados",
                    color = EighthTheme.TextSecondary,
                    fontSize = 14.sp,
                )
            }
        } else {
            LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
                items(visible, key = { it.path }) { song ->
                    val inPlaylist = song.path in alreadyIn
                    val isSelected = song.path in selected
                    PickSongRow(
                        song = song,
                        inPlaylist = inPlaylist,
                        selected = isSelected,
                        accent = accent,
                        onToggle = {
                            selected = if (isSelected) selected - song.path else selected + song.path
                        },
                    )
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        val count = selected.size
        PillButton(
            label = when (count) {
                0 -> "Elige canciones"
                1 -> "Añadir 1 canción"
                else -> "Añadir $count canciones"
            },
            onClick = {
                val byPath = library.associateBy { it.path }
                onAdd(selected.mapNotNull { byPath[it] })
                onDismiss()
            },
            modifier = Modifier.fillMaxWidth(),
            icon = Icons.Rounded.Add,
            primary = true,
            enabled = count > 0,
        )
        Spacer(Modifier.navigationBarsPadding().imePadding().height(10.dp))
    }
}

@Composable
private fun PickSongRow(
    song: Song,
    inPlaylist: Boolean,
    selected: Boolean,
    accent: Color,
    onToggle: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(EighthTheme.RadiusM))
            .background(if (selected) accent.copy(alpha = 0.10f) else Color.Transparent)
            .clickable(enabled = !inPlaylist, onClick = onToggle)
            .graphicsLayer { alpha = if (inPlaylist) 0.45f else 1f }
            .heightIn(min = 56.dp)
            .padding(start = 4.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SongArtThumb(song, isCurrent = false, size = 44.dp, radius = EighthTheme.RadiusS)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                song.displayTitle,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = (-0.2).sp,
                color = EighthTheme.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                if (inPlaylist) "Ya en la playlist" else song.artist ?: song.album ?: AppStrings.UNKNOWN,
                fontSize = 12.sp,
                color = EighthTheme.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        val checked = selected || inPlaylist
        Box(
            Modifier
                .size(24.dp)
                .clip(CircleShape)
                .background(if (checked) accent else Color.Transparent)
                .border(BorderStroke(1.5.dp, if (checked) accent else EighthTheme.TextTertiary), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (checked) Icon(Icons.Rounded.Check, null, tint = EighthTheme.OnSolid, modifier = Modifier.size(16.dp))
        }
    }
}

// ---------------------------------------------------------------------------
// Diálogos
// ---------------------------------------------------------------------------

/** Tarjeta de cristal centrada con scrim: tocar fuera cierra. */
@Composable
internal fun GlassDialog(onDismiss: () -> Unit, content: @Composable () -> Unit) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.32f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) { onDismiss() }
                .imePadding(),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                Modifier
                    .padding(horizontal = 28.dp)
                    // En tablet, tarjeta de diálogo y no una franja de lado a lado.
                    .widthIn(max = 520.dp)
                    .fillMaxWidth()
                    .glassPopup()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { /* consume el toque dentro de la tarjeta */ }
                    .padding(vertical = 8.dp),
            ) { content() }
        }
    }
}

@Composable
internal fun DialogTitle(text: String) {
    Text(
        text,
        fontSize = 19.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.4).sp,
        color = EighthTheme.TextPrimary,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 6.dp),
    )
}

/** Explicación bajo el título de un diálogo. */
@Composable
internal fun DialogMessage(text: String) {
    Text(
        text,
        fontSize = 14.sp,
        lineHeight = 19.sp,
        color = EighthTheme.TextSecondary,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 10.dp),
    )
}

@Composable
internal fun DialogButtons(
    confirmLabel: String,
    confirmEnabled: Boolean,
    confirmColor: Color? = null,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    dismissLabel: String = "Cancelar",
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        PillButton(dismissLabel, onDismiss, Modifier.weight(1f))
        PillButton(
            label = confirmLabel,
            onClick = onConfirm,
            modifier = Modifier.weight(1f),
            primary = true,
            enabled = confirmEnabled,
            color = confirmColor,
        )
    }
}

/** Pide un nombre (crear o renombrar). */
@Composable
fun PlaylistNameDialog(
    title: String,
    initialName: String,
    confirmLabel: String,
    message: String? = null,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val aura = animatedAura()
    var value by remember {
        mutableStateOf(TextFieldValue(initialName, selection = TextRange(0, initialName.length)))
    }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) {
        // La ventana del diálogo tarda un frame en tener foco: sin la espera
        // el campo se enfocaba pero el teclado no salía.
        delay(120)
        focus.requestFocus()
        keyboard?.show()
    }
    val canConfirm = value.text.isNotBlank()
    fun confirm() {
        if (!canConfirm) return
        onConfirm(value.text.trim())
        onDismiss()
    }
    GlassDialog(onDismiss) {
        DialogTitle(title)
        if (message != null) DialogMessage(message)
        BasicTextField(
            value = value,
            onValueChange = { value = it },
            singleLine = true,
            textStyle = TextStyle(color = EighthTheme.TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Medium),
            cursorBrush = SolidColor(aura),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { confirm() }),
            modifier = Modifier
                .padding(horizontal = 16.dp, vertical = 4.dp)
                .fillMaxWidth()
                .focusRequester(focus),
            decorationBox = { inner ->
                Box(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .clip(RoundedCornerShape(EighthTheme.RadiusM))
                        .background(Color.White.copy(alpha = 0.07f))
                        .border(BorderStroke(1.dp, EighthTheme.accent(aura).copy(alpha = 0.55f)), RoundedCornerShape(EighthTheme.RadiusM))
                        .padding(horizontal = 16.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (value.text.isEmpty()) {
                        Text("Nombre de la playlist", color = EighthTheme.TextTertiary, fontSize = 16.sp)
                    }
                    inner()
                }
            },
        )
        DialogButtons(
            confirmLabel = confirmLabel,
            confirmEnabled = canConfirm,
            onConfirm = ::confirm,
            onDismiss = onDismiss,
        )
    }
}

@Composable
fun DeletePlaylistDialog(name: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    GlassDialog(onDismiss) {
        DialogTitle("¿Eliminar «$name»?")
        DialogMessage("Se borrará la playlist. Las canciones seguirán en tu biblioteca.")
        DialogButtons(
            confirmLabel = "Eliminar",
            confirmEnabled = true,
            confirmColor = Color(0xFFE5484D),
            onConfirm = {
                onConfirm()
                onDismiss()
            },
            onDismiss = onDismiss,
        )
    }
}

/**
 * Hoja para elegir la playlist destino de [count] canciones, con la portada
 * de cada una. "Nueva playlist" pide el nombre y crea la lista ya con las
 * canciones.
 */
@Composable
fun AddToPlaylistSheet(
    playlists: List<Playlist>,
    count: Int,
    songsByPath: Map<String, Song>,
    covers: Map<String, ByteArray>,
    onPick: (Playlist) -> Unit,
    onCreate: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var creating by remember { mutableStateOf(playlists.isEmpty()) }
    if (creating) {
        PlaylistNameDialog(
            title = "Nueva playlist",
            message = if (count == 1) "Se creará con esta canción." else "Se creará con estas $count canciones.",
            initialName = "",
            confirmLabel = "Crear",
            onConfirm = onCreate,
            onDismiss = onDismiss,
        )
        return
    }
    ActionSheet(onDismiss) {
        ActionSheetHeader(
            title = "Añadir a playlist",
            subtitle = if (count == 1) "1 canción" else "$count canciones",
        )
        ActionGroup {
            PlaylistPickRow(
                title = "Nueva playlist",
                subtitle = null,
                onClick = { creating = true },
            ) {
                Box(
                    Modifier.fillMaxSize().background(Color.White.copy(alpha = 0.08f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.Add, null, tint = EighthTheme.TextPrimary, modifier = Modifier.size(24.dp))
                }
            }
        }
        ActionGroup {
            LazyColumn(Modifier.heightIn(max = 360.dp)) {
                items(playlists, key = { it.id }) { playlist ->
                    val songs = remember(playlist, System.identityHashCode(songsByPath)) { playlist.resolve(songsByPath) }
                    if (playlist != playlists.first()) ActionDivider()
                    PlaylistPickRow(
                        title = playlist.name,
                        subtitle = summaryOf(songs),
                        onClick = {
                            onPick(playlist)
                            onDismiss()
                        },
                    ) {
                        PlaylistArtwork(covers[playlist.id], songs, 48.dp, playlistIcon(playlist.id))
                    }
                }
            }
        }
    }
}

@Composable
private fun PlaylistPickRow(
    title: String,
    subtitle: String?,
    onClick: () -> Unit,
    art: @Composable () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(48.dp).clip(RoundedCornerShape(EighthTheme.RadiusS))) { art() }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                title,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = (-0.2).sp,
                color = EighthTheme.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle != null) {
                Text(subtitle, fontSize = 12.sp, color = EighthTheme.TextTertiary, maxLines = 1)
            }
        }
    }
}
