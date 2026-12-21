package com.xly.u_8th.ui.screens.tablet

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.HideImage
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Shuffle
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
import androidx.compose.ui.unit.sp
import com.xly.u_8th.data.AlbumGrouper
import com.xly.u_8th.data.Artists
import com.xly.u_8th.util.AppStrings
import com.xly.u_8th.domain.LibraryInsights
import com.xly.u_8th.domain.ListeningStats
import com.xly.u_8th.domain.Playlist
import com.xly.u_8th.ui.ArtistHit
import com.xly.u_8th.ui.components.ArtistsTab
import com.xly.u_8th.ui.components.HomeTab
import com.xly.u_8th.ui.components.emptyPlaylistText
import com.xly.u_8th.ui.components.isAutomatic
import com.xly.u_8th.ui.components.isFavorites
import com.xly.u_8th.domain.Song
import com.xly.u_8th.ui.LibrarySearch
import com.xly.u_8th.ui.SearchResults
import com.xly.u_8th.ui.components.DeleteTarget
import com.xly.u_8th.ui.components.EditTarget
import com.xly.u_8th.ui.components.LocalEditSongs
import com.xly.u_8th.ui.components.GlassDropdownMenu
import com.xly.u_8th.ui.components.LocalDeleteSongs
import com.xly.u_8th.ui.components.GlassIconButton
import com.xly.u_8th.ui.components.GlassMenuItem
import com.xly.u_8th.ui.components.PillButton
import com.xly.u_8th.ui.components.resolve
import com.xly.u_8th.ui.screens.lyrics.LyricsView
import com.xly.u_8th.ui.theme.EighthTheme

/** Lo que las vistas leen de la biblioteca, ya derivado en MainScreen. */
internal class TabletLibrary(
    val grouped: Map<String, List<Song>>,
    /** Álbumes del grid, en su orden, sin singles ni sin etiqueta. */
    val albumKeys: List<String>,
    val playlists: List<Playlist>,
    val playlistCovers: Map<String, ByteArray>,
    val songsByPath: Map<String, Song>,
    val currentSongUri: String?,
    val playingAlbumKey: String?,
    val gridColumns: Int?,
    val insights: LibraryInsights,
    val monthStats: ListeningStats,
    val artists: List<ArtistHit>,
) {
    /** Clave de álbum (la del grid) de cada canción, para los enlaces. */
    val albumKeyByPath: Map<String, String> by lazy {
        HashMap<String, String>(songsByPath.size * 2).apply {
            for ((key, songs) in grouped) for (song in songs) put(song.path, key)
        }
    }

    /** Singles y canciones sin álbum: la vista Canciones. */
    val looseSongs: List<Song> by lazy { AlbumGrouper.looseSongs(grouped) }

    fun coverOf(key: String): ByteArray? = grouped[key]?.firstOrNull { it.albumArt != null }?.albumArt
    fun isCurrent(song: Song) = currentSongUri != null && currentSongUri == song.playUri
}

/** Acciones de las vistas; MainScreen las conecta con el ViewModel y sus diálogos. */
internal interface TabletActions {
    fun play(label: String, songs: List<Song>, index: Int = 0)
    fun shuffle(label: String, songs: List<Song>)
    fun shuffleAll()
    fun addNext(song: Song)
    fun addEnd(song: Song)
    fun addToPlaylist(songs: List<Song>)
    fun removeFromPlaylist(playlist: Playlist, song: Song)
    fun addSongsTo(playlist: Playlist)
    fun changeCover(playlist: Playlist)
    fun removeCover(playlist: Playlist)
    fun rename(playlist: Playlist)
    fun delete(playlist: Playlist)
}

private fun cells(columns: Int?) = if (columns != null) GridCells.Fixed(columns) else GridCells.Adaptive(150.dp)

private fun LazyGridScope.full(key: Any, content: @Composable () -> Unit) =
    item(key = key, span = { GridItemSpan(maxLineSpan) }) { content() }

