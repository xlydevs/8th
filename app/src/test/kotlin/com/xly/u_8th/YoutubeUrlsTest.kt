package com.xly.u_8th

import com.xly.u_8th.download.YoutubeUrls
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class YoutubeUrlsTest {

    @Test
    fun extractsYoutubeLinkFromSharedText() {
        assertEquals("https://youtu.be/abc123", YoutubeUrls.extract("Mira esto https://youtu.be/abc123"))
        assertEquals(
            "https://music.youtube.com/watch?v=abc&si=x",
            YoutubeUrls.extract("https://music.youtube.com/watch?v=abc&si=x"),
        )
    }

    @Test
    fun rejectsOtherSites() {
        assertNull(YoutubeUrls.extract("https://open.spotify.com/track/123"))
        assertNull(YoutubeUrls.extract("https://notyoutube.com/watch?v=1"))
        assertNull(YoutubeUrls.extract("youtube.com/watch?v=1"))
        assertNull(YoutubeUrls.extract(""))
    }

    @Test
    fun singleTrackVsPlaylist() {
        assertTrue(YoutubeUrls.isSingleTrack("https://music.youtube.com/watch?v=abc&list=RDAMVMabc"))
        assertTrue(YoutubeUrls.isSingleTrack("https://youtu.be/abc?list=PL1"))
        assertFalse(YoutubeUrls.isSingleTrack("https://music.youtube.com/playlist?list=OLAK5uy_xyz"))
        assertFalse(YoutubeUrls.isSingleTrack("https://www.youtube.com/playlist?list=PL123"))
        assertTrue(YoutubeUrls.isMusicAlbum("https://music.youtube.com/playlist?list=OLAK5uy_xyz"))
    }
}
