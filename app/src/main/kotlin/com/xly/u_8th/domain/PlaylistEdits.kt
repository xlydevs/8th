package com.xly.u_8th.domain

/**
 * Cambios sobre la lista de playlists, sin estado: los usan el móvil y la
 * web (vía [com.xly.u_8th.data.PlaylistStore]) para que ambos editen igual.
 */
object PlaylistEdits {

    fun newId(now: Long = System.currentTimeMillis()) = "pl${now.toString(36)}"

    /** Favoritos es una playlist más con id fijo: sale también en la web y en Android Auto. */
    const val FAVORITES_ID = "favorites"

    /** Marca o desmarca [path]; crea Favoritos (la primera) con la primera canción. */
    fun toggleFavorite(all: List<Playlist>, path: String): List<Playlist> {
        val favorites = all.firstOrNull { it.id == FAVORITES_ID }
            ?: return listOf(Playlist(FAVORITES_ID, "Favoritos", listOf(path))) + all
        val paths = if (path in favorites.songPaths) favorites.songPaths - path else listOf(path) + favorites.songPaths
        return all.map { if (it.id == FAVORITES_ID) it.copy(songPaths = paths) else it }
    }

    fun create(all: List<Playlist>, id: String, name: String, paths: List<String> = emptyList()): List<Playlist> =
        all + Playlist(id, PlaylistCodec.cleanName(name).ifEmpty { "Nueva playlist" }, paths.distinct())

    fun rename(all: List<Playlist>, id: String, name: String): List<Playlist> {
        val clean = PlaylistCodec.cleanName(name)
        if (clean.isEmpty()) return all
        return all.map { if (it.id == id) it.copy(name = clean) else it }
    }

    fun delete(all: List<Playlist>, id: String): List<Playlist> = all.filterNot { it.id == id }

    /** Añade al final, sin duplicar canciones que ya estaban. */
    fun add(all: List<Playlist>, id: String, paths: List<String>): List<Playlist> =
        all.map { p ->
            if (p.id != id) p else {
                val present = p.songPaths.toHashSet()
                p.copy(songPaths = p.songPaths + paths.distinct().filter { it !in present })
            }
        }

    fun remove(all: List<Playlist>, id: String, paths: Collection<String>): List<Playlist> {
        val gone = paths.toHashSet()
        return all.map { p -> if (p.id == id) p.copy(songPaths = p.songPaths.filterNot { it in gone }) else p }
    }

    /** Quita [paths] de todas las playlists (canciones borradas del móvil). */
    fun removeEverywhere(all: List<Playlist>, paths: Collection<String>): List<Playlist> {
        val gone = paths.toHashSet()
        return all.map { p -> if (p.songPaths.any { it in gone }) p.copy(songPaths = p.songPaths.filterNot { it in gone }) else p }
    }

    /**
     * Nuevo orden de una playlist. Las canciones de [order] que no estaban se
     * ignoran; las que estaban y no vienen (la web no las conoce: fuera de la
     * biblioteca) se quedan al final, en su orden.
     */
    fun reorder(all: List<Playlist>, id: String, order: List<String>): List<Playlist> =
        all.map { p ->
            if (p.id != id) p else {
                val present = p.songPaths.toHashSet()
                val first = order.distinct().filter { it in present }
                val placed = first.toHashSet()
                p.copy(songPaths = first + p.songPaths.filterNot { it in placed })
            }
        }

    /** Mueve una playlist a la posición [to] de la lista. */
    fun move(all: List<Playlist>, id: String, to: Int): List<Playlist> {
        val from = all.indexOfFirst { it.id == id }
        if (from < 0) return all
        val list = all.toMutableList()
        val p = list.removeAt(from)
        list.add(to.coerceIn(0, list.size), p)
        return list
    }
}
