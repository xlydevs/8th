package com.xly.u_8th.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import com.xly.u_8th.ui.screens.tablet.isTabletLayout
import androidx.compose.runtime.saveable.rememberSaveable
import com.xly.u_8th.ui.theme.AuraProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.viewmodel.compose.viewModel
import com.xly.u_8th.ui.components.SongDeleteHost
import com.xly.u_8th.ui.components.TagEditHost
import com.xly.u_8th.ui.nav.AppNavHost
import com.xly.u_8th.ui.nav.AppScreen
import com.xly.u_8th.ui.nav.NavController
import com.xly.u_8th.ui.screens.fullplayer.FullPlayerScreen
import com.xly.u_8th.ui.screens.lyrics.LyricsScreen
import com.xly.u_8th.ui.screens.main.MainScreen
import com.xly.u_8th.ui.theme.EighthTheme
import com.xly.u_8th.ui.theme.animatedAura

/**
 * App root: gradient background + nav stack (Main / FullPlayer / Lyrics)
 * with a BackHandler to pop. Everything sits inside a MaterialTheme with
 * the app's dark palette so material3 components (menus, sheets, dialogs)
 * render light text on the dark glass surfaces.
 */
@Composable
fun EighthApp() = AuraProvider {
    val nav = rememberSaveable(saver = NavController.Saver) { NavController() }
    // Esquema FIJO: el código no lee MaterialTheme.colorScheme (los colores
    // salen de EighthTheme y del aura). Con primary = aura, cada cambio de
    // canción creaba un esquema nuevo y recomponía la app entera (antes
    // incluso en cada frame de la animación): tirones al abrir el
    // reproductor mientras cambiaba el color.
    val scheme = remember {
        darkColorScheme(
            primary = EighthTheme.Primary,
            onPrimary = Color.White,
            secondary = EighthTheme.PrimarySoft,
            onSecondary = EighthTheme.TextPrimary,
            background = EighthTheme.Background,
            onBackground = EighthTheme.TextPrimary,
            surface = EighthTheme.GlassSurface,
            onSurface = EighthTheme.TextPrimary,
            onSurfaceVariant = EighthTheme.TextSecondary,
            outline = EighthTheme.TextTertiary,
        )
    }
    val backdrop = remember {
        Brush.verticalGradient(
            listOf(EighthTheme.BackgroundGradientTop, EighthTheme.BackgroundGradientBottom),
        )
    }
    MaterialTheme(colorScheme = scheme) {
        // Tablet: el reproductor y la letra viven en la vista "Reproduciendo"
        // del diseño de escritorio; no se apilan pantallas encima.
        val tablet = isTabletLayout()
        LaunchedEffect(tablet) { if (tablet) while (nav.stack.size > 1) nav.pop() }
        BackHandler(enabled = nav.stack.size > 1) { nav.pop() }
        // Borrar y editar archivos: diálogos y permisos del sistema sirven a
        // todas las pantallas (también al álbum abierto desde el reproductor).
        val vm: MainViewModel = viewModel()
        SongDeleteHost(vm) {
            TagEditHost(vm) {
                Box(Modifier.fillMaxSize().background(backdrop)) {
                    AppNavHost(nav) { screen ->
                        when (screen) {
                            AppScreen.Main -> MainScreen(nav)
                            AppScreen.FullPlayer -> FullPlayerScreen(nav)
                            AppScreen.Lyrics -> LyricsScreen(nav)
                        }
                    }
                    com.xly.u_8th.ui.components.PairQrConfirm()
                }
            }
        }
    }
}
