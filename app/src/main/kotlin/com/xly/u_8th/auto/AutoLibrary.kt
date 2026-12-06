package com.xly.u_8th.auto

import com.xly.u_8th.data.AlbumGrouper
import com.xly.u_8th.data.Artists
import com.xly.u_8th.domain.Playlist
import com.xly.u_8th.domain.Song
import com.xly.u_8th.ui.LibrarySearch
import com.xly.u_8th.util.normSearch

/**
 * Nodo del árbol que ve Android Auto, sin clases de Android para poder
 * probarlo en la JVM. El servicio lo convierte en `MediaItem`.
 */
data class AutoNode(
    val id: String,
    val title: String,
    val subtitle: String? = null,
    /** Se reproduce al tocarlo. */
    val playable: Boolean = false,
    /** Abre una lista. */
    val browsable: Boolean = false,
    /** Canción cuya portada representa al nodo. */
    val artSong: Song? = null,
    /** Cómo pinta Auto los hijos de este nodo: carátulas (true) o filas. */
    val gridChildren: Boolean = false,
    /** Cabecera de grupo bajo la que Auto agrupa el nodo. */
    val group: String? = null,
)

/** Lo que suena al tocar un nodo: la lista, desde dónde y con qué nombre. */
data class AutoQueue(
    val songs: List<Song>,
    val index: Int,
    val label: String,
    val shuffled: Boolean = false,
)

/**
 * Biblioteca para Android Auto: mismas reglas que la app (los álbumes sin
 * singles, la pestaña Canciones con las sueltas, playlists y artistas).
 *
 * Identificadores: las pestañas ([ALBUMS], [SONGS]...), los contenedores
 * (`album/<clave>`, `playlist/<id>`, `artist/<nombre>`) y las canciones
 * `<contenedor><SEP><ruta>`: al tocar una suena su contenedor desde ella.
 */
