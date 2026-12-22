package com.xly.u_8th.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xly.u_8th.domain.LibraryListening
import com.xly.u_8th.domain.ListeningStats
import com.xly.u_8th.domain.StatsDecade
import com.xly.u_8th.domain.StatsRange
import com.xly.u_8th.ui.theme.EighthTheme
import kotlin.math.sqrt

/** Tarjeta con título y una línea debajo, como el resumen. */
@Composable
private fun StatsCard(title: String, subtitle: String, content: @Composable () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(EighthTheme.RadiusL))
            .background(EighthTheme.RowFill)
            .padding(16.dp),
    ) {
        Text(title, fontSize = 17.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp, color = EighthTheme.TextPrimary)
        Text(subtitle, fontSize = 13.sp, color = EighthTheme.TextSecondary)
        Spacer(Modifier.height(14.dp))
        content()
    }
    Spacer(Modifier.height(10.dp))
}

private val WEEKDAYS = listOf("lunes", "martes", "miércoles", "jueves", "viernes", "sábado", "domingo")
private val WEEKDAY_LETTERS = listOf("L", "M", "X", "J", "V", "S", "D")

private fun hourSpan(h: Int) = "de $h a ${(h + 1) % 24} h"

/** Día de la semana por hora: cuanto más color, más música. Tocar una casilla enseña su valor. */
@Composable
internal fun WeekMap(stats: ListeningStats, range: StatsRange, accent: Color) {
    val day = stats.topWeekday ?: return
    val hour = stats.topHour ?: return
    var selected by remember(range) { mutableStateOf<Int?>(null) }
    val max = stats.week.max().coerceAtLeast(1)
    val summary = "Sobre todo los ${WEEKDAYS[day].let { if (it.endsWith("s")) it else it + "s" }} y ${hourSpan(hour)}"
    StatsCard(
        "Cuándo escuchas",
        selected?.let { "${WEEKDAYS[it / 24].replaceFirstChar(Char::uppercase)}, ${hourSpan(it % 24)}: ${listenedLabel(stats.week[it])}" } ?: summary,
    ) {
        // Casillas cuadradas: el alto sale del ancho que haya.
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val side = (maxWidth - DAY_LABEL_WIDTH) / 24
            Row {
                Column(Modifier.width(DAY_LABEL_WIDTH)) {
                    WEEKDAY_LETTERS.forEach {
                        Box(Modifier.height(side).wrapContentHeight(unbounded = true), contentAlignment = Alignment.CenterStart) { AxisLabel(it) }
                    }
                }
                Column(Modifier.weight(1f)) {
                    Canvas(
                        Modifier
                            .fillMaxWidth()
                            .height(side * 7)
                            .semantics { contentDescription = summary }
                            .pointerInput(range) {
                                detectTapGestures { at ->
                                    val col = (at.x / size.width * 24).toInt().coerceIn(0, 23)
                                    val row = (at.y / size.height * 7).toInt().coerceIn(0, 6)
                                    val cell = row * 24 + col
                                    selected = if (selected == cell) null else cell
                                }
                            },
                    ) {
                        val w = size.width / 24
                        val h = size.height / 7
                        val gap = 2.dp.toPx()
                        val radius = CornerRadius(2.5.dp.toPx())
                        for (i in stats.week.indices) {
                            val ms = stats.week[i]
                            val topLeft = Offset(i % 24 * w + gap / 2, i / 24 * h + gap / 2)
                            val cell = Size(w - gap, h - gap)
                            // Raíz: las horas flojas se distinguen de las vacías.
                            val color = if (ms > 0) accent.copy(alpha = 0.18f + 0.82f * sqrt(ms / max.toFloat())) else Color.White.copy(alpha = 0.05f)
                            drawRoundRect(color, topLeft, cell, radius)
                            if (i == selected) drawRoundRect(Color.White, topLeft, cell, radius, style = Stroke(1.5.dp.toPx()))
                        }
                    }
                    Row(Modifier.fillMaxWidth().padding(top = 5.dp)) {
                        listOf(0, 6, 12, 18).forEach { Box(Modifier.weight(1f)) { AxisLabel("$it h") } }
                    }
                }
            }
        }
    }
}

private val DAY_LABEL_WIDTH = 18.dp

