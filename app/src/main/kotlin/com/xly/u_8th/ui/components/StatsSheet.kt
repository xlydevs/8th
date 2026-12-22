package com.xly.u_8th.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.xly.u_8th.EighthApplication
import com.xly.u_8th.domain.LibraryListening
import com.xly.u_8th.domain.ListeningStats
import com.xly.u_8th.domain.Song
import com.xly.u_8th.domain.SongIndex
import com.xly.u_8th.domain.StatsBar
import com.xly.u_8th.domain.StatsEntry
import com.xly.u_8th.domain.StatsPeriod
import com.xly.u_8th.domain.StatsRange
import com.xly.u_8th.ui.theme.EighthTheme
import com.xly.u_8th.ui.theme.animatedAura
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal val ES = Locale("es")
private val PERIODS = listOf("Semana", "Mes", "Año", "Siempre")
private val RANKINGS = listOf("Canciones", "Artistas", "Álbumes")

internal fun LocalDate.fmt(pattern: String): String = format(DateTimeFormatter.ofPattern(pattern, ES)).replace(".", "")

/** "15 – 21 dic 2026", "Diciembre 2026", "2026" o "Desde el 3 nov 2026". */
internal fun rangeTitle(range: StatsRange): String = when (range.period) {
    StatsPeriod.WEEK -> {
        val last = range.end.minusDays(1)
        val from = when {
            range.start.year != last.year -> "d MMM yyyy"
            range.start.month != last.month -> "d MMM"
            else -> "d"
        }
        "${range.start.fmt(from)} – ${last.fmt("d MMM yyyy")}"
    }
    StatsPeriod.MONTH -> range.start.fmt("LLLL yyyy").replaceFirstChar { it.uppercase(ES) }
    StatsPeriod.YEAR -> range.start.year.toString()
    StatsPeriod.ALL -> "Desde el ${range.start.fmt("d MMM yyyy")}"
}

/** Tiempo escuchado; por debajo del minuto no se redondea a uno. */
internal fun listenedLabel(ms: Long): String = when {
    ms <= 0 -> "0 min"
    ms < 60_000 -> "< 1 min"
    else -> formatListLength(ms)
}

/** Puestos que se ven sin desplegar la lista. */
private const val SHORT_RANKING = 5

private class Loaded(val range: StatsRange, val stats: ListeningStats, val previous: ListeningStats) {
    val previousMs get() = previous.listenedMs
}

/**
 * Estadísticas de escucha de cualquier semana, mes o año, o de siempre.
 * Todo sale del historial guardado en el teléfono.
 */
