package com.xly.u_8th.domain

import com.xly.u_8th.data.Artists
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

enum class StatsPeriod { WEEK, MONTH, YEAR, ALL }

/** Periodo natural [start, end); en ALL, desde la primera escucha. */
data class StatsRange(val period: StatsPeriod, val start: LocalDate, val end: LocalDate) {

    fun previous(): StatsRange = shift(-1)
    fun next(): StatsRange = shift(1)

    private fun shift(n: Long): StatsRange = when (period) {
        StatsPeriod.WEEK -> of(period, start.plusWeeks(n))
        StatsPeriod.MONTH -> of(period, start.plusMonths(n))
        StatsPeriod.YEAR -> of(period, start.plusYears(n))
        StatsPeriod.ALL -> this
    }

    companion object {
        /** El periodo que contiene [day]. [first]: primera escucha, para ALL. */
        fun of(period: StatsPeriod, day: LocalDate, first: LocalDate = day): StatsRange = when (period) {
            StatsPeriod.WEEK -> day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).let { StatsRange(period, it, it.plusWeeks(1)) }
            StatsPeriod.MONTH -> day.withDayOfMonth(1).let { StatsRange(period, it, it.plusMonths(1)) }
            StatsPeriod.YEAR -> day.withDayOfYear(1).let { StatsRange(period, it, it.plusYears(1)) }
            StatsPeriod.ALL -> StatsRange(period, minOf(first, day), day.plusDays(1))
        }
    }
}

/** Puesto de una lista: [paths] lleva a las canciones para resolver portada y destino. */
data class StatsEntry(
    val name: String,
    val detail: String?,
    val plays: Int,
    val listenedMs: Long,
    /** Escucha más reciente de la entrada. */
    val sample: Play,
    /** Identifica la entrada entre periodos, para comparar puestos. */
    val key: String = name,
)

/** Barra del gráfico: días (semana, mes), meses (año) o años/meses (siempre). */
data class StatsBar(val start: LocalDate, val listenedMs: Long)

/** Escuchas seguidas, sin parar más de [ListeningStats.SESSION_GAP_MS]. */
data class StatsSession(val day: LocalDate, val listenedMs: Long)

/** La canción que más veces sonó en un mismo día. */
data class StatsRepeat(val title: String, val day: LocalDate, val times: Int)

