package com.xly.u_8th.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xly.u_8th.domain.Song
import com.xly.u_8th.ui.theme.EighthTheme

/**
 * Pestaña "Canciones": singles y canciones sin álbum, una carátula por
 * canción como en Álbumes (que ya no las muestra). [songs] viene de
 * AlbumGrouper.looseGroups: clave de celda -> su única canción. Tocar abre
 * la ficha, mantener pulsado selecciona, igual que un álbum.
 */
@Composable
fun SongsTab(
    songs: Map<String, List<Song>>,
    selected: Set<String>,
    onToggle: (String) -> Unit,
    onOpen: (title: String, songs: List<Song>, origin: CoverOrigin) -> Unit,
    modifier: Modifier = Modifier,
    columnsSetting: Int? = null,
    artVersion: Int = 0,
    coversReady: Boolean = true,
    playingKey: String? = null,
    bottomContentPadding: Dp = 12.dp,
) {
    if (songs.isEmpty()) {
        Box(modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("No hay canciones sueltas", color = EighthTheme.TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    "Aquí salen los singles y las canciones sin álbum. Las de tus álbumes están en Álbumes.",
                    color = EighthTheme.TextSecondary,
                    fontSize = 14.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
        }
        return
    }
    val titleOf = { key: String -> songs[key]?.firstOrNull()?.displayTitle ?: key }
    AlbumGrid(
        grouped = songs,
        sortedAlbumKeys = songs.keys.toList(),
        selectedAlbums = selected,
        isReordering = false,
        onToggleAlbum = onToggle,
        onOpenDetails = { key, list, origin -> onOpen(titleOf(key), list, origin) },
        onReorder = {},
        columnsSetting = columnsSetting,
        artVersion = artVersion,
        coversReady = coversReady,
        bottomContentPadding = bottomContentPadding,
        playingAlbumKey = playingKey,
        labelOf = titleOf,
        modifier = modifier,
    )
}
