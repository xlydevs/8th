package com.xly.u_8th.data

import com.xly.u_8th.domain.Song
import com.xly.u_8th.domain.AlbumSort
import com.xly.u_8th.util.AppStrings
import com.xly.u_8th.util.normSearch

/**
 * Pure album grouping/sorting helpers, shared by the UI grid, the search
 * index and the artist menus.
 */
object AlbumGrouper {

    /** Track number: tag first, then leading title digits, else 999. */
    fun resolveTrack(s: Song): Int {
        s.trackNumber?.let { return it }
        val t = s.title ?: s.displayTitle
        // Sin find(): anteponer el grupo evita copiar la cadena entera.
        var end = 0
        while (end < t.length && t[end].isDigit()) end++
        if (end == 0) return 999
        return t.substring(0, end).toIntOrNull() ?: 999
    }

    /**
     * Groups songs into albums.
     *
     * Step 1: group by normalized album name (case/whitespace insensitive).
     * Step 2: if the same name is used by different primary artists
     * ("Greatest Hits" by Queen and by ABBA), split per artist. Feats
     * ("Eminem" + "Eminem feat. Rihanna") share the primary artist and do
     * NOT split; a strict majority of one primary artist also counts as a
     * single album with collaborations.
     */
    fun groupByAlbum(songs: List<Song>): Map<String, List<Song>> {
        val unknown = AppStrings.UNKNOWN
        val byName = LinkedHashMap<String, MutableList<Song>>()
        val displayName = HashMap<String, String>()
        for (s in songs) {
            val raw = s.album?.trim()?.takeIf { it.isNotEmpty() } ?: unknown
            val key = raw.lowercase()
            byName.getOrPut(key) { mutableListOf() }.add(s)
            displayName.putIfAbsent(key, raw)
        }

        val map = LinkedHashMap<String, MutableList<Song>>()
        fun emit(visible: String, tracks: List<Song>) {
            var unique = visible
            var i = 2
            while (map.containsKey(unique)) {
                unique = "$visible ($i)"
                i++
            }
            map[unique] = tracks.toMutableList()
        }

        for ((key, tracks) in byName) {
            val albumDisplay = displayName[key]!!
            if (albumDisplay == unknown) {
                emit(unknown, tracks)
                continue
            }
            // Primary artist per track (lowercased; "" when missing).
            val principals = ArrayList<String>(tracks.size)
            val principalDisplay = LinkedHashMap<String, String>()
            for (t in tracks) {
                val p = Artists.primaryArtist(t.artist)
                val k = p?.lowercase() ?: ""
                principals.add(k)
                if (k.isNotEmpty()) principalDisplay.putIfAbsent(k, p!!)
            }
            val distinct = principals.filter { it.isNotEmpty() }.toSet()
            if (distinct.size <= 1) {
                emit(albumDisplay, tracks)
                continue
            }
            val folders = tracks.map { track ->
                (track.filePath ?: track.path).takeUnless { it.startsWith("content://") }
                    ?.substringBeforeLast('/', "")?.takeIf { it.isNotEmpty() }
            }
            val numbers = tracks.mapNotNull { it.trackNumber }
            val compilation = numbers.size == tracks.size && numbers.distinct().size == tracks.size &&
                folders.size == tracks.size && folders.distinct().size == 1
            if (compilation) {
                emit(albumDisplay, tracks)
                continue
            }
            // Genuinely different artists with the same name: split.
            val buckets = LinkedHashMap<String, MutableList<Song>>()
            for (i in tracks.indices) {
                buckets.getOrPut(principals[i]) { mutableListOf() }.add(tracks[i])
            }
            val noArtist = buckets.remove("") ?: mutableListOf()
            val orderedKeys = buckets.keys.sortedByDescending { buckets[it]!!.size }
            for ((i, k) in orderedKeys.withIndex()) {
                val bucket = buckets[k]!!
                val group = if (i == 0 && noArtist.isNotEmpty()) bucket + noArtist else bucket
                emit("$albumDisplay — ${principalDisplay[k] ?: k}", group)
            }
            if (orderedKeys.isEmpty() && noArtist.isNotEmpty()) {
                emit(albumDisplay, noArtist.toList())
            }
        }

        for ((key, value) in map) {
            value.sortWith(
                compareBy<Song> { resolveTrack(it) }
                    .thenBy { it.displayTitle.lowercase() }
            )
        }
        val sortedKeys = map.keys.sortedWith(
            compareBy<String> { if (it == unknown) 1L else 0L }.thenBy { it.lowercase() }
        )
        val result = LinkedHashMap<String, List<Song>>()
        for (key in sortedKeys) {
            result[key] = map[key]!!
        }
        return result
    }

    /**
     * Orders album keys by [albumOrder] first, then keeps the grouped map's
     * insertion order for the rest. O(n) via a set.
     */
    fun sortedAlbumKeys(grouped: Map<String, List<Song>>, albumOrder: List<String>): List<String> {
        val remaining = grouped.keys.toMutableSet()
        val ordered = mutableListOf<String>()
        for (a in albumOrder) {
            if (remaining.remove(a)) ordered.add(a)
        }
        for (k in grouped.keys) {
            if (k in remaining) ordered.add(k)
        }
        return ordered
    }

