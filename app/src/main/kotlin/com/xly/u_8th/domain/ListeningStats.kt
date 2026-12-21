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
)

/** Barra del gráfico: días (semana, mes), meses (año) o años/meses (siempre). */
data class StatsBar(val start: LocalDate, val listenedMs: Long)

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
) {
    val isEmpty: Boolean get() = listenedMs <= 0

    companion object {
        const val TOP = 50

        fun of(all: List<Play>, range: StatsRange, zone: ZoneId = ZoneId.systemDefault()): ListeningStats {
            val from = range.start.atStartOfDay(zone).toInstant().toEpochMilli()
            val to = range.end.atStartOfDay(zone).toInstant().toEpochMilli()
            val plays = all.filter { it.startedAt in from until to }
            if (plays.isEmpty()) return ListeningStats(bars = emptyBars(range).second, yearlyBars = emptyBars(range).first)

            val songs = Tally()
            val artists = Tally()
            val albums = Tally()
            val days = HashMap<LocalDate, Long>()
            val hours = LongArray(24)
            for (p in plays) {
                val at = Instant.ofEpochMilli(p.startedAt).atZone(zone)
                days.merge(at.toLocalDate(), p.listenedMs, Long::plus)
                hours[at.hour] += p.listenedMs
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
        fun top(): List<StatsEntry> = rows.values
            .sortedWith(compareByDescending<Row> { it.plays }.thenByDescending { it.ms }.thenBy { it.name })
            .take(TOP)
            .map { StatsEntry(it.name, it.detail, it.plays, it.ms, it.last) }
    }
}
