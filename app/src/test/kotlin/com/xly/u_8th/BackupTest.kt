package com.xly.u_8th

import com.xly.u_8th.data.backup.BackupData
import com.xly.u_8th.data.backup.BackupFormatException
import com.xly.u_8th.data.backup.BackupInfo
import com.xly.u_8th.data.backup.BackupReader
import com.xly.u_8th.data.backup.BackupWriter
import com.xly.u_8th.data.backup.RestoreStash
import com.xly.u_8th.data.backup.SongMatcher
import com.xly.u_8th.data.backup.SongRef
import com.xly.u_8th.data.backup.markRestored
import com.xly.u_8th.data.backup.mergePlaylists
import com.xly.u_8th.data.backup.relinkPlaylists
import com.xly.u_8th.data.backup.safeMusicPath
import com.xly.u_8th.domain.Play
import com.xly.u_8th.domain.Playlist
import com.xly.u_8th.domain.Song
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class BackupTest {
    @get:Rule val tmp = TemporaryFolder()

    private val info = BackupInfo(1_700_000_000_000, plays = 1, playlists = 1, songs = 2, musicFiles = 1, musicBytes = 300_000)
    private val data = BackupData(
        plays = listOf(Play(5, 40_000, "content://a/1", "Canción", "Ñu", null, 180_000)),
        playlists = listOf(Playlist("pl1", "Mis cosas", listOf("content://a/1", "content://a/2"))),
        settings = mapOf("album_sort" to "YEAR"),
        albumOrder = listOf("Disco = 1", "Otro"),
        songs = listOf(
            SongRef("content://a/1", "Canción", "Ñu", null, 180_000, "Ñu/01.mp3", 300_000, "Ñu - Canción_1"),
            SongRef("content://a/2", "Dos"),
        ),
        covers = mapOf("pl1" to byteArrayOf(1, 2, 3)),
        lyrics = mapOf("Ñu - Canción_1" to "[00:01.00]Hola".toByteArray()),
    )
    private val music = ByteArray(300_000) { (it * 31).toByte() }

    private fun archive(): ByteArray = ByteArrayOutputStream().also { out ->
        BackupWriter(out).use { w ->
            w.writeData(info, data)
            w.writeMusic("Ñu/01.mp3", music.inputStream()) {}
        }
    }.toByteArray()

    @Test
    fun `lo exportado se lee igual, con su musica`() {
        BackupReader(archive().inputStream()).use { r ->
            assertEquals(info, r.readInfo())
            val back = r.readData()
            assertEquals(data.plays, back.plays)
            assertEquals(data.playlists, back.playlists)
            assertEquals(data.settings, back.settings)
            assertEquals(data.albumOrder, back.albumOrder)
            assertEquals(data.songs, back.songs)
            assertArrayEquals(byteArrayOf(1, 2, 3), back.covers["pl1"])
            assertEquals("[00:01.00]Hola", back.lyrics["Ñu - Canción_1"]!!.toString(Charsets.UTF_8))
            assertEquals("Ñu/01.mp3", r.nextMusic())
            val out = ByteArrayOutputStream()
            var bytes = 0
            r.copyMusic(out) { bytes += it }
            assertArrayEquals(music, out.toByteArray())
            assertEquals(music.size, bytes)
            assertNull(r.nextMusic())
        }
    }

    @Test
    fun `otro zip y un archivo cortado se rechazan`() {
        val other = ByteArrayOutputStream().also { o -> ZipOutputStream(o).use { it.putNextEntry(ZipEntry("foto.jpg")) } }.toByteArray()
        assertThrows(BackupFormatException::class.java) { BackupReader(other.inputStream()).readInfo() }
        assertThrows(BackupFormatException::class.java) { BackupReader("hola".byteInputStream()).readInfo() }
        assertThrows(IOException::class.java) {
            BackupReader(archive().copyOf(150_000).inputStream()).use { r ->
                r.readInfo()
                r.readData()
                r.nextMusic()
                r.copyMusic(null) {}
            }
        }
    }

    @Test
    fun `una copia de una version mas nueva lo dice`() {
        val newer = ByteArrayOutputStream().also { o ->
            ZipOutputStream(o).use {
                it.putNextEntry(ZipEntry("8th.txt"))
                it.write("format=2\n".toByteArray())
            }
        }.toByteArray()
        val e = assertThrows(BackupFormatException::class.java) { BackupReader(newer.inputStream()).readInfo() }
        assertTrue("más nueva" in e.message!!)
    }

    @Test
    fun `las rutas no se salen de la carpeta y solo llevan audio`() {
        assertEquals("A/B/01.mp3", safeMusicPath("/A//./B/01.mp3"))
        assertEquals("A_/que_.FLAC", safeMusicPath("A:/que?.FLAC"))
        assertNull(safeMusicPath("../../x.mp3"))
        assertNull(safeMusicPath("A\\..\\x.mp3"))
        assertNull(safeMusicPath("A/x.apk"))
        assertNull(safeMusicPath("A/.mp3"))
        assertNull(safeMusicPath(""))
        val long = safeMusicPath("a".repeat(400) + ".mp3")!!
        assertTrue(long.length <= 200 && long.endsWith(".mp3"))
        assertEquals(long, safeMusicPath(long))
    }

    private fun song(id: Int, title: String, artist: String?, album: String?, ms: Long, file: String) =
        Song(path = "content://b/$id", title = title, artist = artist, album = album, durationMs = ms, filePath = "/storage/emulated/0/Music/$file")

    @Test
    fun `reconoce las canciones por etiquetas, duracion y archivo`() {
        val m = SongMatcher(
            listOf(
                song(1, "Uno", "A", "X", 100_000, "uno.mp3"),
                song(2, "Uno", "A", "X", 200_000, "uno largo.mp3"),
                song(3, "Tres", "A", "Nuevo álbum", 90_000, "tres.mp3"),
                song(4, "Retitulada", "B", "Y", 80_000, "04.mp3"),
            ),
        )
        assertEquals("content://b/2", m.find(SongRef("p", "uno", "a", "x", 200_500))?.path)
        assertEquals("content://b/3", m.find(SongRef("p", "Tres", "A", "Viejo", 90_000))?.path)
        assertEquals("content://b/4", m.find(SongRef("p", "Antes", "B", "Y", 80_000, "disco/04.mp3"))?.path)
        assertNull(m.find(SongRef("p", "Antes", "B", "Y", 20_000, "disco/04.mp3")))
        assertTrue(m.has(SongRef("p", "Uno", "A", "X", 100_000)))
        assertFalse(m.has(SongRef("p", "Uno", "A", "X", 150_000)))
    }

    @Test
    fun `las listas se unen y se enlazan sin confundir identificadores`() {
        val here = listOf(Playlist("favorites", "Favoritos", listOf("content://a/1")))
        val merged = mergePlaylists(here, listOf(Playlist("favorites", "Favs", listOf("content://a/1", "content://a/2")), Playlist("pl", "L", listOf("content://a/2"))))
        // "content://a/1" de la copia no es la misma canción que la de aquí.
        assertEquals(listOf("content://a/1", "restored:content://a/1", "restored:content://a/2"), merged[0].songPaths)
        assertEquals("Favoritos", merged[0].name)
        val linked = relinkPlaylists(merged, mapOf(markRestored("content://a/1") to "content://a/1", markRestored("content://a/2") to "content://a/9"))
        assertEquals(listOf("content://a/1", "content://a/9"), linked[0].songPaths)
        assertEquals(listOf("content://a/9"), linked[1].songPaths)
        assertEquals("restored:x", markRestored(markRestored("x")))
    }

    @Test
    fun `lo pendiente aguanta hasta que aparece la cancion`() {
        val dir = tmp.root.resolve("restore")
        val stash = RestoreStash(dir)
        stash.add(data.songs, data.lyrics)
        val (one, two) = RestoreStash(dir).pending()
        assertEquals("restored:content://a/1", one.path)
        assertNotNull(stash.lyricsOf(one))
        stash.resolved(listOf(one))
        assertEquals(listOf(two), stash.pending())
        assertNull(stash.lyricsOf(one))
        stash.resolved(listOf(two))
        assertFalse(dir.exists())
    }
}
