package com.xly.u_8th.ui.screens.tablet

import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.platform.LocalConfiguration

/**
 * Tablets (lado corto ≥ 600 dp) usan el diseño de la web de escritorio:
 * barra lateral, vista central, cola a la derecha y reproductor abajo.
 * Un móvil en horizontal sigue con la interfaz de móvil.
 */
@Composable
fun isTabletLayout(): Boolean = LocalConfiguration.current.smallestScreenWidthDp >= 600

/** Vistas del panel central, las mismas rutas que la web (`#/album/…`). */
sealed interface TabletRoute {
    data object Home : TabletRoute
    data object Albums : TabletRoute
    data object Songs : TabletRoute
    data object Now : TabletRoute
    data object Search : TabletRoute
    data class Album(val key: String) : TabletRoute
    data class Artist(val name: String) : TabletRoute
    data class Playlist(val id: String) : TabletRoute
}

/** Historial del panel central: la barra lateral lo reinicia, los enlaces apilan. */
class TabletNav(start: TabletRoute = TabletRoute.Home) {
    val stack = mutableStateListOf(start)

    val current: TabletRoute get() = stack.last()
    val canGoBack: Boolean get() = stack.size > 1

    /** Enlace dentro de una vista (álbum, artista): se puede volver atrás. */
    fun go(route: TabletRoute) {
        if (route == current) return
        stack.remove(route)
        stack.add(route)
    }

    /** Entrada de la barra lateral: empieza un historial nuevo. */
    fun root(route: TabletRoute) {
        stack.clear()
        stack.add(route)
    }

    /** El álbum [old] cambió de nombre con su vista abierta. */
    fun rename(old: String, new: String) {
        val i = stack.indexOf(TabletRoute.Album(old))
        if (i >= 0) stack[i] = TabletRoute.Album(new)
    }

    fun back() {
        if (stack.size > 1) stack.removeAt(stack.lastIndex)
    }

    /** Quita una vista que ya no existe (playlist borrada, búsqueda vaciada). */
    fun drop(route: TabletRoute) {
        stack.remove(route)
        if (stack.isEmpty()) stack.add(TabletRoute.Home)
    }
}
