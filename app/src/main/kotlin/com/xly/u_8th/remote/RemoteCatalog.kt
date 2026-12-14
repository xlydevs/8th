package com.xly.u_8th.remote

import com.xly.u_8th.data.AlbumGrouper
import com.xly.u_8th.data.Artists
import com.xly.u_8th.domain.Playlist
import com.xly.u_8th.domain.Song
import com.xly.u_8th.ui.LibrarySearch
import com.xly.u_8th.util.fnv1aHex
import com.xly.u_8th.util.normSearch

/**
 * Instantánea de la biblioteca para la web: ids cortos y estables (hash de
 * la ruta / del nombre del álbum, así la cola guardada en el navegador sigue
 * valiendo tras recargar) y el JSON que la describe. Inmutable.
 */
class RemoteCatalog(songs: List<Song>, grouped: Map<String, List<Song>> = AlbumGrouper.groupByAlbum(songs)) {

    val grouped: Map<String, List<Song>> = grouped
    val songCount: Int

    private val songById = HashMap<String, Song>()
    private val idByPath = HashMap<String, String>()
    private val albumKeyById = HashMap<String, String>()
    private val albumIdByKey = HashMap<String, String>()
    private val albumKeyByPath = HashMap<String, String>()

    init {
        for ((key, albumSongs) in grouped) {
            val albumId = uniqueId(key, albumKeyById)
            albumKeyById[albumId] = key
            albumIdByKey[key] = albumId
            for (s in albumSongs) {
                if (s.path in idByPath) continue
                val id = uniqueId(s.path, songById)
                songById[id] = s
                idByPath[s.path] = id
                albumKeyByPath[s.path] = key
            }
        }
        songCount = songById.size
    }

    fun song(id: String): Song? = songById[id]
    fun songId(song: Song): String? = idByPath[song.path]
    fun songIdByPath(path: String): String? = idByPath[path]
    fun albumKey(id: String): String? = albumKeyById[id]
    fun albumId(key: String): String? = albumIdByKey[key]
    fun albumSongs(id: String): List<Song>? = albumKeyById[id]?.let { grouped[it] }
    fun allSongs(): Collection<Song> = songById.values

    /** Biblioteca completa en el orden de álbumes [sortedKeys] (el del grid). */
    fun libraryJson(sortedKeys: List<String>, playlists: List<Playlist>, version: Long): String = Json.obj {
        put("version", version)
        arr("songs") {
            for (key in sortedKeys) {
                val albumId = albumIdByKey[key] ?: continue
                for (s in grouped[key].orEmpty()) {
                    val id = idByPath[s.path] ?: continue
                    if (albumKeyByPath[s.path] != key) continue
                    obj {
                        put("id", id)
                        put("t", s.displayTitle)
                        put("a", s.artist?.trim()?.takeIf { it.isNotEmpty() })
                        put("al", albumId)
                        put("n", AlbumGrouper.resolveTrack(s).takeIf { it in 1..9998 })
                        put("d", s.durationMs?.takeIf { it > 0 })
                        // Texto ya normalizado (misma regla que la app) para buscar en el navegador.
                        put("s", normSearch(s.displayTitle) + "\u0001" + normSearch(s.artist ?: "") + "\u0001" + normSearch(key))
                        arr("ar") { for (name in Artists.parseArtists(s.artist)) value(name) }
                    }
                }
            }
        }
        arr("albums") {
            for (key in sortedKeys) {
                val albumSongs = grouped[key] ?: continue
                val id = albumIdByKey[key] ?: continue
                obj {
                    put("id", id)
                    put("name", key)
                    put("artist", Artists.albumArtistFor(albumSongs))
                    put("s", normSearch(key))
                    // Single o sin etiquetar: sale en la vista Canciones.
                    put("single", AlbumGrouper.isLooseGroup(key, albumSongs))
                    arr("songs") { for (s in albumSongs) idByPath[s.path]?.let { value(it) } }
                }
            }
        }
        arr("artists") {
            val all = songById.values.toList()
            // Álbumes del menú de cada artista (misma regla que Artists.albumsOf), en orden del grid.
            val albumIdsByArtistKey = HashMap<String, MutableList<String>>()
            for (key in sortedKeys) {
                val albumSongs = grouped[key] ?: continue
                val id = albumIdByKey[key] ?: continue
                if (AlbumGrouper.isLooseGroup(key, albumSongs)) continue
                for (k in Artists.albumArtistKeys(albumSongs)) albumIdsByArtistKey.getOrPut(k) { ArrayList() }.add(id)
            }
            // Canciones de cada artista (colaboraciones incluidas), en orden del grid.
            val songsByName = HashMap<String, MutableList<String>>()
            for (key in sortedKeys) {
                for (s in grouped[key].orEmpty()) {
                    if (albumKeyByPath[s.path] != key) continue
                    val id = idByPath[s.path] ?: continue
                    for (name in Artists.parseArtists(s.artist)) {
                        val k = normSearch(name)
                        if (k.isNotEmpty()) songsByName.getOrPut(k) { ArrayList() }.add(id)
                    }
                }
            }
            for (hit in LibrarySearch.buildArtistIndex(all, grouped).sortedBy { it.key }) {
                val albumIds = Artists.parseArtists(hit.name)
                    .flatMap { albumIdsByArtistKey[Artists.normalize(it)].orEmpty() }
                    .distinct()
                val inAlbums = albumIds.flatMapTo(HashSet()) { id -> albumSongs(id).orEmpty().mapNotNull { idByPath[it.path] } }
                obj {
                    put("name", hit.name)
                    put("key", hit.key)
                    put("songs", hit.songCount)
                    put("albums", hit.albumCount)
                    put("loose", hit.looseSongCount)
                    arr("al") { for (id in albumIds) value(id) }
                    arr("lo") { for (id in songsByName[hit.key].orEmpty().distinct()) if (id !in inAlbums) value(id) }
                }
            }
        }
        playlistsArray(this, playlists)
    }

    /** Solo las playlists (respuesta de las ediciones desde la web). */
    fun playlistsJson(playlists: List<Playlist>): String = Json.obj {
        put("ok", true)
        playlistsArray(this, playlists)
    }

    private fun playlistsArray(json: Json, playlists: List<Playlist>) = json.arr("playlists") {
        for (p in playlists) {
            obj {
                put("id", p.id)
                put("name", p.name)
                arr("songs") { for (path in p.songPaths) idByPath[path]?.let { value(it) } }
            }
        }
    }

    companion object {
        val EMPTY = RemoteCatalog(emptyList(), emptyMap())

        /** Hash de 8 hex; en la rarísima colisión se añade un sufijo. */
        private fun uniqueId(source: String, taken: Map<String, *>): String {
            val base = fnv1aHex(source, 8)
            if (base !in taken) return base
            var i = 2
            while ("$base-$i" in taken) i++
            return "$base-$i"
        }
    }
}
