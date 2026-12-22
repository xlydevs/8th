package com.xly.u_8th.ui

import com.xly.u_8th.playback.withCatalogArt
import android.app.Application
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.xly.u_8th.EighthApplication
import com.xly.u_8th.data.AlbumArtExtractor
import com.xly.u_8th.data.AlbumGrouper
import com.xly.u_8th.data.Artists
import com.xly.u_8th.data.CoverChange
import com.xly.u_8th.data.SongDeleter
import com.xly.u_8th.data.TagEditor
import com.xly.u_8th.data.TagField
import com.xly.u_8th.data.backup.Backup
import com.xly.u_8th.data.liveAlbum
import com.xly.u_8th.data.withTags
import com.xly.u_8th.domain.AlbumSort
import com.xly.u_8th.domain.LibraryInsights
import com.xly.u_8th.domain.Playlist
import com.xly.u_8th.domain.PlaylistCodec
import com.xly.u_8th.domain.PlaylistEdits
import com.xly.u_8th.domain.Song
import com.xly.u_8th.domain.StartScreen
import com.xly.u_8th.domain.ViewTab
import com.xly.u_8th.playback.PlaybackCatalog
import com.xly.u_8th.playback.PlayerBus
import com.xly.u_8th.playback.PlayerConnection
import com.xly.u_8th.remote.RemoteLibrary
import com.xly.u_8th.ui.theme.AuraPalette
import com.xly.u_8th.ui.theme.EighthTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/** One-shot commands the screen translates into toasts/pickers/snackbars. */
sealed interface UiEvent {
    data class ShowNotification(
        val text: String,
        val icon: ImageVector,
        val tint: Color? = null,
        val durationMs: Long = 2000,
    ) : UiEvent

    data class ShowSnackbar(val text: String) : UiEvent
}

/**
 * Immutable UI state for the main screen (stable UI state for the main screen
 * MusicPlayerController's notifyListeners state). Audio state itself lives
 * in [PlayerBus]; this holds library/selection/search/sync state.
 */
data class MainUiState(
    val songs: List<Song> = emptyList(),
    val grouped: Map<String, List<Song>> = emptyMap(),
    val albumOrder: List<String> = emptyList(),
    val albumSort: AlbumSort = AlbumSort.MANUAL,
    /**
     * Claves ya ordenadas (albumOrder primero, luego el resto). Lo mantiene
     * el ViewModel en vez de derivarlo con un getter: la derivación creaba
     * un Set y dos listas en cada recomposición de la pantalla principal.
     */
    val sortedAlbumKeys: List<String> = emptyList(),
    val albumOrderChanged: Boolean = false,
    /** Columnas fijas del grid; null = "pantalla" (auto según el ancho). */
    val gridColumns: Int? = null,
    val playlists: List<Playlist> = emptyList(),
    /** Portadas elegidas por el usuario, por id de playlist (JPEG). */
    val playlistCovers: Map<String, ByteArray> = emptyMap(),
    /**
     * Se incrementa cada vez que llega arte nuevo. Song.equals solo compara
     * path: sin este contador, Compose ve el mapa "igual" y se salta la
     * recomposición de las celdas del grid (portadas eternamente vacías).
     */
    val artVersion: Int = 0,
    /**
     * Portadas de la caché de disco ya publicadas tras cargar la biblioteca:
     * el grid espera a esto para la entrada animada en vez de mostrar las
     * celdas vacías y verlas rellenarse una a una.
     */
    val coversReady: Boolean = false,
    val loading: Boolean = false,
    val initialized: Boolean = false,
    val selectedAlbums: Set<String> = emptySet(),
    /** Inicio y listas automáticas. */
    val insights: LibraryInsights = LibraryInsights(),
    val currentTab: ViewTab = ViewTab.HOME,
    val startScreen: StartScreen = StartScreen.HOME,
    val reordering: Boolean = false,
    val searching: Boolean = false,
    val searchQuery: String = "",
    val searchResults: SearchResults = SearchResults(),
    val lyricsSyncing: Boolean = false,
    val lyricsSyncedCount: Int = 0,
    val lyricsTotalToSync: Int = 0,
    val lastFailedCount: Int = 0,
) {
    val albumCount: Int get() = grouped.size
}

/**
 * Main screen business logic: library loading,
 * album-art enrichment, play modes, lyrics sync and search. One-shots go
 * through [events]; state through [state].
 */
