package com.xly.u_8th

import com.xly.u_8th.data.CoverChange
import com.xly.u_8th.data.TagChanges
import com.xly.u_8th.data.TagField
import com.xly.u_8th.data.jpegSize
import com.xly.u_8th.data.supportsCover
import com.xly.u_8th.data.supportsTags
import com.xly.u_8th.data.writeTags
import org.jaudiotagger.audio.AudioFileIO
import org.jaudiotagger.tag.FieldKey
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class TagEditorTest {

    @get:Rule
    val tmp = TemporaryFolder()

    /** MP3 mínimo: frames MPEG-1 Layer III de 128 kbps a 44,1 kHz en silencio. */
    private fun silentMp3(): File {
        val frame = ByteArray(417).apply {
            this[0] = 0xFF.toByte(); this[1] = 0xFB.toByte(); this[2] = 0x90.toByte(); this[3] = 0x64
        }
        return tmp.newFile("song.mp3").apply { writeBytes(ByteArray(0).let { var b = it; repeat(40) { b += frame }; b }) }
    }

    /** JPEG falso pero con cabecera SOF0 válida de [w]x[h]. */
    private fun fakeJpeg(w: Int, h: Int) = byteArrayOf(
        0xFF.toByte(), 0xD8.toByte(),
        0xFF.toByte(), 0xE0.toByte(), 0x00, 0x04, 0x00, 0x00,
        0xFF.toByte(), 0xC0.toByte(), 0x00, 0x11, 0x08,
        (h shr 8).toByte(), h.toByte(), (w shr 8).toByte(), w.toByte(),
        0x03, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0,
        0xFF.toByte(), 0xD9.toByte(),
    )

    @Test
    fun `text edits are written and blank values clear the field`() {
        val file = silentMp3()
        writeTags(file, TagChanges(mapOf(TagField.TITLE to "Old", TagField.GENRE to "Rock")))
        writeTags(file, TagChanges(mapOf(TagField.TITLE to " New ", TagField.GENRE to "", TagField.TRACK to "7")))

        val tag = AudioFileIO.read(file).tag
        assertEquals("New", tag.getFirst(FieldKey.TITLE))
        assertEquals("", tag.getFirst(FieldKey.GENRE))
        assertEquals("7", tag.getFirst(FieldKey.TRACK))
    }

    @Test
    fun `a new cover replaces the old one and can be removed`() {
        val file = silentMp3()
        val jpeg = fakeJpeg(600, 600)
        writeTags(file, TagChanges(emptyMap(), CoverChange.Replace(fakeJpeg(10, 10))))
        writeTags(file, TagChanges(emptyMap(), CoverChange.Replace(jpeg)))

        val tag = AudioFileIO.read(file).tag
        assertEquals(1, tag.artworkList.size)
        assertArrayEquals(jpeg, tag.firstArtwork.binaryData)

        writeTags(file, TagChanges(emptyMap(), CoverChange.Remove))
        assertNull(AudioFileIO.read(file).tag.firstArtwork)
    }

    @Test
    fun `jpeg size comes from the frame header`() {
        assertEquals(640 to 360, jpegSize(fakeJpeg(640, 360)))
        assertNull(jpegSize(byteArrayOf(1, 2, 3, 4)))
    }

    @Test
    fun `tag and cover support by format`() {
        assertTrue(supportsTags("MP3"))
        assertTrue(supportsTags("wav"))
        assertFalse(supportsTags("opus"))
        assertTrue(supportsCover("flac"))
        assertTrue(supportsCover("ogg"))
        assertFalse(supportsCover("opus"))
        assertFalse(supportsCover("wav"))
    }
}
