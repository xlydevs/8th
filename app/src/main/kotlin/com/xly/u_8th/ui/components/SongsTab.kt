package com.xly.u_8th.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Shuffle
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
 * Pestaña "Canciones": singles y canciones sin álbum (las de un álbum con
 * más temas ya están en la pestaña Álbumes). Tocar una suena la lista
 * desde ella.
 */
@Composable
fun SongsTab(
    songs: List<Song>,
    currentSongUri: String?,
    onPlay: (index: Int) -> Unit,
    onShuffle: () -> Unit,
    onAddToNext: (Song) -> Unit,
    onAddToEnd: (Song) -> Unit,
    onAddToPlaylist: (Song) -> Unit,
    modifier: Modifier = Modifier,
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
    LazyColumn(
        modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = bottomContentPadding),
    ) {
        item(key = "head") {
            Row(
                Modifier.fillMaxWidth().padding(start = 4.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    if (songs.size == 1) "1 canción" else "${songs.size} canciones",
                    color = EighthTheme.TextSecondary,
                    fontSize = 13.sp,
                )
                PillButton("Aleatorio", onShuffle, icon = Icons.Rounded.Shuffle)
            }
        }
        itemsIndexed(songs, key = { _, song -> song.path }) { index, song ->
            SongTile(
                song = song,
                isCurrent = currentSongUri != null && currentSongUri == song.playUri,
                onTap = { onPlay(index) },
                onAddToNext = { onAddToNext(song) },
                onAddToEnd = { onAddToEnd(song) },
                onAddToPlaylist = { onAddToPlaylist(song) },
            )
        }
    }
}