@Composable
fun StatsSheet(
    songs: Collection<Song>,
    onOpenSong: (Song, CoverOrigin) -> Unit,
    onOpenArtist: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val history = EighthApplication.get(LocalContext.current).listeningHistory
    val plays by history.plays.collectAsStateWithLifecycle()
    val accent = EighthTheme.accent(animatedAura())
    val today = remember { LocalDate.now() }
    val first = remember(plays) {
        plays.firstOrNull()?.let { Instant.ofEpochMilli(it.startedAt).atZone(ZoneId.systemDefault()).toLocalDate() } ?: today
    }
    var period by rememberSaveable { mutableStateOf(StatsPeriod.MONTH) }
    // Día dentro del periodo elegido: al cambiar de semana a mes se sigue mirando la misma época.
    var day by remember { mutableStateOf(today) }
    var ranking by rememberSaveable { mutableIntStateOf(0) }
    var confirmClear by remember { mutableStateOf(false) }
    val range = remember(period, day, first) { StatsRange.of(period, if (period == StatsPeriod.ALL) today else day, first) }
    val loaded by produceState<Loaded?>(null, plays, range) {
        value = withContext(Dispatchers.Default) {
            Loaded(
                range,
                ListeningStats.of(plays, range),
                if (period == StatsPeriod.ALL) ListeningStats() else ListeningStats.of(plays, range.previous()),
            )
        }
    }
    val index by produceState<SongIndex?>(null, songs) { value = withContext(Dispatchers.Default) { SongIndex(songs) } }
    val library by produceState<LibraryListening?>(null, plays, range, index) {
        value = index?.let { withContext(Dispatchers.Default) { LibraryListening.of(ListeningStats.inRange(plays, range), it, songs.size) } }
    }
    var wholeRanking by remember(range, ranking) { mutableStateOf(false) }

    GlassBottomSheet(
        onDismiss = onDismiss,
        color = accent,
    ) {
        val current = loaded
        LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
            item(key = "title") {
                Text(
                    "Estadísticas",
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.6).sp,
                    color = EighthTheme.TextPrimary,
                    modifier = Modifier.padding(bottom = 14.dp),
                )
                SegmentedChoice(PERIODS, period.ordinal) { period = StatsPeriod.entries[it] }
                Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    val steps = period != StatsPeriod.ALL
                    StepButton(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, "Periodo anterior", steps && range.start > first) {
                        // Desde el inicio del periodo: el día 31 no salta de más.
                        day = range.previous().start
                    }
                    Text(
                        rangeTitle(range),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = EighthTheme.TextPrimary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f),
                    )
                    StepButton(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "Periodo siguiente", steps && range.end <= today) {
                        day = range.next().start
                    }
                }
            }
            if (current == null) return@LazyColumn
            val stats = current.stats
            if (stats.isEmpty) {
                item(key = "empty") { EmptyStats(hasHistory = plays.isNotEmpty()) }
            } else {
                item(key = "summary") { Summary(current, accent) }
                item(key = "ranking") {
                    SegmentedChoice(RANKINGS, ranking) { ranking = it }
                    Spacer(Modifier.height(8.dp))
                }
                val entries = when (ranking) {
                    0 -> stats.songs
                    1 -> stats.artists
                    else -> stats.albums
                }
                val before = when (ranking) {
                    0 -> current.previous.songs
                    1 -> current.previous.artists
                    else -> current.previous.albums
                }
                itemsIndexed(if (wholeRanking) entries else entries.take(SHORT_RANKING), key = { i, _ -> "$ranking:$i" }) { i, entry ->
                    val song = remember(index, entry) { index?.find(entry.sample) }
                    EntryRow(
                        position = i + 1,
                        accent = accent,
                        entry = entry,
                        before = if (before.isEmpty()) null else before.indexOfFirst { it.key == entry.key } + 1,
                        // De un artista vale la portada de cualquiera de sus canciones.
                        song = song,
                        round = ranking == 1,
                        // Lo borrado del teléfono sigue contando, pero no abre nada.
                        onClick = when {
                            song == null -> null
                            ranking == 1 -> { _ -> onOpenArtist(entry.name) }
                            else -> { origin -> onOpenSong(song, origin) }
                        },
                    )
                }
                item(key = "more") {
                    if (entries.size > SHORT_RANKING) {
                        PillButton(
                            if (wholeRanking) "Ver menos" else "Ver más",
                            { wholeRanking = !wholeRanking },
                            Modifier.fillMaxWidth().padding(top = 6.dp),
                        )
                    }
                    Spacer(Modifier.height(18.dp))
                }
                item(key = "week") { WeekMap(stats, range, accent) }
                item(key = "facts") { StatTiles(stats, library) }
                item(key = "decades") { library?.let { DecadesCard(it.decades, accent) } }
            }
            if (plays.isNotEmpty()) {
                item(key = "clear") {
                    Column(Modifier.padding(top = 22.dp)) {
                        ActionGroup {
                            ActionRow(
                                Icons.Rounded.DeleteOutline,
                                "Borrar historial",
                                { confirmClear = true },
                                subtitle = "Está solo en este teléfono",
                                destructive = true,
                            )
                        }
                    }
                }
            }
            item(key = "bottom") { Spacer(Modifier.navigationBarsPadding().height(16.dp)) }
        }
    }
    if (confirmClear) {
        GlassDialog({ confirmClear = false }) {
            DialogTitle("¿Borrar el historial?")
            DialogMessage("Las estadísticas, Inicio y las listas automáticas empezarán de cero. No se puede deshacer.")
            DialogButtons(
                confirmLabel = "Borrar",
                confirmEnabled = true,
                confirmColor = EighthTheme.Danger,
                onConfirm = {
                    history.clear()
                    confirmClear = false
                },
                onDismiss = { confirmClear = false },
            )
        }
    }
}

@Composable
private fun StepButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, enabled: Boolean, onClick: () -> Unit) {
    GlassIconButton(icon, label, onClick, enabled = enabled, iconSize = 24.dp)
}

