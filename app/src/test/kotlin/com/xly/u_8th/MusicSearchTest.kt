package com.xly.u_8th

import com.xly.u_8th.download.MusicSearch
import com.xly.u_8th.download.SearchKind
import com.xly.u_8th.download.YoutubeUrls
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MusicSearchTest {

    private fun fixture(name: String) =
        JSONObject(javaClass.classLoader!!.getResource("ytmusic_search_$name.json")!!.readText())

    @Test
    fun parsesSongs() {
        val songs = MusicSearch.parse(fixture("songs"), SearchKind.SONGS)
        assertEquals(3, songs.size)
        val first = songs[0]
        assertEquals("zKSsP2084nU", first.id)
        assertEquals("Give Life Back to Music", first.title)
        assertEquals("Daft Punk", first.artist)
        assertEquals("Random Access Memories", first.album)
        assertEquals("4:36", first.detail)
        assertTrue(first.thumbnail!!.contains("=w226-h226"))
        assertEquals("https://music.youtube.com/watch?v=zKSsP2084nU", first.url)
        assertTrue(YoutubeUrls.isSingleTrack(first.url))
    }

    @Test
    fun parsesAlbums() {
        val albums = MusicSearch.parse(fixture("albums"), SearchKind.ALBUMS)
        assertEquals(3, albums.size)
        val first = albums[0]
        assertEquals("OLAK5uy_mz6eafmqdRHSaR4IwG0ll6J6rgv0_ZpGw", first.id)
        assertEquals("Discovery", first.title)
        assertEquals("Daft Punk", first.artist)
        assertEquals("2001", first.detail)
        assertFalse(YoutubeUrls.isSingleTrack(first.url))
        assertTrue(YoutubeUrls.isMusicAlbum(first.url))
        assertEquals("Electric Light Orchestra", albums[2].artist)
    }

    @Test
    fun unknownShapeGivesNoResults() {
        assertEquals(0, MusicSearch.parse(JSONObject("{}"), SearchKind.SONGS).size)
    }
}

class LibraryMatchTest {

    @Test
    fun ignoresVersionSuffixesAndFeaturedArtists() {
        val lib = com.xly.u_8th.download.LibraryMatch.key("One More Time", "Daft Punk")
        assertEquals(lib, com.xly.u_8th.download.LibraryMatch.key("One More Time (Radio Edit)", "Daft Punk"))
        assertEquals(lib, com.xly.u_8th.download.LibraryMatch.key("One More Time - Remastered 2011", "Daft Punk, Romanthony"))
        assertEquals(lib, com.xly.u_8th.download.LibraryMatch.key("one more time", "DAFT PUNK feat. Romanthony"))
        assertFalse(lib == com.xly.u_8th.download.LibraryMatch.key("One More Time", "Britney Spears"))
    }
}
