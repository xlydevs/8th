package com.xly.u_8th

import android.app.SearchManager
import android.content.Intent
import android.os.Bundle
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.xly.u_8th.auto.AutoLibraryStore
import com.xly.u_8th.remote.PairQr
import com.xly.u_8th.remote.RemoteAccess
import com.xly.u_8th.ui.EighthApp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Conecta ya con la sesión: el controlador se creaba con el primer
        // comando, así que el servicio no arrancaba al abrir la app y la
        // última cola guardada nunca se restauraba (y ese primer comando
        // cancelaba la restauración). Conectar no reproduce nada.
        EighthApplication.get(this).playerConnection.launch { awaitController() }
        // Acceso desde el ordenador: si se dejó activado, vuelve con la app.
        RemoteAccess.restoreIfEnabled(this)
        setContent {
            EighthApp()
        }
        if (savedInstanceState == null) {
            playFromSearch(intent)
            pairFromLink(intent)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        playFromSearch(intent)
        pairFromLink(intent)
    }

    /** QR de la web leído con la cámara: la app pide confirmación (PairQrConfirm). */
    private fun pairFromLink(intent: Intent?) {
        if (intent?.action != Intent.ACTION_VIEW) return
        PairQr.codeFrom(intent.dataString)?.let { RemoteAccess.pendingQr.value = it }
    }

    /**
     * "Pon X en 8th" (asistente por voz): la primera canción que encaje suena
     * con su álbum; sin texto, aleatorio de toda la biblioteca. Misma
     * búsqueda que Android Auto.
     */
    private fun playFromSearch(intent: Intent?) {
        if (intent?.action != MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH) return
        val query = intent.getStringExtra(SearchManager.QUERY).orEmpty()
        val app = EighthApplication.get(this)
        app.playerConnection.launch {
            val queue = AutoLibraryStore.get(app).queueForSearch(query) ?: return@launch
            playQueue(queue.songs, queue.index, queue.label, autoPlay = true, shuffled = queue.shuffled)
        }
    }
}
