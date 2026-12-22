package com.xly.u_8th.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xly.u_8th.data.Artists
import com.xly.u_8th.domain.LibraryInsights
import com.xly.u_8th.domain.ListeningStats
import com.xly.u_8th.domain.Song
import com.xly.u_8th.ui.theme.EighthTheme
import com.xly.u_8th.ui.theme.animatedAura
import com.xly.u_8th.util.AppStrings

/**
 * Pestaña Inicio: lo que apetece poner ahora, sacado del historial del
 * teléfono. Las secciones sin nada que enseñar no salen.
 */
@Composable
fun HomeTab(
    insights: LibraryInsights,
    monthStats: ListeningStats,
    grouped: Map<String, List<Song>>,
    songsByPath: Map<String, Song>,
    playingAlbumKey: String?,
    currentSongUri: String?,
    onOpenAlbum: (String, List<Song>) -> Unit,
    onPlaySongs: (label: String, songs: List<Song>, index: Int) -> Unit,
    onOpenStats: () -> Unit,
    modifier: Modifier = Modifier,
    sidePadding: Dp = 16.dp,
    topPadding: Dp = 8.dp,
    bottomContentPadding: Dp = 12.dp,
) {
    val topSongs = remember(insights, System.identityHashCode(songsByPath)) { insights.topSongs.mapNotNull { songsByPath[it] } }
    LazyColumn(
        modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = bottomContentPadding),
    ) {
        // Siempre el primero: la lista se ancla a su primer elemento, y sin
        // este una sección que llega después quedaba escondida por arriba.
        item(key = "top") { Spacer(Modifier.height(topPadding)) }
        albums("recent", "Seguir escuchando", null, insights.recentAlbums, grouped, playingAlbumKey, sidePadding, onOpenAlbum)
        item(key = "stats") {
            StatsCard(monthStats, onOpenStats, Modifier.padding(start = sidePadding, end = sidePadding, bottom = 26.dp))
        }
        if (topSongs.isNotEmpty()) {
            item(key = "h:top") {
                SectionHeading(
                    TOP_LABEL,
                    Modifier.padding(start = sidePadding, end = sidePadding, bottom = 8.dp),
                    detail = "En los últimos tres meses",
                )
            }
            items(topSongs.size, key = { "s:" + topSongs[it].path }) { i ->
                val song = topSongs[i]
                TopSongRow(
                    song = song,
                    isCurrent = currentSongUri != null && currentSongUri == song.playUri,
                    onClick = { onPlaySongs(TOP_LABEL, topSongs, i) },
                    modifier = Modifier.padding(horizontal = sidePadding - 8.dp),
                )
            }
            item(key = "f:top") { Spacer(Modifier.height(22.dp)) }
        }
        albums("added", "Añadido hace poco", null, insights.addedAlbums, grouped, playingAlbumKey, sidePadding, onOpenAlbum)
        albums(
            "forgotten", "Hace tiempo que no escuchas", "Sonaban mucho y llevan más de mes y medio parados",
            insights.forgottenAlbums, grouped, playingAlbumKey, sidePadding, onOpenAlbum,
        )
    }
}

private const val TOP_LABEL = "Lo más escuchado"
private val COVER = 136.dp

private fun LazyListScope.albums(
    id: String,
    title: String,
    detail: String?,
    keys: List<String>,
    grouped: Map<String, List<Song>>,
    playingAlbumKey: String?,
    sidePadding: Dp,
    onOpen: (String, List<Song>) -> Unit,
) {
    val present = keys.filter { it in grouped }
    if (present.isEmpty()) return
    item(key = id) {
        Column(Modifier.padding(bottom = 26.dp)) {
            SectionHeading(title, Modifier.padding(start = sidePadding, end = sidePadding, bottom = 12.dp), detail)
            LazyRow(
                contentPadding = PaddingValues(horizontal = sidePadding),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(present, key = { it }) { key ->
                    val songs = grouped[key].orEmpty()
                    AlbumCard(key, songs, playing = key == playingAlbumKey) { onOpen(key, songs) }
                }
            }
        }
    }
}

@Composable
private fun AlbumCard(title: String, songs: List<Song>, playing: Boolean, onClick: () -> Unit) {
    val accent = EighthTheme.accent(animatedAura())
    Column(Modifier.width(COVER).pressClickable(pressedScale = 0.96f, onClick = onClick)) {
        Box(
            Modifier.size(COVER).clip(RoundedCornerShape(EighthTheme.RadiusM)).background(EighthTheme.GlassSurfaceLight),
            contentAlignment = Alignment.Center,
        ) {
            val art = rememberArtBitmap(songs.firstOrNull { it.albumArt != null }?.albumArt, COVER)
            if (art != null) {
                Image(art, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            } else {
                Icon(Icons.Rounded.Album, null, tint = EighthTheme.TextTertiary, modifier = Modifier.size(40.dp))
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            title,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = (-0.2).sp,
            color = if (playing) accent else EighthTheme.TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            remember(songs) { Artists.albumArtistFor(songs) } ?: AppStrings.UNKNOWN,
            fontSize = 12.sp,
            color = EighthTheme.TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun TopSongRow(song: Song, isCurrent: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val accent = EighthTheme.accent(animatedAura())
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(EighthTheme.RadiusM))
            .clickable(onClick = onClick)
            .heightIn(min = 56.dp)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SongArtThumb(song, isCurrent = isCurrent, size = 44.dp, radius = EighthTheme.RadiusS)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                song.displayTitle,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = (-0.2).sp,
                color = if (isCurrent) accent else EighthTheme.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                song.artist ?: song.album ?: AppStrings.UNKNOWN,
                fontSize = 12.sp,
                color = EighthTheme.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Resumen del mes; lleva a las estadísticas completas. */
@Composable
private fun StatsCard(stats: ListeningStats, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val accent = EighthTheme.accent(animatedAura())
    Row(
        modifier
            .fillMaxWidth()
            .pressClickable(pressedScale = 0.98f, onClick = onClick)
            .clip(RoundedCornerShape(EighthTheme.RadiusL))
            .background(Color.White.copy(alpha = 0.06f))
            .padding(horizontal = 14.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TintedIconBadge(Icons.Rounded.BarChart, accent)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                if (stats.isEmpty) "Tus estadísticas" else "${formatListLength(stats.listenedMs)} este mes",
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = (-0.3).sp,
                color = EighthTheme.TextPrimary,
            )
            val artist = stats.artists.firstOrNull()?.name
            Text(
                when {
                    stats.isEmpty -> "Se llenan solas según escuchas"
                    artist != null -> "Sobre todo, $artist"
                    else -> "Ver tus estadísticas"
                },
                fontSize = 13.sp,
                color = EighthTheme.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(Icons.Rounded.ChevronRight, null, tint = EighthTheme.TextTertiary, modifier = Modifier.size(20.dp))
    }
}
