package com.xly.u_8th

import com.xly.u_8th.data.AlbumGrouper
import com.xly.u_8th.data.CoverChange
import com.xly.u_8th.data.LOOSE_SONGS_TITLE
import com.xly.u_8th.data.TagChanges
import com.xly.u_8th.data.TagField
import com.xly.u_8th.data.liveAlbum
import com.xly.u_8th.data.withTags
import com.xly.u_8th.domain.Song
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LiveEditTest {

    private fun song(id: Int, album: String?, title: String = "T$id") =
        Song(path = "content://media/$id", title = title, artist = "A", album = album, trackNumber = id)

    private val disc = (1..3).map { song(it, "Disco") }

    @Test fun `la ficha sigue al album renombrado`() {
        val now = AlbumGrouper.groupByAlbum(disc.map { it.copy(album = "Otro") })
        assertEquals("Otro" to disc, liveAlbum("Disco", disc, now))
    }

    @Test fun `una cancion cambiada de album sale de la ficha`() {
        val now = AlbumGrouper.groupByAlbum(listOf(disc[0].copy(album = "Otro"), disc[1], disc[2]))
        assertEquals("Disco" to disc.drop(1), liveAlbum("Disco", disc, now))
    }

    @Test fun `la ficha trae los titulos nuevos`() {
        val now = AlbumGrouper.groupByAlbum(disc.map { it.copy(title = "N${it.trackNumber}") })
        assertEquals(listOf("N1", "N2", "N3"), liveAlbum("Disco", disc, now)!!.second.map { it.title })
    }

    @Test fun `una cancion suelta se titula como ella`() {
        val single = song(9, "Single")
        val now = AlbumGrouper.groupByAlbum(disc + single.copy(title = "Nuevo"))
        assertEquals("Nuevo", liveAlbum("T9", listOf(single), now)!!.first)
    }

    @Test fun `fuera de albumes conserva su titulo y sus canciones`() {
        val loose = listOf(song(8, "X"), song(9, "Y"))
        val now = AlbumGrouper.groupByAlbum(disc + loose)
        assertEquals(LOOSE_SONGS_TITLE to loose, liveAlbum(LOOSE_SONGS_TITLE, loose, now))
    }

    @Test fun `sin canciones no hay ficha`() {
        assertNull(liveAlbum("Disco", disc, emptyMap()))
    }

    @Test fun `solo cambian los campos editados`() {
        val before = disc[0].copy(trackNumber = 2005, year = 1999, albumArt = byteArrayOf(1))
        val after = before.withTags(TagChanges(mapOf(TagField.TITLE to " Hola ", TagField.TRACK to "7", TagField.ALBUM to "")))
        assertEquals("Hola", after.title)
        assertEquals(2007, after.trackNumber)
        assertNull(after.album)
        assertEquals("A", after.artist)
        assertEquals(1999, after.year)
        assertArrayEquals(byteArrayOf(1), after.albumArt)
        assertNull(before.withTags(TagChanges(emptyMap(), CoverChange.Remove)).albumArt)
    }
}
