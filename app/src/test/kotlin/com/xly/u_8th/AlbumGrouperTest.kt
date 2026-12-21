package com.xly.u_8th

import com.xly.u_8th.data.AlbumGrouper
import com.xly.u_8th.domain.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AlbumGrouperTest {

    @Test
    fun `loose songs are singles and untagged songs, never album tracks`() {
        val songs = listOf(
            song("a1.mp3", album = "Album", track = 1, title = "Uno"),
            song("a2.mp3", album = "Album", track = 2, title = "Dos"),
            song("s.mp3", album = "Single", title = "Zeta"),
            song("u1.mp3", album = null, title = "Ábaco"),
            song("u2.mp3", album = null, title = "beta"),
        )
        val loose = AlbumGrouper.looseSongs(AlbumGrouper.groupByAlbum(songs))
        assertEquals(listOf("u1.mp3", "u2.mp3", "s.mp3"), loose.map { it.path })
    }

    @Test
    fun `album keys skip loose groups and loose keys resolve to one song`() {
        val songs = listOf(
            song("a1.mp3", album = "Album", track = 1, title = "Uno"),
            song("a2.mp3", album = "Album", track = 2, title = "Dos"),
            song("s.mp3", album = "Single", title = "Zeta"),
            song("u1.mp3", album = null, title = "Ábaco"),
            song("u2.mp3", album = null, title = "beta"),
        )
        val grouped = AlbumGrouper.groupByAlbum(songs)
        val sorted = AlbumGrouper.sortedAlbumKeys(grouped, emptyList())
        assertEquals(listOf("Album"), AlbumGrouper.albumKeys(sorted, grouped))

        val loose = AlbumGrouper.looseGroups(grouped)
        assertEquals(listOf("u1.mp3", "u2.mp3", "s.mp3"), loose.values.map { it.single().path })
        // El single conserva la clave de su álbum; las sin etiqueta tienen la suya.
        assertTrue("Single" in loose.keys)
        for ((key, list) in loose) assertEquals(list, AlbumGrouper.songsOfKey(grouped, key))
        assertEquals(grouped["Album"], AlbumGrouper.songsOfKey(grouped, "Album"))
    }

    @Test
    fun `groups by album and sorts by track`() {
        val songs = listOf(
            song("c.mp3", album = "Album B", track = 2, title = "B"),
            song("b.mp3", album = "Album B", track = 1, title = "A"),
            song("a.mp3", album = "Album A", track = 1, title = "A"),
            song("d.mp3", album = null, title = "Sin album"),
        )
        val grouped = AlbumGrouper.groupByAlbum(songs)
        assertEquals(listOf("Album A", "Album B", "Desconocido"), grouped.keys.toList())
        assertEquals(listOf(1, 2), grouped["Album B"]!!.map { it.trackNumber })
    }

    @Test
    fun `sorts alphabetically with Desconocido last`() {
        val songs = listOf(
            song("1.mp3", album = "Zebra"),
            song("2.mp3", album = "Alpha"),
            song("3.mp3", album = null),
        )
        val grouped = AlbumGrouper.groupByAlbum(songs)
        assertEquals(listOf("Alpha", "Zebra", "Desconocido"), grouped.keys.toList())
    }

    @Test
    fun `title breaks track ties`() {
        val songs = listOf(
            song("z.mp3", album = "X", track = 1, title = "Zeta"),
            song("a.mp3", album = "X", track = 1, title = "Alpha"),
        )
        val grouped = AlbumGrouper.groupByAlbum(songs)
        assertEquals("Alpha", grouped["X"]!![0].title)
    }

    @Test
    fun `greatest hits of two artists do not merge`() {
        val songs = listOf(
            song("q.mp3", album = "Greatest Hits", artist = "Queen"),
            song("ab.mp3", album = "Greatest Hits", artist = "ABBA"),
        )
        val grouped = AlbumGrouper.groupByAlbum(songs)
        assertEquals(2, grouped.size)
    }

    @Test
    fun `feats of the same album do not fragment it`() {
        val songs = listOf(
            song("1.mp3", album = "Recovery", artist = "Eminem"),
            song("2.mp3", album = "Recovery", artist = "Eminem feat. Rihanna"),
            song("3.mp3", album = "Recovery", artist = "Eminem"),
        )
        val grouped = AlbumGrouper.groupByAlbum(songs)
        assertEquals(1, grouped.size)
        assertEquals(3, grouped["Recovery"]!!.size)
    }

    @Test
    fun `same name different artists splits with artist suffix`() {
        val songs = listOf(
            song("q.mp3", album = "Hits", artist = "Queen"),
            song("ab.mp3", album = "Hits", artist = "ABBA"),
        )
        val grouped = AlbumGrouper.groupByAlbum(songs)
        assertEquals(2, grouped.size)
        assertEquals(1, grouped.values.first().size)
    }

    @Test
    fun `sortedAlbumKeys respects order and appends the rest`() {
        val grouped = linkedMapOf(
            "A" to emptyList<Song>(),
            "B" to emptyList(),
            "C" to emptyList(),
        )
        assertEquals(listOf("C", "A", "B"), AlbumGrouper.sortedAlbumKeys(grouped, listOf("C", "A")))
    }

    @Test
    fun `sortedAlbumKeys ignores unknown entries in order`() {
        val grouped = linkedMapOf(
            "A" to emptyList<Song>(),
            "B" to emptyList(),
        )
        assertEquals(listOf("A", "B"), AlbumGrouper.sortedAlbumKeys(grouped, listOf("X", "A")))
    }

    @Test
    fun `resolveTrack uses trackNumber then title digits then 999`() {
        assertEquals(5, AlbumGrouper.resolveTrack(song("a.mp3", track = 5, title = "10 Otro")))
        assertEquals(3, AlbumGrouper.resolveTrack(song("a.mp3", title = "03 - Intro")))
        assertEquals(999, AlbumGrouper.resolveTrack(song("a.mp3", title = "Intro")))
        assertEquals(7, AlbumGrouper.resolveTrack(song("/music/07_track.mp3")))
    }

    @Test
    fun `unbalanced same-name album keeps strict majority as one album`() {
        val tracks = listOf(
            song("1.mp3", album = "Live", artist = "A", track = 1),
            song("2.mp3", album = "Live", artist = "A", track = 2),
            song("3.mp3", album = "Live", artist = "A", track = 3),
            song("4.mp3", album = "Live", artist = "B", track = 4),
        )
        val grouped = AlbumGrouper.groupByAlbum(tracks)
        assertEquals(1, grouped.size)
        assertEquals("Live", grouped.keys.single())
    }

    @Test
    fun `unbalanced majority does not swallow a different real album`() {
        val tracks = listOf(
            song("1.mp3", album = "Hits", artist = "A", track = 1),
            song("2.mp3", album = "Hits", artist = "A", track = 2),
            song("3.mp3", album = "Hits", artist = "A", track = 3),
            song("4.mp3", album = "Hits", artist = "B", track = 1),
            song("5.mp3", album = "Hits", artist = "B", track = 2),
        )
        val grouped = AlbumGrouper.groupByAlbum(tracks)
        assertEquals(2, grouped.size)
        assertTrue(grouped.keys.any { it.startsWith("Hits — A") })
        assertTrue(grouped.keys.any { it.startsWith("Hits — B") })
    }

    @Test
    fun `compilation folder with complete track numbers stays one album`() {
        val tracks = (1..4).map { i ->
            Song(
                path = "/music/Comp/$i.mp3",
                contentUri = "/music/Comp/$i.mp3",
                filePath = "/music/Comp/$i.mp3",
                album = "Now That's What I Call Music",
                artist = if (i % 2 == 0) "Artist B" else "Artist A",
                trackNumber = i,
            )
        }
        val grouped = AlbumGrouper.groupByAlbum(tracks)
        assertEquals(1, grouped.size)
        assertEquals(4, grouped.values.single().size)
    }

    @Test
    fun `tie without majority splits even with many artists`() {
        val tracks = listOf(
            song("1.mp3", album = "Split", artist = "A", track = 1),
            song("2.mp3", album = "Split", artist = "A", track = 2),
            song("3.mp3", album = "Split", artist = "B", track = 1),
            song("4.mp3", album = "Split", artist = "B", track = 2),
            song("5.mp3", album = "Split", artist = "C", track = 1),
        )
        val grouped = AlbumGrouper.groupByAlbum(tracks)
        assertEquals(3, grouped.size)
    }

    private fun song(
        path: String,
        album: String? = null,
        artist: String? = null,
        track: Int? = null,
        title: String? = null,
    ): Song = Song(
        path = path,
        contentUri = path,
        title = title,
        artist = artist,
        album = album,
        trackNumber = track,
    )

    @Test
    fun `album sorts put missing data last`() {
        fun s(p: String, album: String, artist: String?, year: Int?, added: Long?) =
            Song(p, title = p, album = album, artist = artist, year = year, addedAtMs = added)
        val grouped = linkedMapOf(
            "Zeta" to listOf(s("1", "Zeta", "Ábaco", 2001, 5)),
            "alfa" to listOf(s("2", "alfa", "beta", null, null)),
            "Medio" to listOf(s("3", "Medio", "abaco", 1999, 9)),
            "Sin" to listOf(s("4", "Sin", null, 2020, 1)),
        )
        fun by(sort: com.xly.u_8th.domain.AlbumSort) = AlbumGrouper.sortedAlbumKeys(grouped, listOf("Sin"), sort)
        assertEquals(listOf("Sin", "Zeta", "alfa", "Medio"), by(com.xly.u_8th.domain.AlbumSort.MANUAL))
        assertEquals(listOf("alfa", "Medio", "Sin", "Zeta"), by(com.xly.u_8th.domain.AlbumSort.NAME))
        assertEquals(listOf("Medio", "Zeta", "alfa", "Sin"), by(com.xly.u_8th.domain.AlbumSort.ARTIST))
        assertEquals(listOf("Sin", "Zeta", "Medio", "alfa"), by(com.xly.u_8th.domain.AlbumSort.YEAR))
        assertEquals(listOf("Medio", "Zeta", "Sin", "alfa"), by(com.xly.u_8th.domain.AlbumSort.ADDED))
    }
}
