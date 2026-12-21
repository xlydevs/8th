package com.xly.u_8th

import com.xly.u_8th.data.PlaylistStore
import com.xly.u_8th.domain.Playlist
import com.xly.u_8th.domain.PlaylistEdits
import org.junit.Assert.assertEquals
import org.junit.Test

class PlaylistEditsTest {

    private val base = listOf(Playlist("a", "A", listOf("1", "2", "3")), Playlist("b", "B", listOf("2")))

    @Test
    fun `reorder keeps songs it was not told about at the end`() {
        val r = PlaylistEdits.reorder(base, "a", listOf("3", "9", "1"))
        assertEquals(listOf("3", "1", "2"), r[0].songPaths)
        assertEquals(base[1], r[1])
    }

    @Test
    fun `remove everywhere and blank rename`() {
        val r = PlaylistEdits.removeEverywhere(base, listOf("2"))
        assertEquals(listOf("1", "3"), r[0].songPaths)
        assertEquals(emptyList<String>(), r[1].songPaths)
        assertEquals(base, PlaylistEdits.rename(base, "a", " \n "))
    }

    @Test
    fun `move clamps the target position`() {
        assertEquals(listOf("b", "a"), PlaylistEdits.move(base, "a", 99).map { it.id })
        assertEquals(base, PlaylistEdits.move(base, "zz", 0))
    }

    @Test
    fun `store persists only real changes`() {
        val saved = mutableListOf<List<Playlist>>()
        val store = PlaylistStore(base) { saved += it }
        store.update { PlaylistEdits.add(it, "b", listOf("2")) }
        assertEquals(0, saved.size)
        store.update { PlaylistEdits.delete(it, "b") }
        assertEquals(listOf("a"), saved.single().map { it.id })
        assertEquals(saved.single(), store.playlists.value)
    }

    @Test
    fun `favorites are created first and toggled at the top`() {
        val base = listOf(Playlist("p", "Otra", listOf("x")))
        val one = PlaylistEdits.toggleFavorite(base, "a")
        assertEquals(listOf(PlaylistEdits.FAVORITES_ID, "p"), one.map { it.id })
        val two = PlaylistEdits.toggleFavorite(one, "b")
        assertEquals(listOf("b", "a"), two.first().songPaths)
        assertEquals(listOf("b"), PlaylistEdits.toggleFavorite(two, "a").first().songPaths)
    }
}
