package com.xly.u_8th.auto

import android.content.Context
import com.xly.u_8th.EighthApplication
import com.xly.u_8th.playback.PlaybackCatalog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * La [AutoLibrary] actual. Sale del catálogo que ya cargó la app; con la app
 * cerrada (el coche arranca el servicio en frío) lee la carpeta de música
 * guardada. Se rehace cuando cambian el catálogo, las playlists o el orden.
 */
object AutoLibraryStore {

    private val lock = Mutex()

    @Volatile
    private var cached: AutoLibrary? = null
    private var cachedKey: Any? = null

    /** La última construida, sin cargar nada (el proveedor de portadas). */
    fun peek(): AutoLibrary? = cached

    suspend fun get(context: Context): AutoLibrary = withContext(Dispatchers.IO) {
        lock.withLock {
            val app = EighthApplication.get(context)
            if (!PlaybackCatalog.libraryLoaded) {
                app.libraryRepository.restoreSongs()?.let { PlaybackCatalog.replaceAll(it) }
            }
            val playlists = app.prefs.getPlaylists()
            val order = app.prefs.getAlbumOrder()
            val key = Triple(PlaybackCatalog.revision.value, playlists, order)
            cached?.takeIf { key == cachedKey }?.let { return@withLock it }
            AutoLibrary(PlaybackCatalog.contents(), order, playlists).also {
                cached = it
                cachedKey = key
            }
        }
    }
}
