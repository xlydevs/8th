package com.xly.u_8th.ui.screens.tablet

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xly.u_8th.domain.Song
import com.xly.u_8th.ui.SearchResults
import com.xly.u_8th.ui.components.GlassIconButton
import com.xly.u_8th.ui.components.glassPopup
import com.xly.u_8th.ui.theme.EighthTheme

/**
 * Interfaz de tablet, la misma disposición que la web de escritorio:
 * barra lateral fija, vista central con historial, cola como panel a la
 * derecha y reproductor flotante abajo a todo el ancho. Los diálogos y
 * hojas (playlists, ajustes) los sigue pintando MainScreen.
 */
@Composable
internal fun BoxScope.TabletShell(
    nav: TabletNav,
    lib: TabletLibrary,
    actions: TabletActions,
    song: Song?,
    ready: Boolean,
    emptyLibrary: @Composable () -> Unit,
    searchQuery: String,
    searchResults: SearchResults,
    onSearchChange: (String) -> Unit,
    onCreatePlaylist: () -> Unit,
    onSettings: () -> Unit,
    onStats: () -> Unit,
    queueOpen: Boolean,
    onQueueOpenChange: (Boolean) -> Unit,
    queueContent: @Composable (Modifier) -> Unit,
    onTogglePlay: () -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onSeek: (Long) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleLoop: () -> Unit,
) {
    BackHandler(enabled = queueOpen) { onQueueOpenChange(false) }
    BackHandler(enabled = !queueOpen && nav.canGoBack) {
        if (nav.current == TabletRoute.Search) onSearchChange("") else nav.back()
    }
    val holder = rememberSaveableStateHolder()
    val insets = Modifier.windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout))

    Row(Modifier.fillMaxSize().then(insets)) {
        TabletSidebar(
            nav = nav,
            lib = lib,
            searchQuery = searchQuery,
            onSearchChange = onSearchChange,
            onCreatePlaylist = onCreatePlaylist,
            onSettings = onSettings,
        )
        Box(Modifier.weight(1f).fillMaxHeight()) {
            if (!ready) {
                Box(Modifier.fillMaxSize().padding(bottom = ContentBottomInset), contentAlignment = Alignment.Center) {
                    emptyLibrary()
                }
            } else {
                AnimatedContent(
                    targetState = nav.current,
                    transitionSpec = { fadeIn(tween(200, delayMillis = 60)) togetherWith fadeOut(tween(120)) },
                    label = "tabletRoute",
                ) { route ->
                    holder.SaveableStateProvider(route.toString()) {
                        when (route) {
                            TabletRoute.Home -> HomeView(lib, nav, actions, onStats)
                            TabletRoute.Artists -> ArtistsView(lib, nav)
                            TabletRoute.Albums -> AlbumsView(lib, nav, actions)
                            TabletRoute.Songs -> SongsView(lib, nav, actions)
                            TabletRoute.Now -> NowView(song, lib, nav)
                            TabletRoute.Search -> SearchView(searchQuery, searchResults, lib, nav, actions)
                            is TabletRoute.Album -> AlbumView(route.key, lib, nav, actions)
                            is TabletRoute.Artist -> ArtistView(route.name, lib, nav, actions)
                            is TabletRoute.Playlist -> PlaylistView(route.id, lib, nav, actions)
                        }
                    }
                }
            }
        }
    }

    // Cola: panel flotante sobre la vista, encima del reproductor.
    AnimatedVisibility(
        visible = queueOpen,
        enter = slideInHorizontally(tween(260, easing = EighthTheme.EasingOutCubic)) { it / 3 } + fadeIn(tween(200)),
        exit = slideOutHorizontally(tween(200)) { it / 3 } + fadeOut(tween(160)),
        modifier = Modifier
            .align(Alignment.TopEnd)
            .then(insets)
            .padding(top = 14.dp, end = 16.dp, bottom = PlayerBarHeight + PlayerBarGap * 2),
    ) {
        Column(
            Modifier
                .width(360.dp)
                .fillMaxHeight()
                .glassPopup(RoundedCornerShape(EighthTheme.RadiusXL)),
        ) {
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 14.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Cola",
                    color = EighthTheme.TextPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = (-0.4).sp,
                    modifier = Modifier.weight(1f),
                )
                GlassIconButton(Icons.Rounded.Close, "Cerrar cola", { onQueueOpenChange(false) }, plain = true)
            }
            queueContent(Modifier.weight(1f).fillMaxWidth())
        }
    }

    TabletPlayerBar(
        song = song,
        nowOpen = nav.current == TabletRoute.Now,
        queueOpen = queueOpen,
        onOpenNow = { nav.go(TabletRoute.Now) },
        onToggleNow = {
            when {
                nav.current != TabletRoute.Now -> nav.go(TabletRoute.Now)
                nav.canGoBack -> nav.back()
                else -> nav.root(TabletRoute.Home)
            }
        },
        onToggleQueue = { onQueueOpenChange(!queueOpen) },
        onTogglePlay = onTogglePlay,
        onPrev = onPrev,
        onNext = onNext,
        onSeek = onSeek,
        onToggleShuffle = onToggleShuffle,
        onCycleLoop = onCycleLoop,
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .then(insets)
            .padding(start = 16.dp, end = 16.dp, bottom = PlayerBarGap),
    )
}