    /** Cuándo llegó el álbum: su canción más reciente (0 si no se sabe). */
    fun addedAt(songs: List<Song>): Long = songs.maxOfOrNull { it.addedAtMs ?: 0L } ?: 0L

    /** Año del álbum: el más repetido entre sus canciones. */
    fun yearOf(songs: List<Song>): Int? =
        songs.mapNotNull { it.year }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key

    /**
     * Claves en el orden elegido. [albumOrder] (colocado a mano) solo cuenta
     * en MANUAL. Lo que no tiene el dato (sin año, sin artista) va al final.
     */
    fun sortedAlbumKeys(grouped: Map<String, List<Song>>, albumOrder: List<String>, sort: AlbumSort): List<String> {
        val name = { key: String -> normSearch(key) }
        fun artist(key: String) = Artists.albumArtistFor(grouped.getValue(key))?.let(::normSearch)
        fun year(key: String) = yearOf(grouped.getValue(key))
        // Cada clave se calcula una vez por álbum, no una por comparación.
        fun <T> by(value: (String) -> T, order: Comparator<Pair<String, T>>) =
            grouped.keys.map { it to value(it) }.sortedWith(order).map { it.first }
        return when (sort) {
            AlbumSort.MANUAL -> sortedAlbumKeys(grouped, albumOrder)
            AlbumSort.NAME -> by(name, compareBy { it.second })
            AlbumSort.ARTIST -> by(
                { Triple(artist(it), year(it), name(it)) },
                compareBy<Pair<String, Triple<String?, Int?, String>>, String?>(nullsLast()) { it.second.first }
                    .thenBy(nullsLast()) { it.second.second }
                    .thenBy { it.second.third },
            )
            AlbumSort.YEAR -> by(
                { year(it) to name(it) },
                compareByDescending<Pair<String, Pair<Int?, String>>> { it.second.first ?: 0 }.thenBy { it.second.second },
            )
            AlbumSort.ADDED -> by(
                { addedAt(grouped.getValue(it)) to name(it) },
                compareByDescending<Pair<String, Pair<Long, String>>> { it.second.first }.thenBy { it.second.second },
            )
        }
    }

    /**
     * Grupo que no es un álbum de verdad: una sola canción (un single) o
     * las canciones sin etiqueta de álbum ("Desconocido").
     */
    fun isLooseGroup(key: String, songs: List<Song>): Boolean =
        songs.size == 1 || key == AppStrings.UNKNOWN

    /**
     * Pestaña "Canciones": solo las canciones fuera de un álbum con más
     * temas ([isLooseGroup]), por título sin tildes ni mayúsculas.
     */
    fun looseSongs(grouped: Map<String, List<Song>>): List<Song> =
        grouped.asSequence()
            .filter { (key, songs) -> isLooseGroup(key, songs) }
            .flatMap { it.value.asSequence() }
            .sortedWith(compareBy({ normSearch(it.displayTitle) }, { it.path }))
            .toList()

    /** Claves del grid de Álbumes: [sortedKeys] sin los grupos sueltos ([isLooseGroup]). */
    fun albumKeys(sortedKeys: List<String>, grouped: Map<String, List<Song>>): List<String> =
        sortedKeys.filter { key -> grouped[key]?.let { !isLooseGroup(key, it) } == true }

    /** Prefijo de clave de una canción sin etiqueta de álbum en el grid de Canciones. */
    private const val LOOSE_SONG_PREFIX = "\u0000song:"

    /**
     * Grid de "Canciones": una celda por canción suelta, en el orden de
     * [looseSongs]. Un single conserva la clave de su álbum (así selección,
     * portada y "sonando" funcionan igual que en Álbumes); las sin etiqueta
     * llevan una clave propia que [songsOfKey] resuelve.
     */
    fun looseGroups(grouped: Map<String, List<Song>>): Map<String, List<Song>> {
        val keyOfPath = HashMap<String, String>()
        for ((key, songs) in grouped) {
            if (!isLooseGroup(key, songs)) continue
            for (s in songs) keyOfPath[s.path] = if (key == AppStrings.UNKNOWN) LOOSE_SONG_PREFIX + s.path else key
        }
        val out = LinkedHashMap<String, List<Song>>()
        for (s in looseSongs(grouped)) out[keyOfPath.getValue(s.path)] = listOf(s)
        return out
    }

    /** Canciones de una clave de Álbumes o de Canciones ([looseGroups]). */
    fun songsOfKey(grouped: Map<String, List<Song>>, key: String): List<Song>? {
        if (!key.startsWith(LOOSE_SONG_PREFIX)) return grouped[key]
        val path = key.removePrefix(LOOSE_SONG_PREFIX)
        return grouped[AppStrings.UNKNOWN]?.filter { it.path == path }?.takeIf { it.isNotEmpty() }
    }
}
