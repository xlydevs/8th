package com.xly.u_8th.data

import com.xly.u_8th.domain.Song

/** Título de la ficha con las canciones de un artista fuera de álbumes. */
const val LOOSE_SONGS_TITLE = "Fuera de álbumes"

/**
 * La ficha abierta con [name] y [songs], tal como está ahora en la
 * biblioteca: tras editar etiquetas el álbum puede llamarse de otra forma,
 * tener otro orden o haber perdido canciones. null si ya no queda ninguna.
 */
fun liveAlbum(name: String, songs: List<Song>, grouped: Map<String, List<Song>>): Pair<String, List<Song>>? {
    val paths = songs.mapTo(HashSet()) { it.path }
    fun List<Song>.shared() = count { it.path in paths }
    val same = grouped[name]?.takeIf { it.shared() > 0 }

    // Canción suelta: su ficha se titula como ella, no como su álbum.
    val single = songs.singleOrNull()
    if (single != null && name == single.displayTitle && (same == null || same.size == 1)) {
        val now = grouped.values.firstNotNullOfOrNull { album -> album.firstOrNull { it.path == single.path } } ?: return null
        return now.displayTitle to listOf(now)
    }
    if (name == LOOSE_SONGS_TITLE && same == null) {
        val byPath = HashMap<String, Song>()
        for (album in grouped.values) for (s in album) if (s.path in paths) byPath[s.path] = s
        return songs.mapNotNull { byPath[it.path] }.takeIf { it.isNotEmpty() }?.let { name to it }
    }
    if (same != null) return name to same
    // Renombrado: el álbum que se llevó más canciones.
    return grouped.entries.maxByOrNull { it.value.shared() }?.takeIf { it.value.shared() > 0 }?.toPair()
}
