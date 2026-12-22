package com.xly.u_8th

import android.app.Application
import com.xly.u_8th.data.ArtCache
import com.xly.u_8th.data.LibraryRepository
import com.xly.u_8th.data.LyricsRepository
import com.xly.u_8th.data.Prefs
import com.xly.u_8th.data.SharedPreferencesLrcPrefs
import com.xly.u_8th.playback.PlaybackGraph
import com.xly.u_8th.playback.PlayerConnection
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class EighthApplication : Application() {

    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val prefs: Prefs by lazy { Prefs(this) }
    val artCache: ArtCache by lazy { ArtCache(this) }
    val playlistCovers: com.xly.u_8th.data.PlaylistCovers by lazy { com.xly.u_8th.data.PlaylistCovers(this) }
    val playlistStore: com.xly.u_8th.data.PlaylistStore by lazy {
        com.xly.u_8th.data.PlaylistStore(prefs.getPlaylists(), prefs::savePlaylists)
    }
    val listeningHistory: com.xly.u_8th.data.ListeningHistory by lazy {
        com.xly.u_8th.data.ListeningHistory(java.io.File(filesDir, "listening-history.tsv"), appScope)
    }
    /** Lo importado de una copia que aún espera a sus canciones. */
    val restoreStash by lazy { com.xly.u_8th.data.backup.RestoreStash(java.io.File(filesDir, "restore")) }
    val libraryRepository: LibraryRepository by lazy { LibraryRepository(this, prefs) }
    val lyricsRepository: LyricsRepository by lazy {
        LyricsRepository(this, SharedPreferencesLrcPrefs(prefs))
    }
    val playbackSessionStore by lazy { com.xly.u_8th.playback.PlaybackSessionStore(this) }
    val playbackSessionSaver by lazy {
        com.xly.u_8th.playback.SessionSaveScheduler(
            appScope,
            snapshotContext = Dispatchers.Main.immediate,
            save = playbackSessionStore::save,
        )
    }
    val playerConnection: PlayerConnection by lazy {
        PlayerConnection.get(applicationContext, appScope)
    }

    override fun onCreate() {
        super.onCreate()
        // Carga el XML de preferencias en IO desde el arranque: la primera
        // lectura de SharedPreferences bloquea hasta tenerlo en memoria, y
        // si la hacía la UI ocurría en el hilo principal.
        appScope.launch(Dispatchers.IO) {
            prefs.getTreeUri()
            com.xly.u_8th.playback.PlaybackOutput.setCrossfadeMs(prefs.getCrossfadeSec() * 1000L)
        }
        // Car "Aleatorio total" on a cold start: the service shuffles whatever
        // the persisted library source provides.
        PlaybackGraph.shuffleAllLibrary = {
            libraryRepository.restoreSongs() ?: emptyList()
        }
    }

    companion object {
        fun get(context: android.content.Context): EighthApplication =
            context.applicationContext as EighthApplication
    }
}
