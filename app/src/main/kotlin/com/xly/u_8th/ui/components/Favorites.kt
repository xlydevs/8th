package com.xly.u_8th.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.xly.u_8th.EighthApplication
import com.xly.u_8th.domain.PlaylistEdits
import com.xly.u_8th.domain.Song
import com.xly.u_8th.ui.theme.EighthTheme

/** Si una canción está en Favoritos y cómo cambiarlo. */
class FavoriteState(val isFavorite: Boolean, val toggle: () -> Unit)

/**
 * Directo al almacén de playlists, sin pasar por el ViewModel: el corazón
 * sale también en el reproductor y en hojas que no lo tienen a mano.
 */
@Composable
fun rememberFavorite(song: Song): FavoriteState {
    val store = EighthApplication.get(LocalContext.current).playlistStore
    val playlists by store.playlists.collectAsStateWithLifecycle()
    val favorite = playlists.any { it.id == PlaylistEdits.FAVORITES_ID && song.path in it.songPaths }
    return FavoriteState(favorite) { store.update { PlaylistEdits.toggleFavorite(it, song.path) } }
}

@Composable
fun FavoriteButton(song: Song, size: Dp = EighthTheme.IconButtonL, modifier: Modifier = Modifier, plain: Boolean = false) {
    val state = rememberFavorite(song)
    GlassIconButton(
        icon = if (state.isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
        contentDescription = if (state.isFavorite) "Quitar de favoritos" else "Añadir a favoritos",
        onClick = state.toggle,
        modifier = modifier,
        size = size,
        active = state.isFavorite,
        iconSize = if (plain) 26.dp else size * 0.5f,
        plain = plain,
    )
}