/** Rejilla + filas a lo ancho en un único scroll, con el relleno de `#view`. */
@Composable
private fun ViewGrid(columns: Int?, content: LazyGridScope.(wide: Boolean) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 760.dp
        LazyVerticalGrid(
            columns = cells(columns),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = ViewPadding, end = ViewPadding, top = 26.dp, bottom = ContentBottomInset),
            horizontalArrangement = Arrangement.spacedBy(18.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) { content(wide) }
    }
}

private fun LazyGridScope.albumCells(
    keys: List<String>,
    lib: TabletLibrary,
    nav: TabletNav,
    actions: TabletActions,
) {
    items(keys.size, key = { "al:" + keys[it] }) { i ->
        val key = keys[i]
        val songs = lib.grouped[key].orEmpty()
        Box(Modifier.padding(bottom = 20.dp)) {
            AlbumCell(
                title = key,
                artist = remember(songs) { Artists.albumArtistFor(songs) },
                art = lib.coverOf(key),
                playing = key == lib.playingAlbumKey,
                onOpen = { nav.go(TabletRoute.Album(key)) },
                onPlay = { actions.play(key, songs) },
                onArtist = { nav.go(TabletRoute.Artist(it)) },
            )
        }
    }
}

private fun LazyGridScope.trackRows(
    keyPrefix: String,
    songs: List<Song>,
    label: String,
    lib: TabletLibrary,
    nav: TabletNav,
    actions: TabletActions,
    wide: Boolean,
    albumKind: Boolean = false,
    albumArtist: String? = null,
    playlist: Playlist? = null,
) {
    items(songs.size, key = { "$keyPrefix:${songs[it].path}" }, span = { GridItemSpan(maxLineSpan) }) { i ->
        val song = songs[i]
        val albumKey = lib.albumKeyByPath[song.path]
        TrackRow(
            song = song,
            number = if (albumKind) song.trackNumber?.takeIf { it > 0 } ?: (i + 1) else i + 1,
            albumKind = albumKind,
            wide = wide,
            isCurrent = lib.isCurrent(song),
            albumArtist = albumArtist,
            onPlay = { actions.play(label, songs, i) },
            onArtist = { nav.go(TabletRoute.Artist(it)) },
            onAlbum = albumKey?.let { k -> { nav.go(TabletRoute.Album(k)) } },
            onAddToNext = { actions.addNext(song) },
            onAddToEnd = { actions.addEnd(song) },
            onAddToPlaylist = { actions.addToPlaylist(listOf(song)) },
            onRemoveFromPlaylist = playlist?.let { p -> { actions.removeFromPlaylist(p, song) } },
        )
    }
}

@Composable
internal fun HomeView(lib: TabletLibrary, nav: TabletNav, actions: TabletActions, onStats: () -> Unit) {
    HomeTab(
        insights = lib.insights,
        monthStats = lib.monthStats,
        grouped = lib.grouped,
        songsByPath = lib.songsByPath,
        playingAlbumKey = lib.playingAlbumKey,
        currentSongUri = lib.currentSongUri,
        onOpenAlbum = { key, _ -> nav.go(TabletRoute.Album(key)) },
        onPlaySongs = { label, songs, index -> actions.play(label, songs, index) },
        onOpenStats = onStats,
        sidePadding = ViewPadding,
        topPadding = 26.dp,
        bottomContentPadding = ContentBottomInset,
    )
}

@Composable
internal fun ArtistsView(lib: TabletLibrary, nav: TabletNav) {
    ArtistsTab(
        artists = lib.artists,
        coverOf = { key -> key?.let { lib.coverOf(it) } },
        onOpen = { nav.go(TabletRoute.Artist(it.name)) },
        sidePadding = ViewPadding,
        topPadding = 26.dp,
        bottomContentPadding = ContentBottomInset,
        header = { ViewHead("Artistas", countLabel(lib.artists.size, "artista", "artistas")) },
    )
}

