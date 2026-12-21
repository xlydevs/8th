package com.xly.u_8th.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xly.u_8th.ui.ArtistHit
import com.xly.u_8th.ui.LibrarySearch
import com.xly.u_8th.ui.theme.EighthTheme

/**
 * Pestaña Artistas: fotos redondas (la portada de su primer álbum). Arriba
 * los que tienen álbumes; debajo, quienes solo salen en colaboraciones o
 * canciones sueltas, que suelen ser muchos más.
 */
@Composable
fun ArtistsTab(
    artists: List<ArtistHit>,
    coverOf: (String?) -> ByteArray?,
    onOpen: (ArtistHit) -> Unit,
    modifier: Modifier = Modifier,
    sidePadding: Dp = 16.dp,
    topPadding: Dp = 8.dp,
    bottomContentPadding: Dp = 12.dp,
    header: (@Composable () -> Unit)? = null,
) {
    val (main, others) = remember(artists) { artists.partition { it.albumCount > 0 } }
    BoxWithConstraints(modifier.fillMaxSize()) {
        val columns = ((maxWidth - sidePadding * 2) / 124.dp).toInt().coerceAtLeast(3)
        val cell = (maxWidth - sidePadding * 2 - 14.dp * (columns - 1)) / columns
        LazyVerticalGrid(
            columns = GridCells.Fixed(columns),
            contentPadding = PaddingValues(start = sidePadding, end = sidePadding, top = topPadding, bottom = bottomContentPadding),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            if (header != null) item(key = "head", span = { GridItemSpan(maxLineSpan) }) { header() }
            items(main, key = { it.key }) { ArtistCell(it, coverOf(it.coverAlbumKey), cell) { onOpen(it) } }
            if (others.isNotEmpty()) {
                if (main.isNotEmpty()) {
                    item(key = "h:others", span = { GridItemSpan(maxLineSpan) }) {
                        SectionHeading("Colaboraciones y canciones sueltas", Modifier.padding(top = 10.dp))
                    }
                }
                items(others, key = { it.key }) { ArtistCell(it, coverOf(it.coverAlbumKey), cell) { onOpen(it) } }
            }
        }
    }
}

@Composable
private fun ArtistCell(artist: ArtistHit, art: ByteArray?, size: Dp, onClick: () -> Unit) {
    Column(
        Modifier.pressClickable(pressedScale = 0.95f, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(1f).clip(CircleShape).background(EighthTheme.GlassSurfaceLight),
            contentAlignment = Alignment.Center,
        ) {
            val photo = rememberArtBitmap(art, size)
            if (photo != null) {
                Image(photo, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            } else {
                Icon(Icons.Rounded.Person, null, tint = EighthTheme.TextTertiary, modifier = Modifier.size(size * 0.4f))
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            artist.name,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = (-0.2).sp,
            color = EighthTheme.TextPrimary,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            // En la celda no caben álbumes y canciones: lo que más dice.
            if (artist.albumCount > 0) LibrarySearch.artistCountLabel(artist.albumCount, 0) else LibrarySearch.artistCountLabel(0, artist.songCount),
            fontSize = 11.5.sp,
            color = EighthTheme.TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Título de sección dentro de una pestaña, con explicación opcional. */
@Composable
fun SectionHeading(title: String, modifier: Modifier = Modifier, detail: String? = null) {
    Column(modifier) {
        Text(
            title,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.4).sp,
            color = EighthTheme.TextPrimary,
        )
        if (detail != null) Text(detail, fontSize = 12.5.sp, color = EighthTheme.TextSecondary)
    }
}
