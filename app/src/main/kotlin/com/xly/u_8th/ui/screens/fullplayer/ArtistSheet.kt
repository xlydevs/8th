package com.xly.u_8th.ui.screens.fullplayer

import androidx.compose.runtime.LaunchedEffect
import com.xly.u_8th.data.liveAlbum
import com.xly.u_8th.ui.components.AlbumDetailsSheet
import com.xly.u_8th.ui.components.ArtistAlbumsSheet
import com.xly.u_8th.ui.components.CoverOrigin
import androidx.compose.runtime.mutableStateOf
import com.xly.u_8th.playback.PlayerBus
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.xly.u_8th.data.AlbumGrouper
import com.xly.u_8th.data.Artists
import com.xly.u_8th.domain.Song
import com.xly.u_8th.playback.PlaybackCatalog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Sin equals a propósito: dos agrupados con otras etiquetas serían "iguales" (Song compara la ruta). */
private class Albums(val grouped: Map<String, List<Song>>)

/** El catálogo agrupado por álbumes, fuera del hilo principal y al día; null hasta tenerlo. */
@Composable
private fun rememberCatalogAlbums(): Map<String, List<Song>>? {
    val revision by PlaybackCatalog.revision.collectAsStateWithLifecycle()
    val albums by produceState<Albums?>(null, revision) {
        value = withContext(Dispatchers.Default) { Albums(AlbumGrouper.groupByAlbum(PlaybackCatalog.contents())) }
    }
    return albums?.grouped
}

/**
 * Panel de artista del reproductor: el mismo [ArtistAlbumsSheet] de la
 * pantalla principal, con los álbumes agrupados desde [PlaybackCatalog]
 * (el ViewModel lo llena con la biblioteca entera, con portadas). Tocar un
 * álbum abre su ficha ([AlbumDetailsSheet]), como en la pantalla principal.
 */
@Composable
fun ArtistSheetForFullPlayer(
    artist: String,
    onDismiss: () -> Unit,
) {
    val connection = rememberPlayerConnection()
    val grouped = rememberCatalogAlbums()
    val (albums, looseSongs) = remember(artist, System.identityHashCode(grouped)) {
        if (grouped == null) emptyList<Pair<String, List<Song>>>() to emptyList()
        else Artists.albumsOf(artist, grouped) to Artists.looseSongsOf(artist, grouped)
    }
    val queue by PlayerBus.queue.collectAsStateWithLifecycle()
    val queueIndex by PlayerBus.queueIndex.collectAsStateWithLifecycle()
    var openAlbum by remember(artist) { mutableStateOf<Pair<String, List<Song>>?>(null) }
    val opened = openAlbum
    // Contra la biblioteca de ahora: los cambios de etiquetas se ven al momento.
    val album = remember(opened, System.identityHashCode(grouped)) {
        if (opened == null || grouped == null) opened else liveAlbum(opened.first, opened.second, grouped)
    }
    LaunchedEffect(album) { openAlbum = album }
    var origin by remember { mutableStateOf<CoverOrigin?>(null) }
    // Se ha puesto a sonar algo del álbum: al cerrarse su ficha se va también el panel.
    var leaving by remember { mutableStateOf(false) }
    ArtistAlbumsSheet(
        artist = remember(artist) { Artists.displayName(artist) },
        albums = albums,
        looseSongs = looseSongs,
        onOpenAlbum = { albumName, albumSongs, from ->
            origin = from
            openAlbum = albumName to albumSongs
        },
        onPlayArtist = { name, songs ->
            connection.launch { playQueue(songs, initialIndex = 0, label = name) }
        },
        onPlayArtistShuffled = { name, songs ->
            connection.launch { playQueue(songs, initialIndex = songs.indices.random(), label = "$name (Aleatorio)", shuffled = true) }
        },
        onDismiss = onDismiss,
    )
    // Encima del panel: al cerrarse, la portada vuelve a su fila.
    if (album != null) key(origin) {
        val (albumName, albumSongs) = album
        AlbumDetailsSheet(
            albumName = albumName,
            albumSongs = albumSongs,
            currentSongPath = queue.getOrNull(queueIndex)?.playUri,
            artistName = Artists.albumArtistFor(albumSongs),
            onArtistTap = { openAlbum = null },
            onPlayAlbum = { name, songs, idx ->
                leaving = true
                connection.launch { playQueue(songs, initialIndex = idx, label = name) }
            },
            onPlayAlbumShuffled = { name, songs ->
                leaving = true
                connection.launch { playQueue(songs, initialIndex = songs.indices.random(), label = "$name (Aleatorio)", shuffled = true) }
            },
            onAddToNext = { song -> connection.launch { addNext(song) } },
            onAddToEnd = { song -> connection.launch { addEnd(song) } },
            onDismiss = { if (leaving) onDismiss() else openAlbum = null },
            origin = origin,
        )
    }
}

/**
 * Ficha del álbum de [song] desde el reproductor (tocar el título o el
 * nombre del álbum). El álbum sale del mismo agrupado que la biblioteca,
 * buscando el grupo que contiene la canción; tocar el artista abre su panel.
 */
@Composable
fun AlbumSheetForFullPlayer(
    song: Song,
    origin: CoverOrigin,
    onArtistTap: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val connection = rememberPlayerConnection()
    val grouped = rememberCatalogAlbums()
    val album = remember(song.playUri, System.identityHashCode(grouped)) {
        grouped?.entries?.firstOrNull { (_, songs) -> songs.any { it.playUri == song.playUri } }?.toPair()
    }
    val queue by PlayerBus.queue.collectAsStateWithLifecycle()
    val queueIndex by PlayerBus.queueIndex.collectAsStateWithLifecycle()
    val (albumName, albumSongs) = album ?: return
    AlbumDetailsSheet(
        albumName = albumName,
        albumSongs = albumSongs,
        currentSongPath = queue.getOrNull(queueIndex)?.playUri,
        artistName = Artists.albumArtistFor(albumSongs),
        onArtistTap = onArtistTap,
        onPlayAlbum = { name, songs, idx ->
            connection.launch { playQueue(songs, initialIndex = idx, label = name) }
        },
        onPlayAlbumShuffled = { name, songs ->
            connection.launch { playQueue(songs, initialIndex = songs.indices.random(), label = "$name (Aleatorio)", shuffled = true) }
        },
        onAddToNext = { s -> connection.launch { addNext(s) } },
        onAddToEnd = { s -> connection.launch { addEnd(s) } },
        onDismiss = onDismiss,
        origin = origin,
    )
}