@Composable
internal fun AlbumsView(lib: TabletLibrary, nav: TabletNav, actions: TabletActions) {
    ViewGrid(lib.gridColumns) {
        full("head") {
            ViewHead("Álbumes", countLabel(lib.albumKeys.size, "álbum", "álbumes")) {
                PillButton("Aleatorio todo", { actions.shuffleAll() }, icon = Icons.Rounded.Shuffle, primary = true)
            }
        }
        albumCells(lib.albumKeys, lib, nav, actions)
    }
}

@Composable
internal fun SongsView(lib: TabletLibrary, nav: TabletNav, actions: TabletActions) {
    val songs = lib.looseSongs
    if (songs.isEmpty()) {
        EmptyView("No hay canciones sueltas", "Aquí salen los singles y las canciones sin álbum. Las de tus álbumes están en Álbumes.")
        return
    }
    ViewGrid(lib.gridColumns) {
        full("head") {
            ViewHead("Canciones", countLabel(songs.size, "canción", "canciones")) {
                PlayButtons(true, { actions.play(SONGS_LABEL, songs) }, { actions.shuffle(SONGS_LABEL, songs) })
            }
        }
        // Una carátula por canción, como los álbumes. Un single abre la
        // página de su álbum; una sin etiqueta no tiene página: suena.
        items(songs.size, key = { "so:" + songs[it].path }) { i ->
            val song = songs[i]
            val key = lib.albumKeyByPath[song.path]
            val play = { actions.play(SONGS_LABEL, songs, i) }
            Box(Modifier.padding(bottom = 20.dp)) {
                AlbumCell(
                    title = song.displayTitle,
                    artist = Artists.primaryArtist(song.artist),
                    art = song.albumArt ?: key?.let { lib.coverOf(it) },
                    playing = lib.isCurrent(song),
                    onOpen = if (key != null && key != AppStrings.UNKNOWN) ({ nav.go(TabletRoute.Album(key)) }) else play,
                    onPlay = play,
                    onArtist = { nav.go(TabletRoute.Artist(it)) },
                )
            }
        }
    }
}

/** Etiqueta de la cola al reproducir desde la vista Canciones. */
private const val SONGS_LABEL = "Canciones"

@Composable
internal fun AlbumView(key: String, lib: TabletLibrary, nav: TabletNav, actions: TabletActions) {
    val songs = lib.grouped[key]
    if (songs == null) {
        EmptyView("Álbum no encontrado")
        return
    }
    val artist = remember(songs) { Artists.albumArtistFor(songs) }
    ViewGrid(lib.gridColumns) { wide ->
        full("back") { BackLink { nav.back() } }
        full("hero") {
            Hero(
                kind = "Álbum",
                title = key,
                art = lib.coverOf(key),
                subtitle = {
                    Row {
                        if (artist != null) {
                            Text(
                                artist,
                                color = EighthTheme.TextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.clickable { nav.go(TabletRoute.Artist(artist)) },
                            )
                            Text(" · ", color = EighthTheme.TextSecondary, fontSize = 14.sp)
                        }
                        Text(totalLabel(songs), color = EighthTheme.TextSecondary, fontSize = 14.sp)
                    }
                },
                actions = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        PlayButtons(songs.isNotEmpty(), { actions.play(key, songs) }, { actions.shuffle(key, songs) })
                        AlbumMenu(key, songs)
                    }
                },
            )
        }
        trackRows("t", songs, key, lib, nav, actions, wide, albumKind = true, albumArtist = artist)
    }
}

