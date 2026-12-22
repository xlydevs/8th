package com.xly.u_8th.ui.components

import android.app.NotificationManager
import android.net.Uri
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.ImportExport
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.xly.u_8th.EighthApplication
import com.xly.u_8th.data.backup.Backup
import com.xly.u_8th.data.backup.BackupFormatException
import com.xly.u_8th.data.backup.BackupInfo
import com.xly.u_8th.data.backup.BackupJob
import com.xly.u_8th.data.backup.BackupService
import com.xly.u_8th.data.backup.BackupState
import com.xly.u_8th.data.writableMusicTree
import com.xly.u_8th.domain.Song
import com.xly.u_8th.ui.theme.EighthTheme
import com.xly.u_8th.ui.theme.animatedAura
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * Importar y exportar: datos siempre y, si se quiere, también la música.
 * [pickMusicFolder] pide una carpeta donde se pueda escribir y la devuelve.
 */
@Composable
fun BackupSheet(songs: List<Song>, pickMusicFolder: ((Uri) -> Unit) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val state by Backup.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var withMusic by rememberSaveable { mutableStateOf(false) }
    var picked by remember { mutableStateOf<Pair<Uri, BackupInfo>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    val creator = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) Backup.start(context, BackupJob.Export(uri, songs, withMusic))
    }
    val opener = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        error = null
        scope.launch {
            try {
                picked = uri to Backup.readInfo(context, uri)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = if (e is BackupFormatException) "${e.message}." else "No se pudo leer ese archivo."
            }
        }
    }
    fun close() {
        Backup.dismiss()
        onDismiss()
    }

    ActionSheet(onDismiss = ::close) {
        when (val s = state) {
            is BackupState.Running -> Progress(s) { Backup.cancel(context) }
            is BackupState.Finished -> {
                // Ya se ve aquí: el aviso del sistema sobra.
                LaunchedEffect(s) {
                    context.getSystemService(NotificationManager::class.java)?.cancel(BackupService.RESULT_ID)
                }
                Header(
                    when {
                        !s.ok -> "No se ha terminado"
                        s.importing -> "Copia importada"
                        else -> "Copia exportada"
                    },
                    null,
                    ok = s.ok,
                )
                val note = if (s.importing && s.ok && songs.isEmpty() && EighthApplication.get(context).prefs.getTreeUri() == null) {
                    " Ahora elige tu carpeta de música y las listas encontrarán sus canciones."
                } else {
                    ""
                }
                Body(s.message + note)
                PillButton("Hecho", ::close, Modifier.fillMaxWidth().padding(top = 16.dp), primary = true)
            }
            BackupState.Idle -> {
                val chosen = picked
                if (chosen == null) {
                    Start(songs, withMusic, { withMusic = it }, error, { creator.launch(fileName()) }, { opener.launch(arrayOf("application/zip", "application/octet-stream", "application/x-zip-compressed")) })
                } else {
                    val tree = writableMusicTree(context.contentResolver, EighthApplication.get(context).prefs.getTreeUri())
                    ConfirmImport(chosen.second, asksFolder = tree == null, onCancel = { picked = null }) { music ->
                        val (uri, _) = chosen
                        fun start(tree: Uri?) {
                            picked = null
                            Backup.start(context, BackupJob.Import(uri, tree))
                        }
                        if (!music || tree != null) start(tree.takeIf { music }) else pickMusicFolder(::start)
                    }
                }
            }
        }
    }
}

private fun fileName() = "8th-copia-${SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())}.zip"

@Composable
private fun Start(
    songs: List<Song>,
    withMusic: Boolean,
    onWithMusic: (Boolean) -> Unit,
    error: String?,
    onExport: () -> Unit,
    onImport: () -> Unit,
) {
    val context = LocalContext.current
    val bytes by produceState<Long?>(null, songs.size) { value = Backup.musicBytes(context, songs) }
    Header("Importar y exportar", "Para otro teléfono o reinstalar")
    ActionGroup {
        CheckRow(
            "Incluir la música",
            listOfNotNull(count(songs.size, "canción", "canciones"), bytes?.let { Formatter.formatShortFileSize(context, it) }).joinToString(" · "),
            on = withMusic && songs.isNotEmpty(),
            enabled = songs.isNotEmpty(),
        ) { onWithMusic(!withMusic) }
        ActionDivider()
        ActionRow(
            Icons.Rounded.FileUpload, "Exportar", onExport,
            subtitle = if (withMusic && songs.isNotEmpty()) "Datos y música en un solo archivo" else "Estadísticas, listas, favoritos, letras y ajustes",
        )
    }
    ActionGroup {
        ActionRow(Icons.Rounded.FileDownload, "Importar", onImport, subtitle = "Se suma a lo que ya tienes; no borra nada")
    }
    if (error != null) Body(error, EighthTheme.Danger)
}

