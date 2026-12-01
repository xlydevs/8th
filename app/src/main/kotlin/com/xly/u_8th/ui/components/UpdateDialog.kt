package com.xly.u_8th.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.xly.u_8th.BuildConfig
import com.xly.u_8th.update.UpdateState
import com.xly.u_8th.ui.theme.EighthTheme
import com.xly.u_8th.ui.theme.animatedAura

/**
 * "Nueva versión disponible": versión instalada → nueva, notas de la
 * release y "Más tarde" / "Actualizar". Durante la descarga muestra el
 * progreso y no se cierra tocando fuera.
 */
@Composable
fun UpdateDialog(
    state: UpdateState,
    onUpdate: () -> Unit,
    onLater: () -> Unit,
) {
    val info = when (state) {
        is UpdateState.Available -> state.info
        is UpdateState.Downloading -> state.info
        is UpdateState.Failed -> state.info
        UpdateState.Idle -> return
    }
    val downloading = state is UpdateState.Downloading
    val aura = animatedAura()
    val accent = EighthTheme.accent(aura)
    val notes = remember(info.notes) { cleanNotes(info.notes) }
    Dialog(
        onDismissRequest = { if (!downloading) onLater() },
        properties = DialogProperties(dismissOnClickOutside = !downloading, dismissOnBackPress = !downloading),
    ) {
        Column(
            Modifier
                .glassPopup()
                .padding(start = 20.dp, top = 22.dp, end = 20.dp, bottom = 14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(aura.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.SystemUpdate, null, tint = aura, modifier = Modifier.size(18.dp))
                }
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(
                        "Nueva versión disponible",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = (-0.3).sp,
                        color = EighthTheme.TextPrimary,
                    )
                    Text(
                        "${BuildConfig.VERSION_NAME} → ${info.version}",
                        fontSize = 12.sp,
                        color = EighthTheme.TextTertiary,
                    )
                }
            }
            if (notes.isNotEmpty()) {
                Spacer(Modifier.height(16.dp))
                Text(
                    notes,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    color = EighthTheme.TextSecondary,
                    modifier = Modifier
                        .heightIn(max = 220.dp)
                        .verticalScroll(rememberScrollState()),
                )
            }
            Spacer(Modifier.height(16.dp))
            when (state) {
                is UpdateState.Downloading -> {
                    LinearProgressIndicator(
                        progress = { state.progress },
                        modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)),
                        color = accent,
                        trackColor = Color.White.copy(alpha = 0.12f),
                        drawStopIndicator = {},
                        gapSize = 0.dp,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Descargando… ${(state.progress * 100).toInt()}%",
                        fontSize = 12.sp,
                        color = EighthTheme.TextTertiary,
                    )
                    Spacer(Modifier.height(6.dp))
                }
                is UpdateState.Failed -> {
                    Text(state.message, fontSize = 12.sp, color = EighthTheme.TextTertiary)
                    Spacer(Modifier.height(10.dp))
                }
                else -> {
                    Text(
                        "Se descarga desde GitHub y Android te pedirá confirmar la instalación. Tu música, letras y playlists se conservan.",
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        color = EighthTheme.TextTertiary,
                    )
                    Spacer(Modifier.height(10.dp))
                }
            }
            if (!downloading) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PillButton("Más tarde", onLater)
                    Spacer(Modifier.width(8.dp))
                    PillButton(
                        if (state is UpdateState.Failed) "Reintentar" else "Actualizar",
                        onUpdate,
                        primary = true,
                    )
                }
            }
        }
    }
}

/**
 * Las notas de la release (sección del CHANGELOG o las que genera GitHub)
 * traen cabeceras markdown, enlaces, `código` y la línea "Full Changelog":
 * se dejan en texto plano. Las líneas de continuación de un punto (el
 * CHANGELOG corta a ~76 columnas) se unen a su punto.
 */
internal fun cleanNotes(body: String): String {
    val out = mutableListOf<String>()
    for (raw in body.lineSequence()) {
        val line = raw.trim()
        if (line.isEmpty() || line.startsWith("**Full Changelog**") || line.startsWith("<!--")) continue
        val isHeading = line.startsWith("#")
        val isBullet = Regex("""^[*-]\s+""").containsMatchIn(line)
        val text = line.removePrefix("#").trimStart('#', ' ')
            .replace(Regex("""^[*-]\s+"""), "• ")
            .replace(Regex("""\s+by @\S+ in https://\S+$"""), "")
            .replace(Regex("""\*\*(.+?)\*\*"""), "$1")
            .replace(Regex("""\[(.+?)]\(\S+?\)"""), "$1")
            .replace("`", "")
        val continues = !isHeading && !isBullet && out.lastOrNull()?.startsWith("• ") == true &&
            raw.startsWith(" ")
        if (continues) out[out.size - 1] = out.last() + " " + text else out += text
    }
    return out.joinToString("\n")
}