@Composable
internal fun ArtistView(name: String, lib: TabletLibrary, nav: TabletNav, actions: TabletActions) {
    val display = remember(name) { Artists.displayName(name) }
    val albums = remember(name, lib.grouped) { Artists.albumsOf(name, lib.grouped) }
    val loose = remember(name, lib.grouped) { Artists.looseSongsOf(name, lib.grouped) }
    if (albums.isEmpty() && loose.isEmpty()) {
        EmptyView("Artista no encontrado")
        return
    }
    val all = remember(albums, loose) { albums.flatMap { it.second } + loose }
    val art = albums.firstNotNullOfOrNull { (k, _) -> lib.coverOf(k) } ?: loose.firstOrNull { it.albumArt != null }?.albumArt
    ViewGrid(lib.gridColumns) { wide ->
        full("back") { BackLink { nav.back() } }
        full("hero") {
            Hero(
                kind = "Artista",
                title = display,
                art = art,
                round = true,
                subtitle = {
                    Text(
                        LibrarySearch.artistCountLabel(albums.size, loose.size),
                        color = EighthTheme.TextSecondary,
                        fontSize = 14.sp,
                    )
                },
                actions = {
                    PlayButtons(all.isNotEmpty(), { actions.play(display, all) }, { actions.shuffle(display, all) })
                },
            )
        }
        if (albums.isNotEmpty()) {
            full("h:albums") { SectionTitle("Álbumes") }
            albumCells(albums.map { it.first }, lib, nav, actions)
        }
        if (loose.isNotEmpty()) {
            full("h:loose") { SectionTitle(if (albums.isNotEmpty()) "Otras canciones" else "Canciones") }
            trackRows("l", loose, display, lib, nav, actions, wide)
        }
    }
}

@Composable
internal fun PlaylistView(id: String, lib: TabletLibrary, nav: TabletNav, actions: TabletActions) {
    val playlist = (lib.playlists + lib.insights.autoPlaylists).firstOrNull { it.id == id }
    if (playlist == null) {
        EmptyView("Playlist no encontrada")
        return
    }
    val songs = remember(playlist, System.identityHashCode(lib.songsByPath)) { playlist.resolve(lib.songsByPath) }
    val cover = lib.playlistCovers[playlist.id] ?: songs.firstOrNull { it.albumArt != null }?.albumArt
    ViewGrid(lib.gridColumns) { wide ->
        full("hero") {
            Hero(
                kind = if (playlist.isAutomatic) "Lista automática" else "Playlist",
                title = playlist.name,
                art = cover,
                subtitle = { Text(totalLabel(songs), color = EighthTheme.TextSecondary, fontSize = 14.sp) },
                actions = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        PlayButtons(
                            songs.isNotEmpty(),
                            { actions.play(playlist.name, songs) },
                            { actions.shuffle(playlist.name, songs) },
                        )
                        if (!playlist.isAutomatic) {
                            Spacer(Modifier.width(8.dp))
                            PlaylistMenu(playlist, hasCustomCover = lib.playlistCovers.containsKey(playlist.id), actions)
                        }
                    }
                },
            )
        }
        if (songs.isEmpty()) {
            full("empty") {
                val (title, hint) = emptyPlaylistText(playlist)
                Column(Modifier.fillMaxWidth().padding(vertical = 48.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(title, color = EighthTheme.TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        hint,
                        color = EighthTheme.TextSecondary,
                        fontSize = 14.sp,
                        modifier = Modifier.padding(top = 6.dp, bottom = 18.dp),
                    )
                    if (!playlist.isAutomatic) {
                        PillButton("Añadir canciones", { actions.addSongsTo(playlist) }, icon = Icons.AutoMirrored.Rounded.PlaylistAdd)
                    }
                }
            }
        } else {
            trackRows("p", songs, playlist.name, lib, nav, actions, wide, playlist = playlist.takeIf { !it.isAutomatic })
        }
    }
}

/** "⋯" del álbum: editar sus etiquetas o borrarlo del teléfono. */
@Composable
private fun AlbumMenu(key: String, songs: List<Song>) {
    val edit = LocalEditSongs.current
    val delete = LocalDeleteSongs.current
    if (edit == null && delete == null) return
    var open by remember { mutableStateOf(false) }
    Spacer(Modifier.width(8.dp))
    Box {
        GlassIconButton(Icons.Rounded.MoreHoriz, "Opciones del álbum", { open = true }, size = 38.dp, active = open)
        GlassDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            if (edit != null) {
                GlassMenuItem("Editar álbum", Icons.Rounded.Edit, {
                    open = false
                    edit(EditTarget(songs, key, isAlbum = true))
                })
            }
            if (delete != null) {
                GlassMenuItem("Borrar del teléfono", Icons.Rounded.DeleteOutline, {
                    open = false
                    delete(DeleteTarget(songs, key, isAlbum = true))
                }, destructive = true)
            }
        }
    }
}

