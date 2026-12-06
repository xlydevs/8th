package com.xly.u_8th

import com.xly.u_8th.auto.AutoLibrary
import com.xly.u_8th.domain.Playlist
import com.xly.u_8th.domain.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoLibraryTest {

    private val songs = listOf(
        Song(path = "/m/a1", title = "Uno", artist = "Ana", album = "Disco", trackNumber = 1),
        Song(path = "/m/a2", title = "Dos", artist = "Ana feat. Bea", album = "Disco", trackNumber = 2),
        Song(path = "/m/s", title = "Single", artist = "Bea", album = "Single"),
        Song(path = "/m/u", title = "Ábaco", artist = "Bea"),
    )
    private val library = AutoLibrary(songs, playlists = listOf(Playlist("p1", "Favs", listOf("/m/s", "/m/a2", "/gone"))))

    @Test
    fun `root has the four tabs`() {
        val root = library.children(AutoLibrary.ROOT)!!
        assertEquals(listOf("Álbumes", "Canciones", "Playlists", "Artistas"), root.map { it.title })
        assertTrue(root.all { it.browsable && !it.playable })
    }

    @Test
    fun `albums tab has shuffle first and no singles`() {
        val albums = library.children(AutoLibrary.ALBUMS)!!
        assertEquals(AutoLibrary.SHUFFLE_ALL, albums.first().id)
        assertEquals(listOf("Disco"), albums.drop(1).map { it.title })
        assertEquals("Ana", albums[1].subtitle)
    }

    @Test
    fun `songs tab lists loose songs by title`() {
        val loose = library.children(AutoLibrary.SONGS)!!
        assertEquals(listOf("Ábaco", "Single"), loose.map { it.title })
        assertTrue(loose.all { it.playable && it.artSong != null })
    }

    @Test
    fun `tapping a song plays its container from it`() {
        val track = library.children(AutoLibrary.ALBUM + "Disco")!![1]
        val queue = library.queueFor(track.id)!!
        assertEquals(listOf("/m/a1", "/m/a2"), queue.songs.map { it.path })
        assertEquals(1, queue.index)
        assertEquals("Disco", queue.label)

        val single = library.children(AutoLibrary.SONGS)!!.last()
        val songsQueue = library.queueFor(single.id)!!
        assertEquals(listOf("/m/u", "/m/s"), songsQueue.songs.map { it.path })
        assertEquals(1, songsQueue.index)
    }

    @Test
    fun `playlists skip missing songs and keep their order`() {
        val p = library.children(AutoLibrary.PLAYLISTS)!!.single()
        assertEquals("2 canciones", p.subtitle)
        val tracks = library.children(p.id)!!
        assertEquals(listOf("Single", "Dos"), tracks.map { it.title })
        assertEquals("Favs", library.queueFor(tracks[0].id)!!.label)
    }

    @Test
    fun `artist page shows albums then loose songs`() {
        val bea = library.children(AutoLibrary.ARTISTS)!!.single { it.title == "Bea" }
        val items = library.children(bea.id)!!
        // Bea no tiene álbumes propios ("Disco" es de Ana): todo son canciones.
        assertTrue(items.all { it.playable })
        assertEquals(3, items.size)
        val ana = library.children(AutoLibrary.ARTIST + "Ana")!!
        assertEquals("Disco", ana.first().title)
        assertTrue(ana.first().browsable)
    }

    @Test
    fun `shuffle all covers the whole library`() {
        val q = library.queueFor(AutoLibrary.SHUFFLE_ALL)!!
        assertTrue(q.shuffled)
        assertEquals(songs.map { it.path }.toSet(), q.songs.map { it.path }.toSet())
    }

    @Test
    fun `search finds songs ignoring accents and plays them with their album`() {
        val hits = library.search("abaco")
        assertEquals("Ábaco", hits.single().title)
        val q = library.queueForSearch("dos")!!
        assertEquals("Disco", q.label)
        assertEquals(1, q.index)
        assertTrue(library.queueForSearch("")!!.shuffled)
        assertNull(library.queueForSearch("zzz"))
    }

    @Test
    fun `unknown ids resolve to nothing and known ones round trip`() {
        assertNull(library.children("nope"))
        assertNull(library.queueFor(AutoLibrary.ALBUM + "Nope"))
        val track = library.children(AutoLibrary.ALBUM + "Disco")!!.first()
        assertEquals(track, library.node(track.id)?.copy(subtitle = track.subtitle))
        assertNotNull(library.node(AutoLibrary.ALBUM + "Disco"))
        assertNotNull(library.node(AutoLibrary.ARTIST + "Ana"))
    }
}
