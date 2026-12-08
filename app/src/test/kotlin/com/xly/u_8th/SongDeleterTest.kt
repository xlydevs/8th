package com.xly.u_8th

import com.xly.u_8th.data.isInsideTree
import com.xly.u_8th.data.primaryDocumentId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SongDeleterTest {

    @Test
    fun `internal storage paths map to externalstorage document ids`() {
        assertEquals("primary:Music/A/b.mp3", primaryDocumentId("/storage/emulated/0/Music/A/b.mp3"))
        assertEquals("primary:Music/b.mp3", primaryDocumentId("/sdcard/Music/b.mp3"))
        assertEquals("primary:Music/b.mp3", primaryDocumentId("/storage/self/primary/Music/b.mp3"))
    }

    @Test
    fun `sd card and unknown paths have no document id`() {
        assertNull(primaryDocumentId("/storage/1234-ABCD/Music/b.mp3"))
        assertNull(primaryDocumentId("relative/b.mp3"))
    }

    @Test
    fun `documents must hang from the tree`() {
        assertTrue(isInsideTree("primary:Music", "primary:Music/A/b.mp3"))
        assertTrue(isInsideTree("primary:", "primary:Download/b.mp3"))
        assertFalse(isInsideTree("primary:Music", "primary:Musica/b.mp3"))
        assertFalse(isInsideTree("primary:Music", "primary:Download/b.mp3"))
    }
}