@Composable
private fun PlaylistMenu(playlist: Playlist, hasCustomCover: Boolean, actions: TabletActions) {
    var open by remember { mutableStateOf(false) }
    Box {
        GlassIconButton(Icons.Rounded.MoreHoriz, "Opciones de la playlist", { open = true }, size = 38.dp, active = open)
        GlassDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            fun run(action: () -> Unit) {
                open = false
                action()
            }
            GlassMenuItem("Añadir canciones", Icons.AutoMirrored.Rounded.PlaylistAdd, { run { actions.addSongsTo(playlist) } })
            GlassMenuItem("Cambiar portada", Icons.Rounded.Image, { run { actions.changeCover(playlist) } })
            if (hasCustomCover) {
                GlassMenuItem("Quitar portada", Icons.Rounded.HideImage, { run { actions.removeCover(playlist) } })
            }
            if (!playlist.isFavorites) {
                GlassMenuItem("Renombrar", Icons.Rounded.Edit, { run { actions.rename(playlist) } })
                GlassMenuItem("Borrar playlist", Icons.Rounded.DeleteOutline, { run { actions.delete(playlist) } }, destructive = true)
            }
        }
    }
}

@Composable
internal fun SearchView(query: String, results: SearchResults, lib: TabletLibrary, nav: TabletNav, actions: TabletActions) {
    ViewGrid(lib.gridColumns) { wide ->
        full("head") { ViewHead(if (query.isBlank()) "Buscar" else "«${query.trim()}»", null) }
        if (query.isBlank()) return@ViewGrid
        if (results.isEmpty) {
            full("none") { EmptyView("Sin resultados", "Prueba con otro título, artista o álbum.") }
            return@ViewGrid
        }
        if (results.artists.isNotEmpty()) {
            full("h:artists") { SectionTitle("Artistas") }
            items(results.artists.size, key = { "ar:" + results.artists[it].key }, span = { GridItemSpan(maxLineSpan) }) { i ->
                val hit = results.artists[i]
                ArtistRow(
                    name = hit.name,
                    counts = LibrarySearch.artistCountLabel(hit.albumCount, hit.looseSongCount),
                    art = hit.coverAlbumKey?.let { lib.coverOf(it) },
                    onClick = { nav.go(TabletRoute.Artist(hit.name)) },
                )
            }
        }
        if (results.songs.isNotEmpty()) {
            full("h:songs") { SectionTitle("Canciones") }
            // Como en la web: tocar una canción suena su álbum desde ella.
            items(results.songs.size, key = { "s:" + results.songs[it].second.path }, span = { GridItemSpan(maxLineSpan) }) { i ->
                val (albumKey, song) = results.songs[i]
                SearchTrack(song, i + 1, albumKey, null, wide, lib, nav, actions)
            }
        }
        if (results.lyrics.isNotEmpty()) {
            full("h:lyrics") { SectionTitle("En letras") }
            items(results.lyrics.size, key = { "ly:" + results.lyrics[it].song.path }, span = { GridItemSpan(maxLineSpan) }) { i ->
                val hit = results.lyrics[i]
                SearchTrack(hit.song, i + 1, hit.albumKey, hit.line, wide, lib, nav, actions)
            }
        }
    }
}