@Composable
private fun ConfirmImport(info: BackupInfo, asksFolder: Boolean, onCancel: () -> Unit, onImport: (Boolean) -> Unit) {
    val context = LocalContext.current
    var music by remember { mutableStateOf(info.musicFiles > 0) }
    Header(
        "Copia del ${DateFormat.getDateInstance(DateFormat.LONG).format(Date(info.createdMs))}",
        "${count(info.plays, "escucha", "escuchas")} · ${count(info.playlists, "lista", "listas")}",
    )
    ActionGroup {
        CheckRow(
            "Copiar también la música",
            if (info.musicFiles > 0) {
                "${count(info.musicFiles, "canción", "canciones")} · ${Formatter.formatShortFileSize(context, info.musicBytes)}. " +
                    if (asksFolder) "Ahora eliges en qué carpeta" else "Las que ya tienes no se repiten"
            } else {
                "Esta copia se hizo sin la música"
            },
            on = music,
            enabled = info.musicFiles > 0,
        ) { music = !music }
    }
    Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        PillButton("Cancelar", onCancel, Modifier.weight(1f))
        PillButton("Importar", { onImport(music) }, Modifier.weight(1f), primary = true)
    }
}

@Composable
private fun Progress(state: BackupState.Running, onCancel: () -> Unit) {
    val context = LocalContext.current
    fun size(bytes: Long) = Formatter.formatShortFileSize(context, bytes)
    Header(
        if (state.importing) "Importando…" else "Exportando…",
        if (state.total > 0) "${size(state.done)} de ${size(state.total)}" else "Un momento",
    )
    val accent = EighthTheme.accent(animatedAura())
    val track = Color.White.copy(alpha = 0.1f)
    if (state.total > 0) {
        Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(track)) {
            Box(Modifier.fillMaxWidth((state.done.toFloat() / state.total).coerceIn(0f, 1f)).fillMaxHeight().background(accent, CircleShape))
        }
    } else {
        LinearProgressIndicator(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape), color = accent, trackColor = track)
    }
    Spacer(Modifier.height(14.dp))
    Body("Puedes salir de la app: sigue en segundo plano.")
    PillButton("Cancelar", onCancel, Modifier.fillMaxWidth().padding(top = 16.dp))
}

@Composable
private fun Header(title: String, subtitle: String?, ok: Boolean? = null) {
    val accent = EighthTheme.accent(animatedAura())
    ActionSheetHeader(
        title = title,
        subtitle = subtitle,
        art = {
            when (ok) {
                null -> TintedIconBadge(Icons.Rounded.ImportExport, accent)
                true -> TintedIconBadge(Icons.Rounded.CheckCircle, accent)
                false -> TintedIconBadge(Icons.Rounded.WarningAmber, EighthTheme.Danger)
            }
        },
    )
}

@Composable
private fun Body(text: String, color: Color = EighthTheme.TextSecondary) {
    Text(text, fontSize = 14.sp, lineHeight = 20.sp, color = color, modifier = Modifier.padding(horizontal = 4.dp))
}

@Composable
private fun CheckRow(label: String, subtitle: String, on: Boolean, enabled: Boolean, onToggle: () -> Unit) {
    val accent = EighthTheme.accent(animatedAura())
    ActionRow(
        Icons.Rounded.LibraryMusic, label, onToggle,
        subtitle = subtitle,
        enabled = enabled,
        trailing = {
            Icon(
                if (on) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                if (on) "Sí" else "No",
                tint = if (on) accent else EighthTheme.TextTertiary,
                modifier = Modifier.size(24.dp),
            )
        },
    )
}

private fun count(n: Int, one: String, many: String) = if (n == 1) "1 $one" else "${String.format(Locale.getDefault(), "%,d", n)} $many"
