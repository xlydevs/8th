package com.xly.u_8th.domain

import com.xly.u_8th.data.AlbumGrouper

/**
 * Lo que la pestaña Inicio y las listas automáticas sacan del historial y
 * de la biblioteca. Solo claves y rutas: las portadas llegan después y se
 * resuelven al pintar.
 */
data class LibraryInsights(
    /** Álbumes escuchados últimamente (claves de `grouped`), el último primero. */
    val recentAlbums: List<String> = emptyList(),
    /** Álbumes añadidos últimamente. */
    val addedAlbums: List<String> = emptyList(),
    /** Álbumes que se escuchaban y llevan [FORGOTTEN_DAYS] días sin sonar. */
    val forgottenAlbums: List<String> = emptyList(),
    /** Lo más escuchado de los últimos [TOP_DAYS] días (rutas). */
    val topSongs: List<String> = emptyList(),
    /** Listas automáticas, siempre las mismas y en este orden. */
    val autoPlaylists: List<Playlist> = emptyList(),
) {
    companion object {
        const val TOP_DAYS = 90
        const val FORGOTTEN_DAYS = 45
        private const val FORGOTTEN_MIN_PLAYS = 4
        private const val HOME_ALBUMS = 12
        private const val HOME_SONGS = 6
        private const val LIST_SIZE = 50
        private const val DAY_MS = 86_400_000L

        const val AUTO_PREFIX = "auto:"
        const val MOST_PLAYED = AUTO_PREFIX + "most"
        const val RECENT = AUTO_PREFIX + "recent"
        const val ADDED = AUTO_PREFIX + "added"

        fun of(plays: List<Play>, songs: List<Song>, grouped: Map<String, List<Song>>, now: Long): LibraryInsights {
            val index = SongIndex(songs)
            val albumOf = HashMap<String, String>(songs.size * 2)
            for ((key, list) in grouped) for (s in list) albumOf[s.path] = key
            // Escuchas que siguen en la biblioteca, la más reciente primero.
            val known = plays.asReversed().mapNotNull { p -> index.find(p)?.let { p to it.path } }

            fun ranked(since: Long): List<String> {
                val counts = LinkedHashMap<String, Int>()
                for ((p, path) in known) if (p.counted && p.startedAt >= since) counts.merge(path, 1, Int::plus)
                // Orden estable: a igualdad, la escuchada más recientemente.
                return counts.entries.sortedByDescending { it.value }.map { it.key }
            }

            val lastHeard = LinkedHashMap<String, Long>()
            val albumPlays = HashMap<String, Int>()
            for ((p, path) in known) {
                if (!p.counted) continue
                val key = albumOf[path] ?: continue
                lastHeard.putIfAbsent(key, p.startedAt)
                albumPlays.merge(key, 1, Int::plus)
            }
            val isAlbum = { key: String -> grouped[key]?.let { !AlbumGrouper.isLooseGroup(key, it) } == true }
            val albums = lastHeard.keys.filter(isAlbum)
            return LibraryInsights(
                recentAlbums = albums.take(HOME_ALBUMS),
                addedAlbums = grouped.entries
                    .filter { (key, list) -> isAlbum(key) && list.any { it.addedAtMs != null } }
                    .sortedByDescending { (_, list) -> AlbumGrouper.addedAt(list) }
                    .take(HOME_ALBUMS)
                    .map { it.key },
                forgottenAlbums = albums
                    .filter { now - lastHeard.getValue(it) > FORGOTTEN_DAYS * DAY_MS && (albumPlays[it] ?: 0) >= FORGOTTEN_MIN_PLAYS }
                    .sortedByDescending { albumPlays[it] }
                    .take(HOME_ALBUMS),
                topSongs = ranked(now - TOP_DAYS * DAY_MS).take(HOME_SONGS),
                autoPlaylists = listOf(
                    Playlist(MOST_PLAYED, "Más escuchadas", ranked(0).take(LIST_SIZE)),
                    Playlist(RECENT, "Escuchadas hace poco", known.asSequence().filter { it.first.counted }.map { it.second }.distinct().take(LIST_SIZE).toList()),
                    Playlist(
                        ADDED,
                        "Añadidas hace poco",
                        songs.filter { it.addedAtMs != null }.sortedByDescending { it.addedAtMs }.take(LIST_SIZE).map { it.path },
                    ),
                ),
            )
        }
    }
}

/**
 * De una escucha a su canción en la biblioteca actual: por etiquetas, que
 * sobreviven a una reindexación del sistema (que cambia las rutas
 * `content://`), y si no por ruta, que sobrevive a editar las etiquetas.
 */
class SongIndex(songs: Collection<Song>) {
    private val byPath = songs.associateBy { it.path }
    private val byTags = HashMap<String, Song>(songs.size * 2).apply {
        for (s in songs) putIfAbsent(tagKey(s), s)
    }

    fun find(p: Play): Song? {
        val same = byPath[p.path]
        if (same != null && tagKey(same) == p.tagKey) return same
        return byTags[p.tagKey] ?: same
    }

    private fun tagKey(s: Song) = Play.tagKey(s.displayTitle, s.artist, s.album)
}