@Composable
private fun SearchTrack(
    song: Song,
    number: Int,
    albumKey: String,
    line: String?,
    wide: Boolean,
    lib: TabletLibrary,
    nav: TabletNav,
    actions: TabletActions,
) {
    TrackRow(
        song = song,
        number = number,
        albumKind = false,
        wide = wide,
        isCurrent = lib.isCurrent(song),
        albumArtist = null,
        line = line,
        onPlay = {
            val album = lib.grouped[albumKey].orEmpty()
            val idx = album.indexOf(song)
            if (idx >= 0) actions.play(albumKey, album, idx) else actions.play(song.displayTitle, listOf(song))
        },
        onArtist = { nav.go(TabletRoute.Artist(it)) },
        onAlbum = { nav.go(TabletRoute.Album(albumKey)) },
        onAddToNext = { actions.addNext(song) },
        onAddToEnd = { actions.addEnd(song) },
        onAddToPlaylist = { actions.addToPlaylist(listOf(song)) },
    )
}

@Composable
private fun ArtistRow(name: String, counts: String, art: ByteArray?, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 4.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Cover(art, "", 44.dp, Modifier.size(44.dp), shape = CircleShape)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(name, color = EighthTheme.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (counts.isNotEmpty()) Text(counts, color = EighthTheme.TextSecondary, fontSize = 12.sp)
        }
    }
}

/** "Reproduciendo": portada grande a la izquierda y letra a la derecha (`.now`). */
@Composable
internal fun NowView(song: Song?, lib: TabletLibrary, nav: TabletNav) {
    if (song == null) {
        EmptyView("Nada sonando", "Elige un álbum o pulsa Aleatorio todo.")
        return
    }
    val albumKey = lib.albumKeyByPath[song.path]
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val stacked = maxWidth < 720.dp
        val left: @Composable (Modifier) -> Unit = { mod ->
            Column(mod, verticalArrangement = Arrangement.Center) {
                Cover(song.albumArt, song.album ?: song.displayTitle, 480.dp, Modifier.fillMaxWidth())
                Text(
                    song.displayTitle,
                    color = EighthTheme.TextPrimary,
                    fontSize = 24.sp,
                    lineHeight = 28.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.6).sp,
                    modifier = Modifier.padding(top = 22.dp),
                )
                val artist = song.artist
                if (!artist.isNullOrBlank()) {
                    Text(
                        artist,
                        color = EighthTheme.TextSecondary,
                        fontSize = 16.sp,
                        modifier = Modifier
                            .padding(top = 4.dp)
                            .clickable { Artists.primaryArtist(artist)?.let { nav.go(TabletRoute.Artist(it)) } },
                    )
                }
                if (albumKey != null) {
                    Text(
                        albumKey,
                        color = EighthTheme.TextTertiary,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(top = 2.dp).clickable { nav.go(TabletRoute.Album(albumKey)) },
                    )
                }
            }
        }
        if (stacked) {
            Column(Modifier.fillMaxSize().padding(start = ViewPadding, end = ViewPadding, top = 26.dp, bottom = ContentBottomInset)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    left(Modifier.width(200.dp))
                }
                Spacer(Modifier.padding(top = 16.dp))
                LyricsView(song, Modifier.weight(1f).fillMaxWidth())
            }
        } else {
            Row(
                Modifier.fillMaxSize().padding(start = ViewPadding, end = ViewPadding, top = 26.dp, bottom = ContentBottomInset - 16.dp),
                horizontalArrangement = Arrangement.spacedBy(48.dp),
            ) {
                left(Modifier.widthIn(min = 260.dp, max = 420.dp).weight(0.9f).fillMaxHeight())
                LyricsView(song, Modifier.weight(1.4f).fillMaxHeight())
            }
        }
    }
}

/** Celda de playlist en la barra lateral, con su portada pequeña. */
@Composable
internal fun PlaylistArt(playlist: Playlist, lib: TabletLibrary) {
    val art = lib.playlistCovers[playlist.id]
        ?: playlist.songPaths.firstNotNullOfOrNull { lib.songsByPath[it]?.albumArt }
    Cover(art, "", 28.dp, Modifier.size(28.dp), shape = RoundedCornerShape(6.dp))
}