@Composable
private fun EmptyStats(hasHistory: Boolean) {
    Column(Modifier.fillMaxWidth().padding(vertical = 56.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            if (hasHistory) "Aquí no escuchaste nada" else "Aún no hay nada que contar",
            fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold,
            color = EighthTheme.TextPrimary,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            if (hasHistory) "Prueba con otro periodo" else "Pon música y vuelve cuando quieras.\nEl historial se queda en este teléfono.",
            fontSize = 14.sp,
            color = EighthTheme.TextSecondary,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun Summary(data: Loaded, accent: Color) {
    val stats = data.stats
    val range = data.range
    // Barra tocada: su valor sustituye al total mientras esté elegida.
    var selected by remember(range) { mutableStateOf<Int?>(null) }
    val bar = selected?.let { stats.bars.getOrNull(it) }
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(EighthTheme.RadiusL))
            .background(EighthTheme.RowFill)
            .padding(16.dp),
    ) {
        Text(
            listenedLabel(bar?.listenedMs ?: stats.listenedMs),
            fontSize = 32.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-1).sp,
            color = EighthTheme.TextPrimary,
        )
        Text(
            when {
                bar != null -> barTitle(bar, range, stats.yearlyBars)
                data.previousMs > 0 -> "de música · ${previousName(range.period)}, ${listenedLabel(data.previousMs)}"
                else -> "de música"
            },
            fontSize = 13.sp,
            color = EighthTheme.TextSecondary,
        )
        Spacer(Modifier.height(18.dp))
        BarChart(stats, range, accent, selected) { i -> selected = if (selected == i) null else i }
        Spacer(Modifier.height(18.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Kpi(stats.plays, if (stats.plays == 1) "escucha" else "escuchas", Modifier.weight(1f))
            Kpi(stats.songCount, if (stats.songCount == 1) "canción" else "canciones", Modifier.weight(1f))
            Kpi(stats.artistCount, if (stats.artistCount == 1) "artista" else "artistas", Modifier.weight(1f))
            Kpi(stats.albumCount, if (stats.albumCount == 1) "álbum" else "álbumes", Modifier.weight(1f))
        }
    }
    Spacer(Modifier.height(10.dp))
}

private fun previousName(period: StatsPeriod) = when (period) {
    StatsPeriod.WEEK -> "la semana anterior"
    StatsPeriod.MONTH -> "el mes anterior"
    else -> "el año anterior"
}

private fun barTitle(bar: StatsBar, range: StatsRange, yearly: Boolean): String = when {
    yearly -> bar.start.year.toString()
    range.period == StatsPeriod.WEEK || range.period == StatsPeriod.MONTH -> bar.start.fmt("EEEE d 'de' MMMM").replaceFirstChar { it.uppercase(ES) }
    else -> bar.start.fmt("LLLL yyyy").replaceFirstChar { it.uppercase(ES) }
}

/** Rótulo del eje, o "" para no amontonarlos. */
private fun barLabel(i: Int, bar: StatsBar, count: Int, range: StatsRange, yearly: Boolean): String = when {
    yearly -> if (count <= 8) bar.start.year.toString() else "’" + bar.start.fmt("yy")
    range.period == StatsPeriod.WEEK -> bar.start.fmt("EEEEE").uppercase(ES)
    range.period == StatsPeriod.MONTH -> if (i % 7 == 0) bar.start.dayOfMonth.toString() else ""
    count > 12 -> if (i % 3 == 0) bar.start.fmt("LLL") else ""
    else -> bar.start.fmt("LLLLL").uppercase(ES)
}

private val CHART_HEIGHT = 120.dp

/** Barras de tiempo por día, mes o año; tocar una enseña su valor arriba. */
@Composable
private fun BarChart(stats: ListeningStats, range: StatsRange, accent: Color, selected: Int?, onSelect: (Int) -> Unit) {
    val bars = stats.bars
    val max = bars.maxOfOrNull { it.listenedMs }?.coerceAtLeast(1) ?: return
    Column {
        // Referencia de escala: la línea de arriba es la barra más alta.
        Row(verticalAlignment = Alignment.Bottom) {
            Box(Modifier.weight(1f).height(0.6.dp).background(Color.White.copy(alpha = 0.10f)))
            Text(listenedLabel(max), fontSize = 10.5.sp, color = EighthTheme.TextTertiary, modifier = Modifier.padding(start = 6.dp))
        }
        Row(Modifier.fillMaxWidth().height(CHART_HEIGHT)) {
            bars.forEachIndexed { i, bar ->
                val fraction by animateFloatAsState(bar.listenedMs / max.toFloat(), tween(350, easing = EighthTheme.EasingOutCubic), label = "bar")
                val dim by animateFloatAsState(if (selected == null || selected == i) 1f else 0.35f, tween(160), label = "barDim")
                // Se toca la columna entera, no solo la barra.
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clickable(remember { MutableInteractionSource() }, indication = null) { onSelect(i) }
                        .semantics { contentDescription = "${barTitle(bar, range, stats.yearlyBars)}: ${listenedLabel(bar.listenedMs)}" }
                        .padding(horizontal = 1.dp),
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    if (bar.listenedMs > 0) {
                        Box(
                            Modifier
                                .widthIn(max = 24.dp)
                                .fillMaxWidth()
                                .fillMaxHeight(fraction.coerceIn(0.02f, 1f))
                                .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp))
                                .background(accent.copy(alpha = dim)),
                        )
                    }
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(0.6.dp).background(Color.White.copy(alpha = 0.10f)))
        Row(Modifier.fillMaxWidth().padding(top = 5.dp)) {
            bars.forEachIndexed { i, bar ->
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    Text(
                        barLabel(i, bar, bars.size, range, stats.yearlyBars),
                        fontSize = 10.5.sp,
                        color = EighthTheme.TextTertiary,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Visible,
                    )
                }
            }
        }
    }
}

