package com.xly.u_8th.ui.components

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xly.u_8th.download.DownloadItem
import com.xly.u_8th.download.DownloadJob
import com.xly.u_8th.download.DownloadStatus
import com.xly.u_8th.download.Downloads
import com.xly.u_8th.download.ItemState
import com.xly.u_8th.download.YoutubeUrls
import com.xly.u_8th.ui.theme.EighthTheme
import com.xly.u_8th.ui.theme.animatedAura
import kotlinx.coroutines.delay

private val Success = Color(0xFF66BB6A)

/**
 * Descargador: pegar un enlace de YouTube / YouTube Music lo añade a la
 * cola (la ventana sigue abierta para encolar más). Debajo, la cola: cada
 * enlace con su avance, desplegable canción a canción, y cancelar o
 * reintentar tanto el enlace como cada canción.
 */
@Composable
fun DownloadDialog(
    status: DownloadStatus,
    folderReady: Boolean,
    onPickFolder: () -> Unit,
    onDownload: (String) -> Unit,
    onCancelDownload: () -> Unit,
    onDismiss: () -> Unit,
) {
    val aura = animatedAura()
    val accent = EighthTheme.accent(aura)
    val context = LocalContext.current
    var text by remember { mutableStateOf(YoutubeUrls.extract(clipboardText(context)).orEmpty()) }
    var expanded by remember { mutableStateOf(setOf<Long>()) }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) {
        if (text.isEmpty() && status.jobs.isEmpty()) {
            // La ventana tarda un frame en tener foco: sin la espera no sale el teclado.
            delay(120)
            focus.requestFocus()
            keyboard?.show()
        }
    }
    val url = YoutubeUrls.extract(text)
    val invalid = text.isNotBlank() && url == null
    fun confirm() {
        val u = url ?: return
        onDownload(u)
        text = ""
        keyboard?.hide()
    }

    GlassDialog(onDismiss) {
        Row(Modifier.padding(start = 18.dp, end = 8.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Descargar de YouTube",
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                color = EighthTheme.TextPrimary,
                modifier = Modifier.weight(1f),
            )
            GlassIconButton(
                icon = Icons.Rounded.Close,
                contentDescription = "Cerrar",
                onClick = onDismiss,
                iconSize = 20.dp,
                tint = EighthTheme.TextSecondary,
                plain = true,
            )
        }
        BasicTextField(
            value = text,
            onValueChange = { text = it },
            singleLine = true,
            textStyle = TextStyle(color = EighthTheme.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Medium),
            cursorBrush = SolidColor(accent),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { if (folderReady) confirm() }),
            modifier = Modifier
                .padding(horizontal = 14.dp, vertical = 4.dp)
                .fillMaxWidth()
                .focusRequester(focus),
            decorationBox = { inner ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(EighthTheme.RadiusM))
                        .background(Color.White.copy(alpha = 0.06f))
                        .border(
                            BorderStroke(
                                EighthTheme.GlassStrokeWidth,
                                if (invalid) EighthTheme.Danger.copy(alpha = 0.5f) else EighthTheme.GlassStrokeTop,
                            ),
                            RoundedCornerShape(EighthTheme.RadiusM),
                        )
                        .padding(start = 14.dp, end = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.weight(1f)) {
                        if (text.isEmpty()) {
                            Text(
                                "Pega un enlace de YouTube",
                                color = EighthTheme.TextTertiary,
                                fontSize = 15.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        inner()
                    }
                    if (text.isEmpty()) {
                        GlassIconButton(
                            icon = Icons.Rounded.ContentPaste,
                            contentDescription = "Pegar",
                            onClick = { text = clipboardText(context).orEmpty().trim() },
                            iconSize = 20.dp,
                            tint = EighthTheme.TextSecondary,
                            plain = true,
                        )
                    } else {
                        // Botón redondo de descarga dentro del campo: acción
                        // principal, relleno claro con tinta oscura.
                        val ready = url != null && folderReady
                        Box(
                            Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(if (ready) EighthTheme.Solid else Color.White.copy(alpha = 0.1f))
                                .clickable(enabled = ready) { confirm() },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                Icons.Rounded.Download,
                                "Descargar",
                                tint = if (ready) EighthTheme.OnSolid else EighthTheme.TextTertiary,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            },
        )
        Text(
            when {
                invalid -> "Solo enlaces de YouTube o YouTube Music"
                !folderReady -> "Para guardar canciones, vuelve a elegir tu carpeta de música y dale permiso"
                else -> "MP3 con metadatos y portada, en tu carpeta de música · 3 a la vez"
            },
            fontSize = 12.sp,
            color = if (invalid || !folderReady) EighthTheme.Danger else EighthTheme.TextTertiary,
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 2.dp),
        )
        if (!folderReady) {
            Row(Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
                PillButton("Dar permiso", onPickFolder, Modifier.weight(1f), primary = true)
            }
        }

        if (status.jobs.isNotEmpty()) {
            val anyActive = status.running
            val anyFinished = status.jobs.any { !it.active }
            Row(
                Modifier.padding(start = 18.dp, end = 10.dp, top = 12.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "COLA",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.5.sp,
                    color = EighthTheme.TextTertiary,
                    modifier = Modifier.weight(1f),
                )
                if (anyFinished) TextAction("Limpiar") { Downloads.clearFinished() }
                if (anyActive) TextAction("Cancelar todo", EighthTheme.Danger) { onCancelDownload() }
            }
            LazyColumn(
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = 380.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 14.dp, vertical = 6.dp),
            ) {
                // Lo más reciente arriba.
                items(status.jobs.asReversed(), key = { it.id }) { job ->
                    JobCard(
                        job = job,
                        accent = accent,
                        expanded = job.id in expanded,
                        onToggle = { expanded = if (job.id in expanded) expanded - job.id else expanded + job.id },
                    )
                }
            }
        }
        Spacer(Modifier.height(6.dp))
    }
}