class AutoLibrary(
    songs: List<Song>,
    albumOrder: List<String> = emptyList(),
    private val playlists: List<Playlist> = emptyList(),
) {
    private val grouped = AlbumGrouper.groupByAlbum(songs)
    private val albumKeys = AlbumGrouper.albumKeys(AlbumGrouper.sortedAlbumKeys(grouped, albumOrder), grouped)
    private val loose = AlbumGrouper.looseSongs(grouped)
    private val songByPath = songs.associateBy { it.path }
    private val albumOfPath = HashMap<String, String>().apply {
        for ((key, list) in grouped) for (s in list) put(s.path, key)
    }
    private val artists by lazy {
        LibrarySearch.buildArtistIndex(songs, grouped).sortedBy { normSearch(it.name) }
    }

    val isEmpty: Boolean get() = songByPath.isEmpty()

    fun song(path: String): Song? = songByPath[path]

    fun children(parentId: String): List<AutoNode>? = when {
        parentId == ROOT -> listOf(
            AutoNode(ALBUMS, "Álbumes", browsable = true, gridChildren = true),
            AutoNode(SONGS, "Canciones", browsable = true, gridChildren = true),
            AutoNode(PLAYLISTS, "Playlists", browsable = true),
            AutoNode(ARTISTS, "Artistas", browsable = true),
        )
        parentId == ALBUMS -> buildList {
            if (!isEmpty) add(AutoNode(SHUFFLE_ALL, "Aleatorio total", "Toda la biblioteca", playable = true))
            albumKeys.forEach { add(albumNode(it)) }
        }
        parentId == SONGS -> loose.map { songNode(SONGS, it, subtitle = it.artist) }
        parentId == PLAYLISTS -> playlists.map { p ->
            val list = playlistSongs(p)
            AutoNode(
                PLAYLIST + p.id, p.name, countLabel(list.size),
                browsable = true, artSong = list.firstOrNull(),
            )
        }
        parentId == ARTISTS -> artists.map { a ->
            val art = a.coverAlbumKey?.let { grouped[it]?.firstOrNull() }
            AutoNode(
                ARTIST + a.name, a.name,
                LibrarySearch.artistCountLabel(a.albumCount, a.looseSongCount).ifEmpty { null },
                browsable = true, artSong = art, gridChildren = true,
            )
        }
        parentId.startsWith(ALBUM) -> grouped[parentId.removePrefix(ALBUM)]?.let { list ->
            val artist = Artists.albumArtistFor(list)
            list.map { songNode(parentId, it, subtitle = it.artist.takeIf { a -> a != artist }) }
        }
        parentId.startsWith(PLAYLIST) -> playlists.firstOrNull { PLAYLIST + it.id == parentId }
            ?.let { p -> playlistSongs(p).map { songNode(parentId, it, subtitle = it.artist) } }
        parentId.startsWith(ARTIST) -> {
            val name = parentId.removePrefix(ARTIST)
            val albums = Artists.albumsOf(name, grouped).map { albumNode(it.first, group = "Álbumes") }
            val songs = Artists.looseSongsOf(name, grouped).map {
                songNode(parentId, it, subtitle = it.album, group = if (albums.isEmpty()) null else "Canciones")
            }
            (albums + songs).ifEmpty { null }
        }
        else -> null
    }

    /** Nodo suelto (Auto lo pide para restaurar la navegación). */
    fun node(id: String): AutoNode? = when {
        id == ROOT -> AutoNode(ROOT, "8th", browsable = true)
        id == SHUFFLE_ALL -> AutoNode(SHUFFLE_ALL, "Aleatorio total", playable = true)
        id.contains(SEP) -> {
            val (container, path) = id.split(SEP, limit = 2)
            songByPath[path]?.let { songNode(container, it, subtitle = it.artist) }
        }
        else -> children(ROOT)?.firstOrNull { it.id == id }
            ?: albumKeys.firstOrNull { ALBUM + it == id }?.let { albumNode(it) }
            ?: children(PLAYLISTS)?.firstOrNull { it.id == id }
            ?: id.takeIf { it.startsWith(ARTIST) && children(it) != null }
                ?.let { AutoNode(it, it.removePrefix(ARTIST), browsable = true, gridChildren = true) }
    }

    /** Lo que suena al tocar [id]; null si ya no existe. */
    fun queueFor(id: String): AutoQueue? {
        if (id == SHUFFLE_ALL) {
            val all = albumKeys.flatMap { grouped[it].orEmpty() } + loose
            return all.takeIf { it.isNotEmpty() }?.let { AutoQueue(it, 0, "Aleatorio Todo", shuffled = true) }
        }
        val container = id.substringBefore(SEP)
        val list = containerSongs(container)?.takeIf { it.isNotEmpty() } ?: return null
        val index = if (id.contains(SEP)) {
            val path = id.substringAfter(SEP)
            list.indexOfFirst { it.path == path }.takeIf { it >= 0 } ?: return null
        } else {
            0
        }
        return AutoQueue(list, index, containerLabel(container))
    }

    /**
     * Búsqueda (también por voz: "pon X en 8th"): canciones por título,
     * artista o álbum, sin tildes ni mayúsculas. Cada una suena con su
     * álbum (o con Canciones si es suelta).
     */
    fun search(query: String, limit: Int = 50): List<AutoNode> {
        val q = normSearch(query.trim())
        if (q.isEmpty()) return emptyList()
        val albums = albumKeys.filter { normSearch(it).contains(q) }.take(10).map { albumNode(it, group = "Álbumes") }
        val songs = (albumKeys.asSequence().flatMap { grouped[it].orEmpty().asSequence() } + loose.asSequence())
            .filter { s ->
                normSearch(s.displayTitle).contains(q) || normSearch(s.artist ?: "").contains(q) ||
                    normSearch(s.album ?: "").contains(q)
            }
            .take(limit)
            .map { s -> songNode(containerOf(s), s, subtitle = s.artist, group = "Canciones") }
            .toList()
        return albums + songs
    }

    /** Lo que suena con una búsqueda por voz: la primera canción con su álbum; vacía = aleatorio total. */
    fun queueForSearch(query: String): AutoQueue? {
        if (query.isBlank()) return queueFor(SHUFFLE_ALL)
        val hit = search(query).firstOrNull { it.playable } ?: return null
        return queueFor(hit.id)
    }

    private fun containerOf(s: Song): String {
        val key = albumOfPath[s.path]
        return if (key != null && key in albumKeys) ALBUM + key else SONGS
    }

    private fun containerSongs(container: String): List<Song>? = when {
        container == SONGS -> loose
        container.startsWith(ALBUM) -> grouped[container.removePrefix(ALBUM)]
        container.startsWith(PLAYLIST) -> playlists.firstOrNull { PLAYLIST + it.id == container }?.let(::playlistSongs)
        container.startsWith(ARTIST) -> {
            val name = container.removePrefix(ARTIST)
            Artists.albumsOf(name, grouped).flatMap { it.second } + Artists.looseSongsOf(name, grouped)
        }
        else -> null
    }

    private fun containerLabel(container: String): String = when {
        container == SONGS -> "Canciones"
        container.startsWith(ALBUM) -> container.removePrefix(ALBUM)
        container.startsWith(PLAYLIST) -> playlists.firstOrNull { PLAYLIST + it.id == container }?.name ?: "Playlist"
        container.startsWith(ARTIST) -> container.removePrefix(ARTIST)
        else -> "Auto"
    }

    private fun playlistSongs(p: Playlist): List<Song> = p.songPaths.mapNotNull { songByPath[it] }

    private fun albumNode(key: String, group: String? = null): AutoNode {
        val list = grouped[key].orEmpty()
        return AutoNode(
            ALBUM + key, key, Artists.albumArtistFor(list),
            browsable = true, artSong = list.firstOrNull(), group = group,
        )
    }

    private fun songNode(container: String, s: Song, subtitle: String?, group: String? = null) = AutoNode(
        container + SEP + s.path, s.displayTitle, subtitle,
        playable = true, artSong = s, group = group,
    )

    private fun countLabel(n: Int) = if (n == 1) "1 canción" else "$n canciones"

    companion object {
        const val ROOT = "root"
        const val ALBUMS = "albums"
        const val SONGS = "songs"
        const val PLAYLISTS = "playlists"
        const val ARTISTS = "artists"
        const val SHUFFLE_ALL = "shuffle"
        const val ALBUM = "album/"
        const val PLAYLIST = "playlist/"
        const val ARTIST = "artist/"

        /** Separa contenedor y ruta en el id de una canción; no sale en etiquetas ni rutas. */
        const val SEP = "\u001F"
    }
}