@Composable
private fun Kpi(value: Int, label: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(value.toString(), fontSize = 19.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.4).sp, color = EighthTheme.TextPrimary, maxLines = 1)
        Text(label, fontSize = 11.5.sp, color = EighthTheme.TextSecondary, maxLines = 1)
    }
}

/** Puestos ganados o perdidos desde el periodo anterior. [before]: 0 si no estaba, null si no hay con qué comparar. */
@Composable
private fun RankMove(position: Int, before: Int?, accent: Color) {
    if (before == null || before == position) return
    val (text, label) = when {
        before == 0 -> "nuevo" to "Nuevo en la lista"
        before > position -> "▲ ${before - position}" to "Sube ${before - position}"
        else -> "▼ ${position - before}" to "Baja ${position - before}"
    }
    Text(
        text,
        fontSize = 9.5.sp,
        lineHeight = 12.sp,
        color = if (before in 1 until position) EighthTheme.TextTertiary else accent,
        maxLines = 1,
        softWrap = false,
        modifier = Modifier.semantics { contentDescription = label },
    )
}

/** [before]: puesto en el periodo anterior, ver [RankMove]. */
@Composable
private fun EntryRow(position: Int, entry: StatsEntry, before: Int?, accent: Color, song: Song?, round: Boolean, onClick: ((CoverOrigin) -> Unit)?) {
    val origin = rememberCoverOrigin(46.dp, EighthTheme.RadiusS)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(EighthTheme.RadiusM))
            .then(if (onClick != null) Modifier.clickable { onClick(origin) } else Modifier)
            .heightIn(min = 58.dp)
            .padding(horizontal = 4.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.width(30.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(position.toString(), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = EighthTheme.TextTertiary)
            RankMove(position, before, accent)
        }
        Spacer(Modifier.width(8.dp))
        val shape = if (round) CircleShape else RoundedCornerShape(EighthTheme.RadiusS)
        Box(Modifier.size(46.dp).coverOrigin(origin).clip(shape).background(EighthTheme.GlassSurfaceLight), contentAlignment = Alignment.Center) {
            val art = rememberArtBitmap(song?.rememberWithCatalogArt()?.albumArt, 46.dp)
            if (art != null) {
                Image(art, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            } else {
                Icon(if (round) Icons.Rounded.Person else Icons.Rounded.MusicNote, null, tint = EighthTheme.TextTertiary, modifier = Modifier.size(20.dp))
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                entry.name,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = (-0.2).sp,
                color = EighthTheme.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (entry.detail != null) {
                Text(entry.detail, fontSize = 12.sp, color = EighthTheme.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Spacer(Modifier.width(10.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(
                if (entry.plays == 1) "1 vez" else "${entry.plays} veces",
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = EighthTheme.TextPrimary,
                maxLines = 1,
            )
            Text(listenedLabel(entry.listenedMs), fontSize = 12.sp, color = EighthTheme.TextTertiary, maxLines = 1)
        }
    }
}