@Composable
private fun TextAction(label: String, color: Color = EighthTheme.TextSecondary, onClick: () -> Unit) {
    Text(
        label,
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold,
        color = color,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 6.dp),
    )
}

@Composable
private fun JobCard(job: DownloadJob, accent: Color, expanded: Boolean, onToggle: () -> Unit) {
    val context = LocalContext.current
    val retryable = !job.active && (job.error != null || job.items.any { it.state == ItemState.FAILED || it.state == ItemState.CANCELED })
    val canExpand = !job.single && job.items.isNotEmpty()
    Column(
        Modifier
            .fillMaxWidth()
            .glassCard()
            .animateContentSize()
            .clickable(
                enabled = canExpand,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onToggle,
            )
            .padding(start = 12.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            val (icon, tint) = jobIcon(job, accent)
            Icon(icon, null, tint = tint, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    if (job.single) job.items.firstOrNull()?.title ?: job.title else job.title,
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = EighthTheme.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    jobSubtitle(job),
                    fontSize = 12.sp,
                    color = if (job.error != null || (!job.active && job.failed > 0)) EighthTheme.Danger else EighthTheme.TextSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            when {
                job.active -> SmallAction(Icons.Rounded.Close, "Cancelar") { Downloads.cancelJob(job.id) }
                retryable -> SmallAction(Icons.Rounded.Refresh, "Reintentar") { Downloads.retryJob(context, job.id) }
            }
        }
        if (job.active) {
            Spacer(Modifier.height(8.dp))
            ProgressBar(if (job.resolving || (job.single && job.items.firstOrNull()?.progress == null)) null else job.progress, accent, Modifier.padding(end = 8.dp))
        }
        if (expanded && canExpand) {
            Spacer(Modifier.height(6.dp))
            for (item in job.items) ItemRow(item, accent)
        }
    }
}

@Composable
private fun ItemRow(item: DownloadItem, accent: Color) {
    val context = LocalContext.current
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            item.index.toString(),
            fontSize = 12.sp,
            color = EighthTheme.TextTertiary,
            modifier = Modifier.width(26.dp),
        )
        Column(Modifier.weight(1f)) {
            Text(
                item.title,
                fontSize = 13.sp,
                color = if (item.state == ItemState.CANCELED) EighthTheme.TextTertiary else EighthTheme.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (item.state == ItemState.DOWNLOADING || item.state == ItemState.CONVERTING) {
                Spacer(Modifier.height(3.dp))
                ProgressBar(if (item.state == ItemState.CONVERTING) null else item.progress, accent, Modifier.padding(end = 6.dp))
            } else if (item.state == ItemState.FAILED && item.error != null) {
                Text(item.error, fontSize = 11.sp, color = EighthTheme.Danger, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Text(
            itemLabel(item),
            fontSize = 11.5.sp,
            color = when (item.state) {
                ItemState.DONE -> Success
                ItemState.FAILED -> EighthTheme.Danger
                else -> EighthTheme.TextTertiary
            },
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        when {
            item.state.active -> SmallAction(Icons.Rounded.Close, "Cancelar canción") { Downloads.cancelItem(item.id) }
            item.state == ItemState.FAILED || item.state == ItemState.CANCELED ->
                SmallAction(Icons.Rounded.Refresh, "Reintentar canción") { Downloads.retryItem(context, item.id) }
            else -> Spacer(Modifier.width(36.dp))
        }
    }
}

@Composable
private fun SmallAction(icon: ImageVector, description: String, onClick: () -> Unit) {
    Box(
        Modifier
            .size(36.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, description, tint = EighthTheme.TextSecondary, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun ProgressBar(progress: Float?, accent: Color, modifier: Modifier = Modifier) {
    val m = modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp))
    if (progress == null) {
        LinearProgressIndicator(modifier = m, color = accent, trackColor = Color.White.copy(alpha = 0.12f))
    } else {
        LinearProgressIndicator(
            progress = { progress },
            modifier = m,
            color = accent,
            trackColor = Color.White.copy(alpha = 0.12f),
            drawStopIndicator = {},
            gapSize = 0.dp,
        )
    }
}

private fun jobIcon(job: DownloadJob, accent: Color): Pair<ImageVector, Color> = when {
    job.active -> (if (job.single) Icons.Rounded.MusicNote else Icons.Rounded.Album) to accent
    job.error != null || (job.done == 0 && job.failed > 0) -> Icons.Rounded.ErrorOutline to EighthTheme.Danger
    job.done > 0 -> Icons.Rounded.CheckCircle to Success
    else -> Icons.Rounded.Close to EighthTheme.TextTertiary
}

private fun jobSubtitle(job: DownloadJob): String {
    if (job.resolving) return "Leyendo la lista…"
    job.error?.let { return it }
    val n = job.items.count { it.state != ItemState.CANCELED }
    if (job.single) {
        val item = job.items.firstOrNull() ?: return ""
        return listOfNotNull(item.artist, itemLabel(item).ifEmpty { null }).joinToString(" · ").let {
            if (item.state == ItemState.FAILED) item.error ?: "Falló" else it
        }
    }
    if (job.active) {
        val running = job.items.count { it.state == ItemState.DOWNLOADING || it.state == ItemState.CONVERTING }
        return "${job.done} de $n" + if (running > 0) " · bajando $running" else " · en cola"
    }
    return buildString {
        when {
            job.done == 0 && job.failed == 0 -> append("Cancelada")
            else -> append(if (job.done == 1) "1 canción guardada" else "${job.done} canciones guardadas")
        }
        if (job.failed > 0) append(" · ${job.failed} ${if (job.failed == 1) "falló" else "fallaron"}")
    }
}

private fun itemLabel(item: DownloadItem): String = when (item.state) {
    ItemState.QUEUED -> "En cola"
    ItemState.DOWNLOADING -> item.progress?.let { "${(it * 100).toInt()}%" } ?: "Conectando…"
    ItemState.CONVERTING -> "Convirtiendo…"
    ItemState.DONE -> "Guardada"
    ItemState.FAILED -> "Falló"
    ItemState.CANCELED -> "Cancelada"
}

private fun clipboardText(context: Context): String? = runCatching {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()
}.getOrNull()