class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val application = app as EighthApplication
    private val prefs = application.prefs
    private val playlistStore = application.playlistStore
    private val artCache = application.artCache
    private val playlistCovers = application.playlistCovers
    private val libraryRepository = application.libraryRepository
    private val lyricsRepository = application.lyricsRepository
    private val connection: PlayerConnection = application.playerConnection

    private val _state = MutableStateFlow(MainUiState(currentTab = prefs.startTab(), startScreen = prefs.getStartScreen()))
    val state: StateFlow<MainUiState> = _state

    /**
     * Un solo punto de escritura del estado: además de la actualización,
     * mantiene [MainUiState.sortedAlbumKeys] coherente con `grouped` y
     * el orden elegido sin recalcularlo en cada recomposición de la UI. Solo se
     * recalcula si cambian las claves o el orden (no al llegar portadas), y
     * se respeta si el bloque ya lo trae calculado (fuera del hilo principal).
     */
    private inline fun updateState(crossinline block: (MainUiState) -> MainUiState) {
        _state.update { current ->
            val next = block(current)
            val stale = next.sortedAlbumKeys === current.sortedAlbumKeys && (
                next.albumOrder != current.albumOrder ||
                    next.albumSort != current.albumSort ||
                    (next.grouped !== current.grouped && next.grouped.keys != current.grouped.keys)
                )
            if (stale) {
                next.copy(sortedAlbumKeys = AlbumGrouper.sortedAlbumKeys(next.grouped, next.albumOrder, next.albumSort))
            } else {
                next
            }
        }
    }

    /**
     * One-shot UI events as a buffered [Channel], not a SharedFlow.
     *
     * `MainScreen` sale de composición al navegar al reproductor completo, así
     * que un aviso emitido mientras el usuario está allí (tema que no se pudo
     * abrir…) se debe conservar. Un `SharedFlow(replay = 1)` lo resolvía mal:
     * reemite el último evento a TODO suscriptor nuevo, con lo que volver a
     * la pantalla principal re-abría el selector de archivos o repetía
     * avisos ya vistos. Un canal con búfer entrega cada evento exactamente
     * una vez y solo a un colector.
     */
    private val eventChannel = Channel<UiEvent>(capacity = EVENT_BUFFER)
    val events: Flow<UiEvent> = eventChannel.receiveAsFlow()

    private val context get() = getApplication<Application>()

    /** Bumps on every library load: cancels stale art loops. */
    private var enrichGen = 0

    private val librarySearch = LibrarySearch()

    /** Rutas cuya portada en pantalla ya no vale: la próxima relectura la saca del archivo. */
    private val artToReread = HashSet<String>()

    /** Portadas pendientes de publicar en `grouped` (solo hilo principal). */
    private val pendingArt = LinkedHashMap<String, ByteArray>()
    private var artFlushJob: Job? = null
    private val artExtractor = AlbumArtExtractor(app)
    private val songDeleter = SongDeleter(app)

    /** Diálogos del sistema para borrar archivos ajenos (los lanza la UI). */
    private val deleteRequestChannel = Channel<SongDeleter.SystemRequest>(capacity = Channel.BUFFERED)
    val deleteRequests: Flow<SongDeleter.SystemRequest> = deleteRequestChannel.receiveAsFlow()

    private val tagEditor = TagEditor(app)

    /** Permisos del sistema para editar archivos ajenos (los lanza la UI). */
    private val writeRequestChannel = Channel<TagEditor.WriteRequest>(capacity = Channel.BUFFERED)
    val writeRequests: Flow<TagEditor.WriteRequest> = writeRequestChannel.receiveAsFlow()

    private var searchDebounceJob: Job? = null
    private var libraryLoadJob: Job? = null
    private var lyricsSyncJob: Job? = null

    @Volatile
    private var lyricsCancelRequested = false

    /** Dedup for the palette schedule (same song never scheduled twice). */
    private var lastPaletteSong: String? = null

    init {
        viewModelScope.launch {
            prefs.migrateLegacyPrefsIfNeeded()
            // Lecturas de prefs: sincronizadas y sub-milisegundo
            // (SharedPreferences es memoria tras la primera carga).
            val savedAlbumOrder = prefs.getAlbumOrder()
            val treeUri = prefs.getTreeUri()
            val savedPaths = prefs.getFilePaths()
            val savedGridColumns = prefs.getGridColumns()
            val savedPlaylists = playlistStore.current
            val savedSort = prefs.getAlbumSort()
            updateState {
                it.copy(albumOrder = savedAlbumOrder, albumSort = savedSort, gridColumns = savedGridColumns, playlists = savedPlaylists)
            }
            // La web del portátil también edita: la pantalla sigue al almacén.
            viewModelScope.launch {
                playlistStore.playlists.collect { list ->
                    updateState { st ->
                        val ids = list.mapTo(HashSet()) { it.id }
                        st.copy(playlists = list, playlistCovers = st.playlistCovers.filterKeys { it in ids })
                    }
                }
            }
            if (savedPlaylists.isNotEmpty()) {
                viewModelScope.launch {
                    val covers = withContext(Dispatchers.IO) { playlistCovers.loadAll(savedPlaylists.map { it.id }) }
                    if (covers.isNotEmpty()) updateState { it.copy(playlistCovers = covers) }
                }
            }

            if (!treeUri.isNullOrEmpty()) {
                loadFromTreeUri(treeUri)
                return@launch
            }
            if (!savedPaths.isNullOrEmpty()) {
                loadSongs(savedPaths)
                return@launch
            }
            updateState { it.copy(initialized = true) }
        }

        // Inicio y listas automáticas: con cada escucha y con cada biblioteca.
        // Por identidad: Song.equals solo mira la ruta y tras editar
        // etiquetas la lista parecería la misma.
        viewModelScope.launch {
            combine(
                application.listeningHistory.plays,
                _state.map { it.songs }.distinctUntilChanged { a, b -> a === b },
            ) { plays, songs -> plays to songs }.collectLatest { (plays, songs) ->
                val grouped = _state.value.grouped
                val insights = withContext(Dispatchers.Default) {
                    LibraryInsights.of(plays, songs, grouped, System.currentTimeMillis())
                }
                updateState { it.copy(insights = insights) }
            }
        }

        // Paleta después del slide (320ms), solo si cambió la canción.
        // Con la revisión del catálogo: una cola restaurada llega sin bytes de
        // portada y el aura se quedaba en el color por defecto aunque la
        // biblioteca la aportara después.
        viewModelScope.launch {
            combine(PlayerBus.queue, PlayerBus.queueIndex, PlaybackCatalog.revision) { q, i, _ ->
                q.getOrNull(i)?.withCatalogArt()
            }
                .collect { song ->
                    val uri = song?.playUri
                    val key = uri?.let { it + (if (song.albumArt != null) "#art" else "") }
                    if (uri == null || key == lastPaletteSong) return@collect
                    lastPaletteSong = key
                    val art = song.albumArt
                    delay(320)
                    if (PlayerBus.currentSong?.playUri == uri) {
                        AuraPalette.updateForArt(art)
                    }
                }
        }

        // Copia importada: ajustes, portadas de listas y biblioteca nuevos.
        viewModelScope.launch {
            Backup.imports.drop(1).collect {
                val covers = withContext(Dispatchers.IO) { playlistCovers.loadAll(playlistStore.current.map { it.id }) }
                updateState {
                    it.copy(
                        albumOrder = prefs.getAlbumOrder(),
                        albumSort = prefs.getAlbumSort(),
                        gridColumns = prefs.getGridColumns(),
                        startScreen = prefs.getStartScreen(),
                        playlistCovers = covers,
                    )
                }
                reloadLibrary()
            }
        }

        // Resultado de playQueueList: avisa de temas que no se pudieron abrir.
        viewModelScope.launch {
            var lastSeq = 0
            PlayerBus.lastResult.collect { result ->
                if (result.seq == lastSeq) return@collect
                lastSeq = result.seq
                val failed = result.failed
                updateState { it.copy(lastFailedCount = failed) }
                if (failed > 0) {
                    eventChannel.send(
                        UiEvent.ShowNotification(
                            text = if (failed == 1) {
                                "1 canción no se pudo abrir (fichero movido o sin permiso)"
                            } else {
                                "$failed canciones no se pudieron abrir (se omitieron)"
                            },
                            icon = Icons.Rounded.WarningAmber,
                            tint = ORANGE,
                            durationMs = 3000,
                        )
                    )
                }
            }
        }
    }

    // ---- Library loading ----

    fun pickFolder(treeUri: String) {
        loadFromTreeUri(treeUri)
    }

    /** Result of the OpenMultipleDocuments picker; empty = cancelled. */
    fun loadFiles(paths: List<String>) {
        if (paths.isEmpty()) {
            // Fallback cancelado: fin del spinner.
            updateState { it.copy(loading = false, initialized = true) }
            return
        }
        loadSongs(paths)
    }

    /** [silent]: relee sin spinner, en segundo plano. */
    private fun startLibraryLoad(silent: Boolean = false, block: suspend (Int) -> Unit) {
        libraryLoadJob?.cancel()
        val gen = ++enrichGen
        if (!silent) updateState { it.copy(loading = true) }
        libraryLoadJob = viewModelScope.launch {
            try {
                block(gen)
            } catch (ce: kotlinx.coroutines.CancellationException) {
                throw ce
            } catch (_: Exception) {
                if (gen == enrichGen) {
                    eventChannel.send(UiEvent.ShowSnackbar("No se pudo cargar la biblioteca"))
                }
            } finally {
                if (gen == enrichGen) updateState { it.copy(loading = false, initialized = true, coversReady = true) }
            }
        }
    }

    fun loadFromTreeUri(treeUri: String, silent: Boolean = false) {
        startLibraryLoad(silent) { gen ->
            val result = libraryRepository.loadFromTreeUri(treeUri)
            var songs = result.songs
            var scanned = emptyList<String>()
            if (songs.isNullOrEmpty() && result.folderScanned) {
                val dirPath = libraryRepository.resolveFolderPath(treeUri)
                scanned = dirPath?.let { libraryRepository.scanDirectoryForAudio(it) } ?: emptyList()
                if (scanned.isNotEmpty()) songs = libraryRepository.parseMetadataForPaths(scanned)
            }
            if (gen != enrichGen) return@startLibraryLoad
            if (songs.isNullOrEmpty()) {
                if (!silent) eventChannel.send(UiEvent.ShowSnackbar("No hay canciones en esa carpeta. Añade audio y vuelve a elegirla"))
                return@startLibraryLoad
            }
            prefs.setLibrarySource(treeUri, scanned)
            applyLibrary(songs, gen, silent)
        }
    }

    fun loadSongs(paths: List<String>, persistPaths: Boolean = true, silent: Boolean = false) {
        startLibraryLoad(silent) { gen ->
            val newSongs = libraryRepository.parseMetadataForPaths(paths)
            if (gen != enrichGen) return@startLibraryLoad
            if (persistPaths) prefs.setLibrarySource(null, paths)
            applyLibrary(newSongs, gen, silent)
        }
    }

    /**
     * Relectura en segundo plano ([silent]): conserva las portadas que ya se
     * ven, menos las de [artToReread], para que nada parpadee.
     */
    private suspend fun applyLibrary(newSongs: List<Song>, gen: Int, silent: Boolean = false) {
        if (gen != enrichGen) return
        val art = if (silent) _state.value.artByPath().apply { keys.removeAll(artToReread) } else HashMap()
        artToReread.clear()
        if (!showLibrary(newSongs, art, keepCovers = silent) { gen == enrichGen }) return
        restoreCachedArt(gen)
        // Antes de extraer: el enriquecimiento salta los álbumes que ya
        // tienen portada en `grouped`.
        flushArt()
        if (gen == enrichGen) updateState { it.copy(coversReady = true) }
        enrichAlbumArt(gen)
        flushArt()
    }

    /**
     * Publica [newSongs] como biblioteca en la pantalla, el catálogo, la
     * búsqueda y la web, con las portadas de [art] (por ruta).
     */
    private suspend fun showLibrary(
        newSongs: List<Song>,
        art: Map<String, ByteArray>,
        keepCovers: Boolean,
        valid: () -> Boolean = { true },
    ): Boolean {
        // Agrupar, ordenar e indexar una biblioteca grande es CPU pura: fuera
        // del hilo principal y fuera del lambda CAS de `update` (que puede
        // reintentarse).
        val albumOrder = _state.value.albumOrder
        val albumSort = _state.value.albumSort
        val (grouped, sortedKeys) = withContext(Dispatchers.Default) {
            val g = AlbumGrouper.groupByAlbum(newSongs).let { plain -> if (art.isEmpty()) plain else plain.mapValues { withArt(it.value, art) } }
            g to AlbumGrouper.sortedAlbumKeys(g, albumOrder, albumSort)
        }
        if (!valid()) return false
        pendingArt.clear()
        artFlushJob?.cancel()
        updateState {
            it.copy(
                songs = newSongs,
                grouped = grouped,
                coversReady = keepCovers && it.coversReady,
                // Song solo compara la ruta: sin esto, un cambio de etiquetas no se vería.
                artVersion = it.artVersion + 1,
                sortedAlbumKeys = if (it.albumOrder == albumOrder && it.albumSort == albumSort) {
                    sortedKeys
                } else {
                    AlbumGrouper.sortedAlbumKeys(grouped, it.albumOrder, it.albumSort)
                },
                initialized = true,
                loading = false,
            )
        }
        rebuildIndex()
        // Catálogo = biblioteca actual: el panel de artista del reproductor
        // agrupa desde aquí y antes solo veía las canciones ya reproducidas.
        PlaybackCatalog.replaceAll(_state.value.grouped.values.flatten())
        application.appScope.launch { Backup.relink(application, newSongs) }
        // La web del ordenador ve la misma biblioteca que la pantalla.
        RemoteLibrary.publish(newSongs, grouped)
        return true
    }

    /** Cada canción con su portada; las que no tienen, con la de su álbum. */
    private fun withArt(songs: List<Song>, art: Map<String, ByteArray>): List<Song> {
        val shared = songs.firstNotNullOfOrNull { art[it.path] } ?: return songs
        return songs.map { it.copy(albumArt = art[it.path] ?: shared) }
    }

    private fun MainUiState.artByPath(): HashMap<String, ByteArray> {
        val out = HashMap<String, ByteArray>(songs.size * 2)
        for (album in grouped.values) for (s in album) s.albumArt?.let { out[s.path] = it }
        return out
    }

    /** Índice de búsqueda de la biblioteca actual. */
    private suspend fun rebuildIndex() {
        val snapshot = _state.value
        withContext(Dispatchers.Default) {
            librarySearch.rebuild(snapshot.sortedAlbumKeys, snapshot.grouped, snapshot.songs.size)
        }
    }

    // ---- Album art: disk cache + enrichment ----

    /**
     * Ejecuta [block] para cada álbum sin portada, [ART_WORKERS] a la vez: el
     * retriever es lento y en serie una biblioteca grande tarda demasiado. La
     * generación [gen] descarta trabajo obsoleto si la biblioteca se recarga
     * a mitad.
     */
    private suspend fun forEachAlbumMissingArt(gen: Int, block: suspend (key: String, albumSongs: List<Song>) -> Unit) {
        val entries = _state.value.grouped.entries.toList()
        val gate = Semaphore(ART_WORKERS)
        coroutineScope {
            for ((key, albumSongs) in entries) {
                if (gen != enrichGen || !_state.value.initialized) return@coroutineScope
                if (albumSongs.any { it.albumArt != null }) continue
                launch {
                    gate.withPermit {
                        if (gen == enrichGen) block(key, albumSongs)
                    }
                }
            }
        }
    }

    private suspend fun restoreCachedArt(gen: Int) = forEachAlbumMissingArt(gen) { key, albumSongs ->
        val cached = artCache.loadCachedAlbumArt(key, Artists.albumArtistFor(albumSongs))
        if (gen != enrichGen || cached == null) return@forEachAlbumMissingArt
        assignArt(key, cached)
        publishArtForCurrentIfIn(albumSongs, cached)
    }

    private suspend fun enrichAlbumArt(gen: Int) = forEachAlbumMissingArt(gen) { key, albumSongs ->
        val bytes = artExtractor.extract(albumSongs) { gen != enrichGen }
        if (gen != enrichGen || bytes == null) return@forEachAlbumMissingArt
        assignArt(key, bytes)
        publishArtForCurrentIfIn(albumSongs, bytes)
        artCache.cacheAlbumArt(key, bytes, Artists.albumArtistFor(albumSongs))
    }

    /** Si el tema actual es del álbum, re-publica el MediaItem y la paleta. */
    private fun publishArtForCurrentIfIn(albumSongs: List<Song>, bytes: ByteArray) {
        val curUri = PlayerBus.currentSong?.playUri ?: return
        if (albumSongs.any { it.playUri == curUri }) {
            connection.launch { refreshArt() }
            viewModelScope.launch { AuraPalette.updateForArt(bytes) }
        }
    }

    /**
     * Publica la portada de un álbum. Solo reescribe su álbum
     * (O(pistas del álbum)): tocar `songs` obligaba a mapear
     * la biblioteca entera por CADA álbum, o sea
     * O(álbumes × pistas) en la primera carga. `songs`
     * conserva las referencias sin arte (el mapa `grouped`
     * es quien lo porta); la unión para "Aleatorio Todo" se
     * hace una sola vez en [playShuffled].
     */
    private fun assignArt(albumKey: String, bytes: ByteArray) {
        val albumSongs = _state.value.grouped[albumKey] ?: return
        // El catálogo al momento: el servicio y la paleta lo leen ya.
        PlaybackCatalog.putAll(albumSongs.map { it.copy(albumArt = bytes) })
        // `grouped` por lotes: copiar el mapa por cada álbum era
        // O(álbumes²) en la primera carga.
        pendingArt[albumKey] = bytes
        if (artFlushJob?.isActive != true) {
            artFlushJob = viewModelScope.launch {
                delay(ART_FLUSH_MS)
                flushArt()
            }
        }
    }

    /** Publica de una vez en `grouped` las portadas acumuladas. */
    private fun flushArt() {
        if (pendingArt.isEmpty()) return
        val batch = pendingArt.toMap()
        pendingArt.clear()
        updateState { st ->
            var grouped: MutableMap<String, List<Song>>? = null
            for ((key, bytes) in batch) {
                val albumSongs = st.grouped[key] ?: continue
                val target = grouped ?: st.grouped.toMutableMap().also { grouped = it }
                target[key] = albumSongs.map { it.copy(albumArt = bytes) }
            }
            grouped?.let { st.copy(grouped = it, artVersion = st.artVersion + 1) } ?: st
        }
    }

    /**
     * Lista plana con portadas (O(S), una vez por llamada):
     * `songs` conserva las canciones sin arte — el mapa
     * `grouped` es quien lo porta — y "Aleatorio Todo"
     * necesita las portadas en la cola (mini-player,
     * carátula de pantalla completa).
     */
    private fun MainUiState.songsWithArt(): List<Song> {
        if (songs.isEmpty()) return songs
        val artByPath = artByPath()
        if (artByPath.isEmpty()) return songs
        return songs.map { s ->
            if (s.albumArt != null) s else artByPath[s.path]?.let { s.copy(albumArt = it) } ?: s
        }
    }

    // ---- Play modes ----

    fun playQueueList(
        list: List<Song>,
        initialIndex: Int = 0,
        label: String,
        autoPlay: Boolean = true,
        shuffled: Boolean = false,
        resumeIfSameSong: Boolean = false,
    ) {
        if (list.isEmpty()) return
        val clamped = initialIndex.coerceIn(0, list.size - 1)
        schedulePaletteAfterSlide(list[clamped])
        connection.launch {
            playQueue(
                list,
                initialIndex = clamped,
                label = label,
                autoPlay = autoPlay,
                shuffled = shuffled,
                resumeIfSameSong = resumeIfSameSong,
            )
        }
    }

    /** Paleta DESPUÉS de la animación del mini-player (340ms). */
    private fun schedulePaletteAfterSlide(song: Song) {
        val uri = song.playUri
        if (uri == lastPaletteSong) return
        lastPaletteSong = uri
        val art = song.albumArt
        viewModelScope.launch {
            delay(340)
            if (PlayerBus.currentSong?.playUri == uri) AuraPalette.updateForArt(art)
        }
    }

    private fun playShuffledList(list: List<Song>, label: String) {
        if (list.isEmpty()) return
        val currentIndex = list.indexOfFirst { it.playUri == PlayerBus.currentSong?.playUri }
        playQueueList(
            list,
            initialIndex = if (currentIndex >= 0) currentIndex else list.indices.random(),
            label = label,
            autoPlay = if (currentIndex >= 0) PlayerBus.playing.value else true,
            resumeIfSameSong = currentIndex >= 0,
            shuffled = true,
        )
    }

    fun playShuffled() {
        playShuffledList(_state.value.songsWithArt(), "Aleatorio Todo")
    }

    fun playAlbum(albumName: String, albumSongs: List<Song>, startIndex: Int = 0) {
        playQueueList(albumSongs, initialIndex = startIndex, label = albumName)
    }

    fun playAlbumShuffled(albumName: String, albumSongs: List<Song>) {
        playShuffledList(albumSongs, "$albumName (Aleatorio)")
    }

    fun playSelectedShuffle() {
        val st = _state.value
        if (st.selectedAlbums.isEmpty()) return
        val list = st.selectedAlbums.flatMap { AlbumGrouper.songsOfKey(st.grouped, it) ?: emptyList() }
        playShuffledList(list, "Aleatorio de Selección")
        // La selección se hace en Álbumes o en Canciones: se queda en esa pestaña.
        updateState {
            it.copy(selectedAlbums = emptySet(), currentTab = if (it.currentTab == ViewTab.SONGS) ViewTab.SONGS else ViewTab.ALBUMS)
        }
    }

    // ---- Borrar del teléfono ----

    /** Borra [songs] del almacenamiento; ya confirmado por el usuario. */
    fun deleteSongs(songs: List<Song>) {
        if (songs.isEmpty()) return
        viewModelScope.launch {
            val result = songDeleter.delete(songs, prefs.getTreeUri())
            if (result.deleted.isNotEmpty()) removeFromLibrary(result.deleted)
            result.request?.let { deleteRequestChannel.send(it) }
            reportDeleted(result.deleted.size, result.failed.size)
        }
    }

    /** Respuesta al diálogo del sistema de [SongDeleter.SystemRequest]. */
    fun onDeleteRequestResult(request: SongDeleter.SystemRequest, accepted: Boolean) {
        if (!accepted) return
        if (request.systemDeletes) {
            viewModelScope.launch {
                removeFromLibrary(request.songs)
                reportDeleted(request.songs.size, 0)
            }
        } else {
            // Android 10: el permiso es por archivo; el siguiente vuelve a preguntar.
            deleteSongs(request.songs)
        }
    }

    private fun reportDeleted(deleted: Int, failed: Int) {
        val event = when {
            failed > 0 -> UiEvent.ShowNotification(
                text = if (failed == 1) "1 canción no se pudo borrar" else "$failed canciones no se pudieron borrar",
                icon = Icons.Rounded.WarningAmber,
                tint = ORANGE,
                durationMs = 3000,
            )
            deleted > 0 -> UiEvent.ShowNotification(
                text = if (deleted == 1) "Canción borrada" else "$deleted canciones borradas",
                icon = Icons.Rounded.DeleteOutline,
            )
            else -> return
        }
        eventChannel.trySend(event)
    }

    /**
     * Quita las canciones borradas de la biblioteca, las playlists y la cola
     * sin releer la carpeta (se conservan las portadas ya cargadas).
     */
    private suspend fun removeFromLibrary(deleted: List<Song>) {
        val paths = deleted.mapTo(HashSet()) { it.path }
        updateState { st ->
            val grouped = LinkedHashMap<String, List<Song>>(st.grouped.size)
            for ((key, albumSongs) in st.grouped) {
                val rest = albumSongs.filterNot { it.path in paths }
                if (rest.isNotEmpty()) grouped[key] = rest
            }
            st.copy(
                songs = st.songs.filterNot { it.path in paths },
                grouped = grouped,
                sortedAlbumKeys = st.sortedAlbumKeys.filter { it in grouped },
                selectedAlbums = st.selectedAlbums.filterTo(HashSet()) { it in grouped },
                artVersion = st.artVersion + 1,
            )
        }
        val snapshot = _state.value
        rebuildIndex()
        if (snapshot.searchQuery.isNotEmpty()) updateSearchQuery(snapshot.searchQuery)
        PlaybackCatalog.replaceAll(snapshot.grouped.values.flatten())
        RemoteLibrary.publish(snapshot.songs, snapshot.grouped)

        editPlaylists { PlaylistEdits.removeEverywhere(it, paths) }
        // De atrás adelante: cada borrado no mueve los índices pendientes.
        val queued = PlayerBus.queue.value.withIndex().filter { it.value.path in paths }.map { it.index }
        if (queued.isNotEmpty()) connection.launch { for (i in queued.asReversed()) removeAt(i) }
        // Biblioteca de archivos sueltos: que no vuelvan al reabrir.
        val savedPaths = prefs.getFilePaths()
        if (!savedPaths.isNullOrEmpty() && savedPaths.any { it in paths }) {
            prefs.setLibrarySource(prefs.getTreeUri(), savedPaths.filterNot { it in paths })
        }
    }

    // ---- Editar etiquetas ----

    suspend fun readTags(song: Song): Map<TagField, String> = tagEditor.read(song)

    /** Extensiones de [songs] ("mp3"…), para saber si admiten portada. */
    suspend fun fileExtensions(songs: List<Song>): Set<String> =
        withContext(Dispatchers.IO) { songs.mapTo(HashSet()) { tagEditor.fileExtension(it) } }

    /** Imagen elegida por el usuario, recortada al cuadrado para incrustarla. */
    suspend fun coverFromImage(uri: android.net.Uri): ByteArray? =
        withContext(Dispatchers.IO) { playlistCovers.squareJpeg(uri, COVER_SIZE) }

    /**
     * Enseña los cambios al momento, los escribe en los archivos y relee la
     * biblioteca; lo que no se pudo guardar vuelve a como estaba.
     */
    fun editTags(edits: List<TagEditor.Edit>) {
        val pending = edits.filterNot { it.changes.isEmpty }
        if (pending.isEmpty()) return
        viewModelScope.launch {
            if (pending.size > 1) {
                eventChannel.send(
                    UiEvent.ShowNotification("Guardando ${pending.size} canciones…", Icons.Rounded.Edit, durationMs = 2500),
                )
            }
            showEdits(pending)
            val result = tagEditor.apply(pending, prefs.getTreeUri())
            for (edit in result.edited) if (edit.changes.cover != CoverChange.Keep) artCache.forgetSong(edit.song)
            if (result.failed.isNotEmpty()) undoEdits(result.failed) else if (result.edited.isNotEmpty()) reloadLibrary()
            connection.launch { refreshSongs() }
            result.request?.let { writeRequestChannel.send(it) }
            val failed = result.failed.size
            val edited = result.edited.size
            val event = when {
                failed > 0 -> UiEvent.ShowNotification(
                    text = if (failed == 1) "1 canción no se pudo editar" else "$failed canciones no se pudieron editar",
                    icon = Icons.Rounded.WarningAmber,
                    tint = ORANGE,
                    durationMs = 3000,
                )
                edited > 0 && result.request == null -> UiEvent.ShowNotification(
                    text = if (edited == 1) "Cambios guardados" else "$edited canciones editadas",
                    icon = Icons.Rounded.CheckCircle,
                )
                else -> null
            }
            event?.let { eventChannel.send(it) }
        }
    }

    /** Respuesta al permiso del sistema: con él, se reintenta. */
    fun onWriteRequestResult(request: TagEditor.WriteRequest, accepted: Boolean) {
        if (accepted) editTags(request.edits) else undoEdits(request.edits)
    }

    /** Los cambios en pantalla, la cola y la notificación, antes de tocar los archivos. */
    private suspend fun showEdits(edits: List<TagEditor.Edit>) {
        val changes = edits.associate { it.song.path to it.changes }
        val before = _state.value
        val art = before.artByPath()
        for ((path, change) in changes) when (val cover = change.cover) {
            CoverChange.Keep -> Unit
            CoverChange.Remove -> art.remove(path)
            is CoverChange.Replace -> art[path] = cover.jpeg
        }
        showLibrary(before.songs.map { s -> changes[s.path]?.let(s::withTags) ?: s }, art, keepCovers = true)
        val after = _state.value
        // Portada nueva o quitada: la de la caché ya no vale.
        val coverPaths = changes.filterValues { it.cover != CoverChange.Keep }.keys
        if (coverPaths.isNotEmpty()) {
            for ((key, songs) in before.grouped.entries + after.grouped.entries) {
                if (songs.any { it.path in coverPaths }) artCache.removeAlbumArt(key, Artists.albumArtistFor(songs))
            }
        }
        keepAlbumPlaces(before.grouped, after.grouped)
        if (after.searching && after.searchQuery.isNotEmpty()) updateSearchQuery(after.searchQuery)
        connection.launch { refreshSongs() }
        val current = PlayerBus.currentSong?.path
        if (current != null && current in coverPaths) AuraPalette.updateForArt(art[current])
    }

    /** Un álbum renombrado conserva su sitio en el orden a mano. */
    private suspend fun keepAlbumPlaces(before: Map<String, List<Song>>, after: Map<String, List<Song>>) {
        val order = _state.value.albumOrder
        val renamed = order.map { key ->
            if (key in after) key else before[key]?.let { liveAlbum(key, it, after) }?.first?.takeIf { it !in order } ?: key
        }.distinct()
        if (renamed == order) return
        prefs.saveAlbumOrder(renamed)
        updateState { it.copy(albumOrder = renamed) }
    }

    /** No se guardaron: se vuelve a lo que dicen los archivos. */
    private fun undoEdits(edits: List<TagEditor.Edit>) {
        for (edit in edits) if (edit.changes.cover != CoverChange.Keep) artToReread += edit.song.path
        reloadLibrary()
        viewModelScope.launch {
            libraryLoadJob?.join()
            connection.launch { refreshSongs() }
        }
    }

    /** Relee la biblioteca de donde vino, sin parpadeos. */
    private fun reloadLibrary() {
        val treeUri = prefs.getTreeUri()
        val paths = prefs.getFilePaths()
        when {
            !treeUri.isNullOrEmpty() -> loadFromTreeUri(treeUri, silent = true)
            !paths.isNullOrEmpty() -> loadSongs(paths, persistPaths = false, silent = true)
        }
    }

    // ---- Queue ----

    fun addToQueueNext(song: Song) {
        connection.launch { addNext(song) }
        eventChannel.trySend(UiEvent.ShowSnackbar("Añadida a continuación: ${song.displayTitle}"))
    }

    fun addToQueueEnd(song: Song) {
        connection.launch { addEnd(song) }
        eventChannel.trySend(UiEvent.ShowSnackbar("Añadida al final de la cola: ${song.displayTitle}"))
    }

    fun removeFromQueue(index: Int) {
        connection.launch { removeAt(index) }
    }

    /** RAW drop index (post-removal position): QueueManager adjusts internally. */
    fun reorderQueue(oldIndex: Int, newIndex: Int) {
        connection.launch { move(oldIndex, newIndex) }
    }

    fun seekToIndex(index: Int) {
        connection.launch { seekToIndex(index) }
    }

    fun toggleQueueShuffle(enable: Boolean) {
        connection.launch { setShuffled(enable) }
    }

    fun cycleLoopMode() {
        connection.launch { cycleLoop() }
    }

    // ---- Selection / tabs / search ----

    fun toggleAlbum(album: String) {
        updateState {
            val next = it.selectedAlbums.toMutableSet()
            if (!next.add(album)) next.remove(album)
            it.copy(selectedAlbums = next)
        }
    }

    fun clearSelection() {
        updateState { it.copy(selectedAlbums = emptySet()) }
    }

    fun reorderAlbums(newOrder: List<String>) {
        viewModelScope.launch {
            // Sin runCatching: se tragaría la cancelación del ViewModel.
            prefs.saveAlbumOrder(newOrder)
            updateState { it.copy(albumOrder = newOrder, albumOrderChanged = true) }
        }
    }

    /** El orden a mano se conserva aunque se elija otro. */
    fun setAlbumSort(sort: AlbumSort) {
        viewModelScope.launch { prefs.setAlbumSort(sort) }
        updateState { it.copy(albumSort = sort) }
    }

    /** null = "pantalla" (auto). Persistido y reflejado al instante. */
    fun setGridColumns(n: Int?) {
        viewModelScope.launch { prefs.setGridColumns(n) }
        updateState { it.copy(gridColumns = n) }
    }

    // ---- Playlists ----

    /** Crea la playlist (con [songs] si se crea desde "Añadir a playlist"). */
    fun createPlaylist(name: String, songs: List<Song> = emptyList()) {
        val clean = PlaylistCodec.cleanName(name).ifEmpty { "Nueva playlist" }
        val id = PlaylistEdits.newId()
        editPlaylists { PlaylistEdits.create(it, id, clean, songs.map { s -> s.path }) }
        eventChannel.trySend(
            UiEvent.ShowSnackbar(
                if (songs.isEmpty()) "Playlist creada: $clean"
                else "Añadida a la nueva playlist $clean",
            ),
        )
    }

    fun renamePlaylist(id: String, name: String) {
        editPlaylists { PlaylistEdits.rename(it, id, name) }
    }

    fun deletePlaylist(id: String) {
        val removed = _state.value.playlists.firstOrNull { it.id == id } ?: return
        editPlaylists { PlaylistEdits.delete(it, id) }
        viewModelScope.launch(Dispatchers.IO) { playlistCovers.delete(id) }
        eventChannel.trySend(UiEvent.ShowSnackbar("Playlist eliminada: ${removed.name}"))
    }

    /** Portada propia desde una imagen elegida por el usuario (recortada al cuadrado). */
    fun setPlaylistCover(id: String, image: android.net.Uri) {
        viewModelScope.launch {
            val bytes = withContext(Dispatchers.IO) { playlistCovers.save(id, image) }
            if (bytes == null) {
                eventChannel.trySend(UiEvent.ShowSnackbar("No se pudo usar esa imagen"))
                return@launch
            }
            // Borrada mientras se guardaba: no deja una portada huérfana.
            if (_state.value.playlists.none { it.id == id }) {
                withContext(Dispatchers.IO) { playlistCovers.delete(id) }
                return@launch
            }
            updateState { it.copy(playlistCovers = it.playlistCovers + (id to bytes)) }
        }
    }

    /** Vuelve a la portada automática (carátulas de sus canciones). */
    fun removePlaylistCover(id: String) {
        updateState { it.copy(playlistCovers = it.playlistCovers - id) }
        viewModelScope.launch(Dispatchers.IO) { playlistCovers.delete(id) }
    }

    /** Añade al final, sin duplicar canciones que ya estaban. */
    fun addToPlaylist(id: String, songs: List<Song>) {
        val target = _state.value.playlists.firstOrNull { it.id == id } ?: return
        val present = target.songPaths.toHashSet()
        val fresh = songs.map { it.path }.distinct().filter { it !in present }
        if (fresh.isNotEmpty()) editPlaylists { PlaylistEdits.add(it, id, fresh) }
        val text = when {
            fresh.isEmpty() -> "Ya estaba en ${target.name}"
            songs.size == 1 -> "Añadida a ${target.name}"
            else -> "${fresh.size} canciones añadidas a ${target.name}"
        }
        eventChannel.trySend(UiEvent.ShowSnackbar(text))
    }

    fun removeFromPlaylist(id: String, path: String) {
        editPlaylists { PlaylistEdits.remove(it, id, listOf(path)) }
    }

    fun playPlaylist(playlist: Playlist, songs: List<Song>, startIndex: Int = 0) {
        playQueueList(songs, initialIndex = startIndex, label = playlist.name)
    }

    fun playPlaylistShuffled(playlist: Playlist, songs: List<Song>) {
        playShuffledList(songs, "${playlist.name} (Aleatorio)")
    }

    /** Cambia las playlists en el almacén compartido; el estado lo sigue (ver init). */
    private fun editPlaylists(transform: (List<Playlist>) -> List<Playlist>) {
        val list = playlistStore.update(transform)
        updateState { it.copy(playlists = list) }
    }

    fun setStartScreen(screen: StartScreen) {
        viewModelScope.launch { prefs.setStartScreen(screen) }
        updateState { it.copy(startScreen = screen) }
    }

    fun setTab(tab: ViewTab) {
        prefs.saveLastTab(tab)
        updateState { it.copy(currentTab = tab) }
    }

    fun setReordering(v: Boolean) {
        // Arrastrar portadas solo tiene sentido en el orden a mano.
        if (v && _state.value.albumSort != AlbumSort.MANUAL) setAlbumSort(AlbumSort.MANUAL)
        updateState { it.copy(reordering = v) }
    }

    /** La UI notificó el reordenado: evita un segundo aviso al salir de nuevo. */
    fun consumeAlbumOrderChanged() {
        updateState { it.copy(albumOrderChanged = false) }
    }

    fun startSearch() {
        updateState { it.copy(searching = true, searchQuery = "", searchResults = SearchResults()) }
    }

    fun closeSearch() {
        searchDebounceJob?.cancel()
        updateState { it.copy(searching = false, searchQuery = "", searchResults = SearchResults()) }
    }

    fun updateSearchQuery(q: String) {
        updateState { it.copy(searchQuery = q) }
        searchDebounceJob?.cancel()
        searchDebounceJob = viewModelScope.launch {
            delay(250)
            if (!_state.value.searching) return@launch
            val grouped = _state.value.grouped
            val (songs, artists) = withContext(Dispatchers.Default) {
                librarySearch.search(q, grouped) to librarySearch.searchArtists(q)
            }
            // Primero artistas y canciones; las letras (lectura de disco la
            // primera vez) llegan después sin retrasar el resto.
            updateState { it.copy(searchResults = SearchResults(artists = artists, songs = songs)) }
            val entries = withContext(Dispatchers.Default) { librarySearch.entries() }
            val albumOf = entries.associate { (albumKey, song) -> song.path to albumKey }
            val lyricHits = lyricsRepository.searchLyrics(q, entries.map { it.second })
            if (lyricHits.isEmpty()) return@launch
            val lyrics = lyricHits.mapNotNull { (song, line) ->
                albumOf[song.path]?.let { albumKey ->
                    val withArt = grouped[albumKey]?.firstOrNull { it.path == song.path } ?: song
                    LyricHit(albumKey, withArt, line)
                }
            }
            updateState { it.copy(searchResults = it.searchResults.copy(lyrics = lyrics)) }
        }
    }

    // ---- Info / cache ----

    /** Artistas únicos normalizados (feat. no duplica; "Tyler, The Creator" es 1). */
    fun countUniqueArtists(): Int {
        val set = HashSet<String>()
        for (s in _state.value.songs) {
            for (a in Artists.parseArtists(s.artist)) {
                if (a.isNotEmpty()) set.add(Artists.normalize(a))
            }
        }
        return set.size
    }

    /** Limpieza manual de caché de portadas (regenerable). */
    fun clearArtCache(onResult: (Int) -> Unit) {
        viewModelScope.launch {
            onResult(artCache.clearArtCache())
        }
    }

    // ---- Lyrics sync ----

    fun cancelLyricsSync() {
        lyricsCancelRequested = true
        lyricsSyncJob?.cancel()
    }

    /**
     * Sync manual desde el menú: verifica faltantes, descarga y emite el
     * resultado como notificación. Segunda pulsación mientras sincroniza
     * cancela (el menú solo llama aquí).
     */
    fun syncLyrics() {
        val songs = _state.value.songs
        if (songs.isEmpty()) {
            viewModelScope.launch {
                eventChannel.send(
                    UiEvent.ShowNotification("No hay canciones cargadas", Icons.Rounded.WarningAmber, EighthTheme.TextSecondary)
                )
            }
            return
        }
        if (_state.value.lyricsSyncing) {
            cancelLyricsSync()
            viewModelScope.launch {
                eventChannel.send(UiEvent.ShowNotification("Cancelando sincronización...", Icons.Rounded.Cancel))
            }
            return
        }
        lyricsSyncJob?.cancel()
        lyricsSyncJob = viewModelScope.launch {
            eventChannel.send(UiEvent.ShowNotification("Verificando letras...", Icons.Rounded.Search, durationMs = 1000))

            updateState { it.copy(lyricsSyncing = true, lyricsSyncedCount = 0, lyricsTotalToSync = songs.size) }
            lyricsCancelRequested = false
            try {
                lyricsRepository.purgeEmptyLrc()
                val lrcNames = lyricsRepository.cachedLrcNames()
                var missing = 0
                for (s in songs) {
                    currentCoroutineContext().ensureActive()
                    if (lyricsCancelRequested) break
                    if (!lyricsRepository.hasLrcIn(lrcNames, s)) missing++
                }
                if (lyricsCancelRequested) {
                    updateState { it.copy(lyricsSyncing = false) }
                    eventChannel.send(UiEvent.ShowNotification("Sincronización cancelada", Icons.Rounded.Cancel))
                    return@launch
                }
                if (missing == 0) {
                    updateState { it.copy(lyricsSyncing = false) }
                    eventChannel.send(
                        UiEvent.ShowNotification(
                            "Ya están todas las letras (${songs.size}/${songs.size})",
                            Icons.Rounded.CheckCircle,
                            GREEN,
                        )
                    )
                    return@launch
                }
                eventChannel.send(
                    UiEvent.ShowNotification("Faltan $missing letras, descargando...", Icons.Rounded.Download, durationMs = 2000)
                )
                val fetched = lyricsRepository.syncMissing(
                    songs,
                    onProgress = { done, total ->
                        if (done % 5 == 0 || done == total) {
                            updateState { it.copy(lyricsSyncedCount = done, lyricsTotalToSync = total) }
                        }
                    },
                    shouldCancel = { lyricsCancelRequested },
                )
                updateState { it.copy(lyricsSyncing = false) }
                if (lyricsCancelRequested) {
                    eventChannel.send(
                        UiEvent.ShowNotification(
                            "Sincronización cancelada ($fetched/$missing descargadas)",
                            Icons.Rounded.Cancel,
                        )
                    )
                    return@launch
                }
                when {
                    fetched == missing -> eventChannel.send(
                        UiEvent.ShowNotification(
                            "Ya están todas las letras (descargadas $fetched/$missing)",
                            Icons.Rounded.CheckCircle,
                            GREEN,
                        )
                    )
                    fetched > 0 -> eventChannel.send(
                        UiEvent.ShowNotification(
                            "Descargadas $fetched de $missing letras.",
                            Icons.Rounded.CheckCircle,
                            GREEN,
                        )
                    )
                    else -> eventChannel.send(
                        UiEvent.ShowNotification(
                            "No se encontraron $missing letras nuevas",
                            Icons.Rounded.Info,
                            EighthTheme.TextSecondary,
                        )
                    )
                }
            } catch (ce: kotlinx.coroutines.CancellationException) {
                updateState { it.copy(lyricsSyncing = false) }
                eventChannel.send(UiEvent.ShowNotification("Sincronización cancelada", Icons.Rounded.Cancel))
            } catch (_: Exception) {
                updateState { it.copy(lyricsSyncing = false) }
            }
        }
    }

    private companion object {
        /**
         * Eventos pendientes mientras `MainScreen` no está en composición (el
         * reproductor/letras la expulsan). Con búfer lleno, `trySend` de los
         * avisos de cola se descarta; los que importan (`send`) esperan.
         */
        const val EVENT_BUFFER = 16

        /** Extracciones concurrentes de portada (retriever es costoso). */
        const val ART_WORKERS = 4

        /** Ventana para agrupar portadas antes de publicarlas en `grouped`. */
        const val ART_FLUSH_MS = 150L

        /** Lado de las portadas que se incrustan en los archivos. */
        const val COVER_SIZE = 1200

        val ORANGE = Color(0xFFFFB74D) // Colors.orange.shade300
        val GREEN = Color(0xFF66BB6A) // Colors.green.shade400
    }
}
