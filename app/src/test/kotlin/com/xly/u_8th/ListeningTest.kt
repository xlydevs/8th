package com.xly.u_8th

import com.xly.u_8th.data.ListeningHistory
import com.xly.u_8th.domain.LibraryInsights
import com.xly.u_8th.domain.LibraryListening
import com.xly.u_8th.domain.ListenTracker
import com.xly.u_8th.domain.ListeningStats
import com.xly.u_8th.domain.Play
import com.xly.u_8th.domain.PlayCodec
import com.xly.u_8th.domain.Song
import com.xly.u_8th.domain.SongIndex
import com.xly.u_8th.domain.StatsPeriod
import com.xly.u_8th.domain.StatsRange
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ListeningTest {

    private val zone = ZoneId.of("Europe/Madrid")
    private fun at(y: Int, m: Int, d: Int, h: Int = 12) =
        LocalDateTime.of(y, m, d, h, 0).atZone(zone).toInstant().toEpochMilli()

    private fun play(at: Long, title: String, artist: String = "A", album: String = "X", ms: Long = 60_000, path: String = title) =
        Play(at, ms, path, title, artist, album, 200_000)

    // ---- ListenTracker ----

    private var clock = 0L
    private val out = LinkedHashMap<Long, Play>()
    private val tracker = ListenTracker({ clock }, { 1_000_000 + clock }) { out[it.startedAt] = it }
    private val a = Song("a", title = "a", durationMs = 200_000)
    private val b = Song("b", title = "b", durationMs = 200_000)

    @Test
    fun `measures sounding time without pauses`() {
        tracker.onSong(a)
        clock = 50_000 // en pausa: no cuenta
        tracker.onPlaying(true)
        clock += 20_000
        tracker.onPlaying(false)
        clock += 500_000
        tracker.onPlaying(true)
        clock += 15_000
        tracker.onSong(b)
        assertEquals(listOf(35_000L), out.values.map { it.listenedMs })
        assertTrue(out.values.single().counted)
        clock += 40_000
        tracker.onPlaying(false)
        assertEquals(listOf("a" to 35_000L, "b" to 40_000L), out.values.map { it.path to it.listenedMs })
    }

    @Test
    fun `skipped songs are not stored and queue edits do not split a play`() {
        tracker.onSong(a)
        tracker.onPlaying(true)
        clock += 3_000
        tracker.onSong(b)
        clock += 10_000
        tracker.onSong(b)
        clock += 10_000
        tracker.flush()
        assertEquals(listOf("b" to 20_000L), out.values.map { it.path to it.listenedMs })
        assertFalse(out.values.single().counted)
    }

    @Test
    fun `repeating a song is another play and tick saves it as soon as it counts`() {
        tracker.onSong(a)
        tracker.onPlaying(true)
        clock += 29_000
        tracker.tick()
        assertTrue(out.isEmpty())
        clock += 2_000
        tracker.tick()
        assertEquals(31_000L, out.values.single().listenedMs)
        clock += 100_000
        tracker.onSong(a, again = true)
        clock += 31_000
        tracker.tick()
        assertEquals(listOf(131_000L, 31_000L), out.values.map { it.listenedMs })
    }

    @Test
    fun `short songs count at half their length`() {
        assertTrue(Play(1, 10_000, "p", "t", durationMs = 20_000).counted)
        assertFalse(Play(1, 9_000, "p", "t", durationMs = 20_000).counted)
        assertFalse(Play(1, 29_000, "p", "t").counted)
    }

    // ---- Codec y archivo ----

    @Test
    fun `codec round trips and skips broken lines`() {
        val p = Play(5, 6, "content://a/1", "Uno\tdos\nñ", null, "Álbum", 7)
        assertEquals(p.copy(title = "Uno dos ñ"), PlayCodec.decode(PlayCodec.encode(p)))
        assertEquals(null, PlayCodec.decode("basura"))
        assertEquals(null, PlayCodec.decode("1\t2\t3"))
    }

    @Test
    fun `history survives a restart keeping the last version of each play`() {
        val file = File.createTempFile("history", ".tsv").also { it.delete() }
        fun session(block: (ListeningHistory) -> Unit): List<Play> = runBlocking {
            val job = Job()
            val history = ListeningHistory(file, CoroutineScope(Dispatchers.Default + job))
            block(history)
            job.complete()
            job.join()
            history.plays.value
        }
        session { h ->
            h.record(play(1, "a", ms = 10_000))
            h.record(play(1, "a", ms = 90_000))
            h.record(play(2, "b"))
        }
        assertEquals(3, file.readLines().size)
        val again = session { it.record(play(3, "c")) }
        assertEquals(listOf(1L to 90_000L, 2L to 60_000L, 3L to 60_000L), again.map { it.startedAt to it.listenedMs })
        assertEquals(3, file.readLines().size)
        assertTrue(session { it.clear() }.isEmpty())
        assertFalse(file.exists())
    }

    // ---- Estadísticas ----

    @Test
    fun `periods are natural weeks months and years`() {
        val day = LocalDate.of(2026, 12, 30) // miércoles
        val week = StatsRange.of(StatsPeriod.WEEK, day)
        assertEquals(LocalDate.of(2026, 12, 28) to LocalDate.of(2027, 1, 4), week.start to week.end)
        assertEquals(LocalDate.of(2026, 11, 1), StatsRange.of(StatsPeriod.MONTH, day).previous().start)
        assertEquals(LocalDate.of(2025, 1, 1), StatsRange.of(StatsPeriod.YEAR, day).previous().start)
        assertEquals(LocalDate.of(2027, 1, 4), week.next().start)
    }

    @Test
    fun `stats add up inside the period`() {
        val plays = listOf(
            play(at(2025, 12, 31), "viejo"),
            play(at(2026, 1, 1, 9), "uno", artist = "Queen feat. Bowie", ms = 100_000),
            play(at(2026, 1, 2, 22), "uno", artist = "Queen feat. Bowie", ms = 100_000),
            play(at(2026, 1, 3, 22), "dos", artist = "Queen", ms = 120_000),
            play(at(2026, 3, 5, 22), "tres", artist = "Otro", album = "Y", ms = 10_000),
        )
        val s = ListeningStats.of(plays, StatsRange.of(StatsPeriod.YEAR, LocalDate.of(2026, 5, 1)), zone)
        assertEquals(330_000L, s.listenedMs)
        assertEquals(3, s.plays)
        assertEquals(listOf(3, 2, 3), listOf(s.artistCount, s.albumCount, s.songCount))
        assertEquals(listOf("uno" to 2, "dos" to 1, "tres" to 0), s.songs.map { it.name to it.plays })
        assertEquals("Queen" to 3, s.artists.first().let { it.name to it.plays })
        assertEquals(12, s.bars.size)
        assertEquals(s.listenedMs, s.bars.sumOf { it.listenedMs })
        assertEquals(320_000L, s.bars[0].listenedMs)
        assertEquals(LocalDate.of(2026, 1, 3), s.bestDay?.start)
        assertEquals(22, s.topHour)
        assertEquals(3, s.longestStreak)
    }

    @Test
    fun `habits sessions repeats and discoveries`() {
        val min = 60_000L
        val t = at(2026, 12, 9, 22) // miércoles
        val plays = listOf(
            play(at(2026, 11, 1), "vieja", artist = "Queen"),
            play(t, "vieja", artist = "Queen"),
            play(t + 2 * min, "bucle", artist = "Queen feat. Bowie"),
            play(t + 4 * min, "bucle", artist = "Queen feat. Bowie"),
            play(t + 6 * min, "bucle", artist = "Queen feat. Bowie"),
            play(t + 40 * min, "suelta", artist = "Otro", ms = 6_000),
            play(at(2026, 12, 12, 10), "vieja", artist = "Queen"),
        )
        val s = ListeningStats.of(plays, StatsRange.of(StatsPeriod.MONTH, LocalDate.of(2026, 12, 1)), zone, today = LocalDate.of(2026, 12, 20))
        assertEquals(2 to 20, s.activeDays to s.elapsedDays)
        assertEquals(306_000L / 20, s.dailyMs)
        assertEquals(2, s.topWeekday)
        assertEquals(246_000L, s.week[2 * 24 + 22])
        assertEquals(s.listenedMs, s.week.sum())
        assertEquals(LocalDate.of(2026, 12, 9) to 240_000L, s.longestSession?.let { it.day to it.listenedMs })
        assertEquals("bucle" to 3, s.repeated?.let { it.title to it.times })
        // "suelta" se saltó: no es un descubrimiento.
        assertEquals(1 to 1, s.newSongs to s.newArtists)
        val first = ListeningStats.of(plays, StatsRange.of(StatsPeriod.MONTH, LocalDate.of(2026, 11, 1)), zone, today = LocalDate.of(2026, 12, 20))
        assertEquals(null, first.newSongs)
        assertEquals(null, first.repeated)
        assertEquals(30, first.elapsedDays)
        assertEquals(first.songs[0].key, s.songs.first { it.name == "vieja" }.key)
    }

    @Test
    fun `library share and decades`() {
        val library = listOf(
            Song("a", title = "a", artist = "A", album = "X", year = 1994),
            Song("b", title = "b", artist = "A", album = "X", year = 2016),
            Song("c", title = "c", artist = "A", album = "X"),
            Song("d", title = "d", artist = "A", album = "X", year = 1971),
        )
        val plays = listOf(play(1, "a"), play(2, "a"), play(3, "b", ms = 10_000), play(4, "c"), play(5, "borrada"))
        val l = LibraryListening.of(plays, SongIndex(library), library.size)
        assertEquals(listOf(1990 to 120_000L, 2000 to 0L, 2010 to 10_000L), l.decades.map { it.start to it.listenedMs })
        assertEquals(2 to 4, l.heard to l.total)
    }

    @Test
    fun `all time covers every play and switches to years when long`() {
        val today = LocalDate.of(2026, 12, 22)
        val short = StatsRange.of(StatsPeriod.ALL, today, first = LocalDate.of(2026, 10, 20))
        val plays = listOf(play(at(2026, 10, 20), "a"), play(at(2026, 12, 22), "b"))
        val s = ListeningStats.of(plays, short, zone)
        assertEquals(listOf(60_000L, 0L, 60_000L), s.bars.map { it.listenedMs })
        assertFalse(s.yearlyBars)
        val long = ListeningStats.of(plays, StatsRange.of(StatsPeriod.ALL, today, first = LocalDate.of(2023, 5, 1)), zone)
        assertTrue(long.yearlyBars)
        assertEquals(listOf(0L, 0L, 0L, 120_000L), long.bars.map { it.listenedMs })
        assertTrue(ListeningStats.of(emptyList(), short, zone).isEmpty)
    }

    // ---- Inicio y listas automáticas ----

    @Test
    fun `plays find their song after a reindex or a tag edit`() {
        val library = listOf(Song("content://9", title = "Uno", artist = "A", album = "X"), Song("content://2", title = "Editada"))
        val index = SongIndex(library)
        assertEquals("content://9", index.find(play(1, "uno", path = "content://1"))?.path)
        assertEquals("content://2", index.find(play(1, "Antes", path = "content://2"))?.path)
        // Ruta reciclada por otra canción: mandan las etiquetas.
        assertEquals("content://9", index.find(play(1, "Uno", path = "content://2"))?.path)
        assertEquals(null, index.find(play(1, "Borrada", path = "content://5")))
    }

    @Test
    fun `insights pick recent forgotten and most played`() {
        val day = 86_400_000L
        val now = 1_000 * day
        fun song(t: String, album: String, added: Long) = Song(t, title = t, artist = "A", album = album, addedAtMs = added)
        val songs = listOf(song("n1", "Nuevo", 9), song("n2", "Nuevo", 9), song("v1", "Viejo", 5), song("v2", "Viejo", 5), song("s", "Single", 10))
        val grouped = songs.groupBy { it.album!! }
        val plays = (1L..4L).map { play(now - 100 * day + it, "v1", album = "Viejo") } +
            play(now - day, "n1", album = "Nuevo") + play(now - 1, "s", album = "Single") +
            play(now - 2, "n2", album = "Nuevo", ms = 6_000)
        val i = LibraryInsights.of(plays.sortedBy { it.startedAt }, songs, grouped, now)
        assertEquals(listOf("Nuevo", "Viejo"), i.recentAlbums)
        assertEquals(listOf("Nuevo", "Viejo"), i.addedAlbums)
        assertEquals(listOf("Viejo"), i.forgottenAlbums)
        assertEquals(listOf("s", "n1"), i.topSongs)
        assertEquals(listOf("v1", "s", "n1"), i.autoPlaylists[0].songPaths)
        assertEquals(listOf("s", "n1", "v1"), i.autoPlaylists[1].songPaths)
        assertEquals("s", i.autoPlaylists[2].songPaths.first())
    }
}