data class ListeningStats(
    val listenedMs: Long = 0,
    val plays: Int = 0,
    val artistCount: Int = 0,
    val albumCount: Int = 0,
    val songCount: Int = 0,
    val songs: List<StatsEntry> = emptyList(),
    val artists: List<StatsEntry> = emptyList(),
    val albums: List<StatsEntry> = emptyList(),
    val bars: List<StatsBar> = emptyList(),
    /** En ALL: true si las barras son años, false si son meses. */
    val yearlyBars: Boolean = false,
    val bestDay: StatsBar? = null,
    /** Hora (0-23) en la que más se escucha. */
    val topHour: Int? = null,
    /** Días seguidos escuchando: la racha más larga del periodo. */
    val longestStreak: Int = 0,
    /** Tiempo por día de la semana y hora: `[día * 24 + hora]`, con el lunes en 0. */
    val week: List<Long> = List(7 * 24) { 0L },
    /** Día de la semana (lunes = 0) en el que más se escucha. */
    val topWeekday: Int? = null,
    val activeDays: Int = 0,
    /** Días del periodo que ya han pasado, desde la primera escucha de todas. */
    val elapsedDays: Int = 0,
    val longestSession: StatsSession? = null,
    val repeated: StatsRepeat? = null,
    /** Lo que sonó por primera vez; null si no hay historial anterior con el que comparar. */
    val newSongs: Int? = null,
    val newArtists: Int? = null,
) {
    val isEmpty: Boolean get() = listenedMs <= 0

    /** Media por día transcurrido, también los que no sonó nada. */
    val dailyMs: Long get() = if (elapsedDays > 0) listenedMs / elapsedDays else 0

    companion object {
        const val TOP = 50
        const val SESSION_GAP_MS = 15 * 60_000L

        /** Menos veces en un día no es tener una canción en bucle. */
        const val MIN_REPEATS = 3

        fun inRange(all: List<Play>, range: StatsRange, zone: ZoneId = ZoneId.systemDefault()): List<Play> {
            val from = range.start.atStartOfDay(zone).toInstant().toEpochMilli()
            val to = range.end.atStartOfDay(zone).toInstant().toEpochMilli()
            return all.filter { it.startedAt in from until to }
        }

        /** [all], de la más antigua a la más reciente. */
        fun of(
            all: List<Play>,
            range: StatsRange,
            zone: ZoneId = ZoneId.systemDefault(),
            today: LocalDate = LocalDate.now(zone),
        ): ListeningStats {
            val plays = inRange(all, range, zone)
            if (plays.isEmpty()) return ListeningStats(bars = emptyBars(range).second, yearlyBars = emptyBars(range).first)

            val songs = Tally()
            val artists = Tally()
            val albums = Tally()
            val days = HashMap<LocalDate, Long>()
            val week = LongArray(7 * 24)
            val perDay = HashMap<Pair<String, LocalDate>, Int>()
            for (p in plays) {
                val at = Instant.ofEpochMilli(p.startedAt).atZone(zone)
                days.merge(at.toLocalDate(), p.listenedMs, Long::plus)
                week[(at.dayOfWeek.value - 1) * 24 + at.hour] += p.listenedMs
                if (p.counted) perDay.merge(p.tagKey to at.toLocalDate(), 1, Int::plus)
                songs.add(p.tagKey, p.title, p.artist, p)
                val credited = Artists.parseArtists(p.artist)
                for (a in credited) artists.add(Artists.normalize(a), a, null, p)
                val album = p.album?.trim()?.takeIf { it.isNotEmpty() }
                // Mismo nombre de álbum de artistas distintos: no se mezclan.
                if (album != null) albums.add(album.lowercase() + "\u0000" + credited.firstOrNull()?.lowercase(), album, credited.firstOrNull(), p)
            }
            val (yearly, frame) = emptyBars(range)
            val bars = LongArray(frame.size)
            for ((day, ms) in days) {
                val i = frame.indexOfLast { it.start <= day }
                if (i >= 0) bars[i] += ms
            }
            val hours = LongArray(24) { h -> (0 until 7).sumOf { week[it * 24 + h] } }
            val weekdays = LongArray(7) { d -> (0 until 24).sumOf { week[d * 24 + it] } }
            val firstEver = Instant.ofEpochMilli(all.first().startedAt).atZone(zone).toLocalDate()
            val elapsed = ChronoUnit.DAYS.between(maxOf(range.start, firstEver), minOf(range.end, today.plusDays(1)))
            val repeat = perDay.entries.filter { it.value >= MIN_REPEATS }
                .maxWithOrNull(compareBy({ it.value }, { it.key.second }))
            val earlier = all.takeWhile { it.startedAt < plays.first().startedAt }
            val counted = plays.filter { it.counted }
            return ListeningStats(
                listenedMs = plays.sumOf { it.listenedMs },
                plays = plays.count { it.counted },
                artistCount = artists.size,
                albumCount = albums.size,
                songCount = songs.size,
                songs = songs.top(),
                artists = artists.top(),
                albums = albums.top(),
                bars = frame.mapIndexed { i, b -> b.copy(listenedMs = bars[i]) },
                yearlyBars = yearly,
                bestDay = days.maxByOrNull { it.value }?.let { StatsBar(it.key, it.value) },
                topHour = hours.indices.maxByOrNull { hours[it] },
                longestStreak = longestStreak(days.keys),
                week = week.asList(),
                topWeekday = weekdays.indices.maxByOrNull { weekdays[it] },
                activeDays = days.size,
                elapsedDays = elapsed.toInt().coerceAtLeast(days.size),
                longestSession = longestSession(plays, zone),
                repeated = repeat?.let { (k, n) -> StatsRepeat(plays.last { it.tagKey == k.first }.title, k.second, n) },
                newSongs = if (earlier.isEmpty()) null else (songKeys(counted) - songKeys(earlier)).size,
                newArtists = if (earlier.isEmpty()) null else (artistKeys(counted) - artistKeys(earlier)).size,
            )
        }

        private fun emptyBars(range: StatsRange): Pair<Boolean, List<StatsBar>> {
            fun every(first: LocalDate, step: (LocalDate) -> LocalDate) =
                generateSequence(first) { step(it).takeIf { d -> d < range.end } }.map { StatsBar(it, 0) }.toList()
            return when (range.period) {
                StatsPeriod.WEEK, StatsPeriod.MONTH -> false to every(range.start) { it.plusDays(1) }
                StatsPeriod.YEAR -> false to every(range.start) { it.plusMonths(1) }
                StatsPeriod.ALL -> {
                    val months = ChronoUnit.MONTHS.between(range.start.withDayOfMonth(1), range.end)
                    if (months < 24) {
                        false to every(range.start.withDayOfMonth(1)) { it.plusMonths(1) }
                    } else {
                        true to every(range.start.withDayOfYear(1)) { it.plusYears(1) }
                    }
                }
            }
        }

        private fun songKeys(plays: List<Play>) = plays.mapTo(HashSet()) { it.tagKey }

        private fun artistKeys(plays: List<Play>): Set<String> = plays.mapNotNullTo(HashSet()) { it.artist }
            .flatMapTo(HashSet()) { Artists.parseArtists(it).map(Artists::normalize) }

        private fun longestSession(plays: List<Play>, zone: ZoneId): StatsSession? {
            var best: Pair<Long, Long>? = null
            var start = 0L
            var total = 0L
            var end = Long.MIN_VALUE / 2
            for (p in plays) {
                if (p.startedAt - end > SESSION_GAP_MS) {
                    start = p.startedAt
                    total = 0
                }
                total += p.listenedMs
                end = p.startedAt + p.listenedMs
                if (best == null || total > best.second) best = start to total
            }
            return best?.let { (at, ms) -> StatsSession(Instant.ofEpochMilli(at).atZone(zone).toLocalDate(), ms) }
        }

        private fun longestStreak(days: Set<LocalDate>): Int {
            var best = 0
            for (d in days) {
                if (d.minusDays(1) in days) continue
                var n = 1
                while (d.plusDays(n.toLong()) in days) n++
                best = maxOf(best, n)
            }
            return best
        }
    }

    private class Tally {
        private class Row(val name: String, val detail: String?, var plays: Int, var ms: Long, var last: Play)

        private val rows = HashMap<String, Row>()
        val size: Int get() = rows.size

        fun add(key: String, name: String, detail: String?, p: Play) {
            val r = rows.getOrPut(key) { Row(name, detail, 0, 0, p) }
            if (p.counted) r.plays++
            r.ms += p.listenedMs
            if (p.startedAt >= r.last.startedAt) r.last = p
        }

        /** Por reproducciones y, a igualdad, por tiempo. */
        fun top(): List<StatsEntry> = rows.entries
            .sortedWith(compareByDescending<Map.Entry<String, Row>> { it.value.plays }.thenByDescending { it.value.ms }.thenBy { it.value.name })
            .take(TOP)
            .map { (key, it) -> StatsEntry(it.name, it.detail, it.plays, it.ms, it.last, key) }
    }
}

