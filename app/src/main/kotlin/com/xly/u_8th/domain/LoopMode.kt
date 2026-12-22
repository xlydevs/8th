package com.xly.u_8th.domain

/** Repeat modes, matching the wire values used by the car screens. */
enum class LoopMode(val wire: Int) {
    OFF(0),
    ALL(1),
    ONE(2);

    companion object {
        fun fromWire(value: Int): LoopMode = entries.firstOrNull { it.wire == value } ?: ALL
    }
}

/** Orden de los álbumes; el nombre se guarda en preferencias. */
enum class AlbumSort { MANUAL, NAME, ARTIST, YEAR, ADDED }

/** Main screen tabs, in pager order. */
enum class ViewTab { HOME, ALBUMS, SONGS, PLAYLISTS }

/** Pestaña que se ve al abrir la app; el nombre se guarda en preferencias. */
enum class StartScreen(val tab: ViewTab?) {
    /** La que estaba abierta la última vez. */
    LAST(null),
    HOME(ViewTab.HOME),
    ALBUMS(ViewTab.ALBUMS),
    SONGS(ViewTab.SONGS),
    PLAYLISTS(ViewTab.PLAYLISTS),
}