@Composable
private fun AxisLabel(text: String) {
    Text(text, fontSize = 10.5.sp, lineHeight = 12.sp, color = EighthTheme.TextTertiary, maxLines = 1)
}

private class Tile(val label: String, val value: String, val detail: String?)

private fun plural(n: Int, one: String, many: String) = "$n ${if (n == 1) one else many}"

/** Datos sueltos, de dos en dos. Lo que no dice nada en el periodo no sale. */
@Composable
internal fun StatTiles(stats: ListeningStats, library: LibraryListening?) {
    val tiles = buildList {
        if (stats.elapsedDays > 1) {
            add(Tile("Media al día", listenedLabel(stats.dailyMs), "Música ${stats.activeDays} de ${stats.elapsedDays} días"))
        }
        stats.bestDay?.let { add(Tile("Tu mejor día", listenedLabel(it.listenedMs), it.start.fmt("d MMM yyyy"))) }
        stats.longestSession?.let { add(Tile("Sin parar", listenedLabel(it.listenedMs), it.day.fmt("d MMM yyyy"))) }
        if (stats.longestStreak > 1) add(Tile("Racha más larga", "${stats.longestStreak} días", "seguidos con música"))
        stats.repeated?.let { add(Tile("En bucle", it.title, "${it.times} veces el ${it.day.fmt("d MMM yyyy")}")) }
        stats.newSongs?.takeIf { it > 0 }?.let {
            add(Tile("Por primera vez", plural(it, "canción", "canciones"), stats.newArtists?.takeIf { n -> n > 0 }?.let { n -> plural(n, "artista nuevo", "artistas nuevos") }))
        }
        library?.takeIf { it.total > 0 && it.heard > 0 }?.let {
            val percent = it.heard * 100 / it.total
            add(Tile("De tu biblioteca", if (percent == 0) "< 1 %" else "$percent %", "${it.heard} de ${plural(it.total, "canción", "canciones")}"))
        }
    }
    Column(Modifier.padding(bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        tiles.chunked(2).forEach { pair ->
            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                pair.forEach { TileCard(it, Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun TileCard(tile: Tile, modifier: Modifier) {
    Column(
        modifier
            .fillMaxHeight()
            .clip(RoundedCornerShape(EighthTheme.RadiusL))
            .background(EighthTheme.RowFill)
            .semantics(mergeDescendants = true) {}
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Text(tile.label, fontSize = 13.sp, color = EighthTheme.TextSecondary, maxLines = 1)
        Text(
            tile.value,
            fontSize = 19.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.4).sp,
            color = EighthTheme.TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (tile.detail != null) Text(tile.detail, fontSize = 12.sp, lineHeight = 16.sp, color = EighthTheme.TextTertiary, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** "Los 90", "Los 2000". */
internal fun decadeName(start: Int): String = if (start in 1920..1990) "Los ${start % 100}" else "Los $start"

/** Reparto por décadas, según el año de las etiquetas. Con una sola no hay nada que repartir. */
@Composable
internal fun DecadesCard(decades: List<StatsDecade>, accent: Color) {
    if (decades.size < 2) return
    val max = decades.maxOf { it.listenedMs }.coerceAtLeast(1)
    val top = decades.maxBy { it.listenedMs }
    StatsCard("De qué época", "Sobre todo, ${decadeName(top.start).replaceFirstChar(Char::lowercase)}") {
        Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
            decades.forEach { d ->
                Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
                    Text(decadeName(d.start), fontSize = 13.sp, color = EighthTheme.TextPrimary, maxLines = 1, modifier = Modifier.width(70.dp))
                    Box(Modifier.weight(1f)) {
                        if (d.listenedMs > 0) {
                            Box(
                                Modifier
                                    .fillMaxWidth((d.listenedMs / max.toFloat()).coerceAtLeast(0.02f))
                                    .height(10.dp)
                                    .clip(RoundedCornerShape(topEnd = 4.dp, bottomEnd = 4.dp))
                                    .background(accent),
                            )
                        }
                    }
                    Text(
                        listenedLabel(d.listenedMs),
                        fontSize = 12.sp,
                        color = EighthTheme.TextSecondary,
                        maxLines = 1,
                        textAlign = TextAlign.End,
                        // Ancho fijo: todas las barras con la misma escala.
                        modifier = Modifier.width(84.dp),
                    )
                }
            }
        }
    }
}