/** Tiempo escuchado de una década ([start] = 1990 para los 90). */
data class StatsDecade(val start: Int, val listenedMs: Long)

/** Lo que las escuchas dicen de la biblioteca: hace falta la canción, no solo sus etiquetas de entonces. */
data class LibraryListening(
    /** Todas las décadas entre la primera y la última, también las vacías. */
    val decades: List<StatsDecade> = emptyList(),
    /** Canciones de la biblioteca que sonaron. */
    val heard: Int = 0,
    val total: Int = 0,
) {
    companion object {
        /** [plays]: las del periodo. */
        fun of(plays: List<Play>, index: SongIndex, total: Int): LibraryListening {
            val heard = HashSet<String>()
            val byDecade = HashMap<Int, Long>()
            for (p in plays) {
                val song = index.find(p) ?: continue
                if (p.counted) heard += song.path
                val year = song.year?.takeIf { it in 1900..2100 } ?: continue
                byDecade.merge(year / 10 * 10, p.listenedMs, Long::plus)
            }
            val decades = if (byDecade.isEmpty()) emptyList() else
                (byDecade.keys.min()..byDecade.keys.max() step 10).map { StatsDecade(it, byDecade[it] ?: 0) }
            return LibraryListening(decades, heard.size, total)
        }
    }
}
