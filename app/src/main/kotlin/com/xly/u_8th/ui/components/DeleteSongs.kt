package com.xly.u_8th.ui.components

import com.xly.u_8th.ui.theme.EighthTheme
import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import com.xly.u_8th.data.SongDeleter
import com.xly.u_8th.domain.Song
import com.xly.u_8th.ui.MainViewModel

/** Qué se va a borrar: canciones y el nombre que ve el usuario (canción o álbum). */
class DeleteTarget(val songs: List<Song>, val name: String, val isAlbum: Boolean)

/**
 * Pide borrar del teléfono: abre la confirmación. null (tests, previews)
 * oculta las opciones de borrar.
 */
val LocalDeleteSongs = staticCompositionLocalOf<((DeleteTarget) -> Unit)?> { null }

/**
 * Raíz del borrado: confirma, borra a través del ViewModel y lanza el
 * diálogo del sistema cuando los archivos no son de la app.
 */
@Composable
fun SongDeleteHost(vm: MainViewModel, content: @Composable () -> Unit) {
    var confirming by remember { mutableStateOf<DeleteTarget?>(null) }
    var pending by remember { mutableStateOf<SongDeleter.SystemRequest?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        pending?.let { vm.onDeleteRequestResult(it, result.resultCode == Activity.RESULT_OK) }
        pending = null
    }
    LaunchedEffect(vm) {
        vm.deleteRequests.collect { request ->
            pending = request
            launcher.launch(IntentSenderRequest.Builder(request.intentSender).build())
        }
    }
    val ask = remember { { target: DeleteTarget -> confirming = target } }
    CompositionLocalProvider(LocalDeleteSongs provides ask, content = content)

    confirming?.let { target ->
        DeleteSongsDialog(
            target = target,
            onConfirm = { vm.deleteSongs(target.songs) },
            onDismiss = { confirming = null },
        )
    }
}

@Composable
private fun DeleteSongsDialog(target: DeleteTarget, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val n = target.songs.size
    GlassDialog(onDismiss) {
        DialogTitle("¿Borrar «${target.name}»?")
        DialogMessage(
            when {
                !target.isAlbum -> "Se borrará el archivo del teléfono. No se puede deshacer."
                n == 1 -> "Se borrará su canción del teléfono. No se puede deshacer."
                else -> "Se borrarán sus $n canciones del teléfono. No se puede deshacer."
            },
        )
        DialogButtons(
            confirmLabel = "Borrar",
            confirmEnabled = true,
            confirmColor = EighthTheme.Danger,
            onConfirm = {
                onConfirm()
                onDismiss()
            },
            onDismiss = onDismiss,
        )
    }
}
