package com.xly.u_8th.playback

import android.content.Intent
import android.os.Bundle
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.PlaybackException
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaMetadata
import androidx.media3.session.CommandButton
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaConstants
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import com.xly.u_8th.auto.AutoArtProvider
import com.xly.u_8th.auto.AutoLibrary
import com.xly.u_8th.auto.AutoLibraryStore
import com.xly.u_8th.auto.AutoNode
import com.xly.u_8th.auto.AutoQueue
import com.xly.u_8th.data.ArtCache
import com.xly.u_8th.domain.ListenTracker
import com.xly.u_8th.domain.LoopMode
import com.xly.u_8th.domain.Song
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import com.xly.u_8th.EighthApplication

/**
 * Minimal service dependency seam. MediaSessionService is instantiated by the
 * system (no-arg constructor only), so runtime deps resolve through here.
 * The integrator wires [shuffleAllLibrary] to the data layer at app startup.
 */
object PlaybackGraph {

    @Volatile
    var shuffleAllLibrary: suspend () -> List<Song> = { emptyList() }
}

/**
 * Media3 MediaLibraryService owning the ExoPlayer + session. The UI talks to
 * it through a MediaController (see [PlayerConnection]) and shared state is
 * published to [PlayerBus]. Android Auto browses the library exposed here
 * ([AutoLibrary]) and draws its own media UI; whatever it plays goes through
 * [QueueManager] like the app's own commands (see [SessionPlayer]).
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class PlaybackService : MediaLibraryService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private lateinit var player: ExoPlayer
    private lateinit var audioAttributes: AudioAttributes
    /** Crossfade en curso: el final de la canción anterior suena en un segundo player. */
    private var fadeJob: Job? = null
    private lateinit var ops: ExoPlayerOps
    private lateinit var queueManager: QueueManager
    private lateinit var session: MediaLibrarySession
    private lateinit var sessionStore: PlaybackSessionStore
    private lateinit var sessionSaver: SessionSaveScheduler
    private val listenTracker by lazy {
        ListenTracker(
            elapsed = android.os.SystemClock::elapsedRealtime,
            now = System::currentTimeMillis,
            onPlay = EighthApplication.get(this).listeningHistory::record,
        )
    }
    private val restoreGate = RestoreGate()
    private var restoreJob: Job? = null
    private var libraryJob: Job? = null
    private var errorJob: Job? = null
    private var ticker: Job? = null
    private var sessionReady = false
    private var destroying = false

    override fun onCreate() {
        super.onCreate()
        // Same channel id/name the previous app used; media3 reuses it when
        // it already exists instead of creating its default "Now playing".
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            runCatching {
                val manager = getSystemService(NOTIFICATION_SERVICE) as android.app.NotificationManager
                val channel = android.app.NotificationChannel(
                    DEFAULT_CHANNEL_ID,
                    "Reproducción de 8th",
                    android.app.NotificationManager.IMPORTANCE_LOW,
                )
                channel.description = "Control de reproducción de música"
                manager.createNotificationChannel(channel)
            }
        }
        audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()
        player = ExoPlayer.Builder(this)
            .setAudioAttributes(audioAttributes, /* handleAudioFocus = */ true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()
        ops = ExoPlayerOps(player, ArtCache(this), scope)
        queueManager = QueueManager(ops)
        setMediaNotificationProvider(
            androidx.media3.session.DefaultMediaNotificationProvider.Builder(this)
                .setChannelId(DEFAULT_CHANNEL_ID)
                .setChannelName(androidx.media3.session.R.string.default_notification_channel_name)
                .build(),
        )
        session = MediaLibrarySession.Builder(this, SessionPlayer(player), sessionCallback).build()
        player.addListener(playerListener)
        // Vinculado con un ordenador: sigue la cola mudo y sin foco de audio.
        scope.launch {
            PlaybackOutput.silent.collect { silent ->
                if (silent) fadeJob?.cancel()
                player.volume = if (silent) 0f else 1f
                player.setAudioAttributes(audioAttributes, /* handleAudioFocus = */ !silent)
                player.setHandleAudioBecomingNoisy(!silent)
            }
        }
        scope.launch { SleepTimer.state.collectLatest(::runSleepTimer) }
        sessionStore = EighthApplication.get(this).playbackSessionStore
        sessionSaver = EighthApplication.get(this).playbackSessionSaver
        pushFullState()
        restoreSession()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        // Swipe away with nothing playing: don't linger as a foreground-less
        // service (media3 keeps the session alive otherwise).
        if (!player.isPlaying) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        if (sessionReady) {
            // Immediate y con el valor ya tomado: onDestroy no puede esperar
            // al debounce, así que la instantánea se calcula ahora.
            val snapshot = queueManager.snapshot()
            sessionSaver.schedule(immediate = true) { snapshot }
        }
        listenTracker.onPlaying(false)
        // Sin servicio no hay nada que apagar: el temporizador no espera a otra sesión.
        SleepTimer.set(SleepTimer.Off)
        destroying = true
        scope.cancel()
        player.removeListener(playerListener)
        session.release()
        player.release()
        PlayerBus.setPlaying(false)
        super.onDestroy()
    }

    private fun restoreSession() {
        val revision = restoreGate.revision
        restoreJob = scope.launch {
            try {
                val saved = sessionSaver.latest ?: sessionStore.load()
                val readable = saved?.let { sessionStore.readableSession(it) }
                if (!restoreGate.accepts(revision)) return@launch
                // Red de seguridad por el deprecado
                // onPlayerCommandRequest: si un controlador ya
                // envió un comando mientras se leía la sesión
                // (un media3 futuro puede dejar de invocar el
                // callback), el player ya no está vacío y la
                // restauración pisaría la acción del usuario.
                val playerWasControlled =
                    player.mediaItemCount > 0 || player.currentPosition > 0
                if (readable != null && !playerWasControlled) {
                    queueManager.restoreSession(readable)
                    val missing = (saved?.songs?.size ?: 0) - readable.songs.size
                    if (missing > 0) PlayerBus.completeResult(missing)
                }
                sessionReady = true
                pushFullState()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (restoreGate.accepts(revision)) sessionReady = true
            }
        }
    }

    // ---- Temporizador de apagado ----

    private suspend fun runSleepTimer(timer: SleepTimer) {
        player.pauseAtEndOfMediaItems = timer == SleepTimer.EndOfSong
        if (timer !is SleepTimer.At) return
        while (true) {
            val left = timer.endsAt - android.os.SystemClock.elapsedRealtime()
            if (left <= 0) break
            delay(left.coerceAtMost(1_000))
        }
        fadeJob?.cancel()
        player.pause()
        SleepTimer.set(SleepTimer.Off)
    }

    private fun newCommand() {
        restoreGate.command()
        restoreJob?.cancel()
        libraryJob?.cancel()
        errorJob?.cancel()
        sessionReady = true
        queueManager.resetErrorRecovery()
    }

    private fun saveSession() {
        // El snapshot se evalúa dentro del job, tras el debounce.
        if (sessionReady && !destroying) sessionSaver.schedule { queueManager.snapshot() }
    }

    // ---- Player events -> QueueManager / PlayerBus ----

    private val playerListener = object : Player.Listener {

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            queueManager.onMediaItemTransition(player.currentMediaItemIndex)
            // Un cambio de cola que conserva la canción no es otra escucha.
            listenTracker.onSong(
                queueManager.currentSong.takeIf { mediaItem != null },
                again = reason != Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED,
            )
            PlayerBus.setCurrentMediaIndex(
                if (player.mediaItemCount == 0) -1 else player.currentMediaItemIndex,
            )
            PlayerBus.setQueueIndex(queueManager.queueState.index)
            PlayerBus.setDurationMs(ops.durationMs)
            PlayerBus.updatePosition(ops.positionMs)
            // Covers for non-initial queue items are resolved lazily: the
            // notification/lock screen would lose the art when advancing.
            resolveArtworkForCurrent()
            pushFullState()
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM) SleepTimer.set(SleepTimer.Off)
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            // La cola restaurada puede haber puesto su canción sin transición.
            if (isPlaying) listenTracker.onSong(queueManager.currentSong)
            listenTracker.onPlaying(isPlaying)
            PlayerBus.setPlaying(isPlaying)
            PlayerBus.updatePosition(ops.positionMs)
            ticker?.cancel()
            if (isPlaying) startTicker()
            saveSession()
        }

        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int,
        ) {
            queueManager.onMediaItemTransition(player.currentMediaItemIndex)
            PlayerBus.setQueueIndex(queueManager.queueState.index)
            PlayerBus.updatePosition(ops.positionMs)
            saveSession()
        }

        override fun onPlayerError(error: PlaybackException) {
            PlayerBus.completeResult(1)
            val index = player.currentMediaItemIndex
            val revision = restoreGate.revision
            val queueRevision = queueManager.queueRevision
            val continuePlaying = player.playWhenReady
            errorJob?.cancel()
            errorJob = scope.launch {
                delay(1)
                if (!restoreGate.accepts(revision) || queueManager.queueRevision != queueRevision) return@launch
                queueManager.onPlaybackError(index, continuePlaying)
                pushFullState()
            }
        }

        override fun onEvents(player: Player, events: Player.Events) {
            if (!destroying) saveSession()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            // With LoopMode.all/one the player advances/repeats on its own;
            // this fallback is only for LoopMode.off: stop and keep the
            // state consistent for the notification/Auto instead of
            // staying in "completed".
            if (playbackState == Player.STATE_ENDED && queueManager.loopMode == LoopMode.OFF) {
                queueManager.onPlaybackEnded()
                PlayerBus.updatePosition(ops.positionMs)
            }
            PlayerBus.setDurationMs(ops.durationMs)
        }

        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
            // Deliberately NOT written back into QueueManager (a queue loaded
            // with shuffled=true has native shuffle off + queueShuffled=true;
            // mirroring here would corrupt that flag via feedback loops).
            PlayerBus.setShuffleEnabled(queueManager.queueShuffled)
        }

        override fun onRepeatModeChanged(repeatMode: Int) {
            PlayerBus.setLoopMode(queueManager.loopMode)
        }
    }

    private fun startTicker() {
        ticker = scope.launch {
            var ticks = 0
            while (isActive && player.isPlaying) {
                delay(500)
                PlayerBus.updatePosition(ops.positionMs)
                if (++ticks % 10 == 0) {
                    saveSession()
                    listenTracker.onSong(queueManager.currentSong)
                    listenTracker.tick()
                }
                maybeCrossfade()
            }
        }
    }

    // ---- Crossfade ----

    /**
     * Cerca del final prepara un player auxiliar con la canción actual. Cuando
     * el principal llega al punto de fundido, el auxiliar sigue el final
     * apagándose y el principal salta a la siguiente subiendo de volumen.
     */
    private fun maybeCrossfade() {
        val x = PlaybackOutput.crossfadeMs.value
        if (x <= 0 || SleepTimer.state.value == SleepTimer.EndOfSong || fadeJob?.isActive == true || PlaybackOutput.silent.value) return
        if (!player.isPlaying || queueManager.loopMode == LoopMode.ONE || !player.hasNextMediaItem()) return
        val dur = player.duration
        if (dur == C.TIME_UNSET || dur < x * 2 + 2_000) return
        val left = dur - player.currentPosition
        // Con el tick de 500 ms empieza a prepararse entre 300 y 800 ms antes.
        if (left > x + 800 || left < 1_500) return
        val item = player.currentMediaItem ?: return
        val index = player.currentMediaItemIndex
        fadeJob = scope.launch { runCrossfade(item, index, dur, x) }
    }

    private suspend fun runCrossfade(item: MediaItem, index: Int, dur: Long, fadeMs: Long) {
        val tail = ExoPlayer.Builder(this)
            .setAudioAttributes(audioAttributes, /* handleAudioFocus = */ false)
            .build()
        try {
            val startAt = (dur - fadeMs).coerceAtLeast(player.currentPosition + 300)
            tail.setMediaItem(item)
            tail.seekTo(startAt)
            tail.prepare()
            fun stillOn() = player.playWhenReady && player.currentMediaItemIndex == index &&
                !PlaybackOutput.silent.value && PlaybackOutput.crossfadeMs.value > 0
            while (player.currentPosition < startAt || tail.playbackState != Player.STATE_READY) {
                if (!stillOn() || player.currentPosition > dur - 700) return
                delay(10)
            }
            val from = player.currentPosition
            // Si el auxiliar tardó en cargar, que no repita lo ya sonado.
            if (from - startAt > 250) tail.seekTo(from)
            tail.volume = 1f
            tail.play()
            player.volume = 0f
            player.seekToNextMediaItem()
            val target = player.currentMediaItemIndex
            val length = (dur - from).coerceAtLeast(500).toFloat()
            val t0 = android.os.SystemClock.elapsedRealtime()
            while (true) {
                if (!player.playWhenReady || player.currentMediaItemIndex != target || PlaybackOutput.silent.value) break
                val f = ((android.os.SystemClock.elapsedRealtime() - t0) / length).coerceIn(0f, 1f)
                // Potencia constante: la suma no baja de volumen a mitad.
                tail.volume = kotlin.math.cos(f * Math.PI / 2).toFloat()
                player.volume = kotlin.math.sin(f * Math.PI / 2).toFloat()
                if (f >= 1f) break
                delay(30)
            }
        } finally {
            tail.release()
            if (!destroying) player.volume = if (PlaybackOutput.silent.value) 0f else 1f
        }
    }

    private fun resolveArtworkForCurrent() {
        val song = queueManager.currentSong ?: return
        val current = player.currentMediaItem ?: return
        if (current.mediaId != song.playUri) return
        // Aunque ya tenga portada: setMediaItemArtwork la cambia por la del
        // archivo normalizada (si ya la tiene, no hace nada).
        ops.setMediaItemArtwork(song)
    }

    /** Última revisión de cola publicada en [PlayerBus]. */
    private var pushedQueueRevision = -1

    private fun pushFullState() {
        // La cola solo cambia con su revisión (touchQueue):
        // copiarla (O(n)) en CADA transición de tema o
        // discontinuidad de posición era trabajo innecesario;
        // los escalares de abajo son O(1).
        val revision = queueManager.queueRevision
        if (revision != pushedQueueRevision) {
            pushedQueueRevision = revision
            PlayerBus.setQueue(queueManager.queueState.list.toList())
            PlayerBus.setQueueLabel(queueManager.queueState.label)
        }
        PlayerBus.setQueueIndex(queueManager.queueState.index)
        PlayerBus.setShuffleEnabled(queueManager.queueShuffled)
        PlayerBus.setLoopMode(queueManager.loopMode)
        PlayerBus.setPlaying(player.isPlaying)
        PlayerBus.setDurationMs(ops.durationMs)
        PlayerBus.setCurrentMediaIndex(
            if (player.mediaItemCount == 0) -1 else player.currentMediaItemIndex,
        )
        PlayerBus.updatePosition(ops.positionMs)
        updateButtons()
        saveSession()
    }

    // ---- Custom session commands ----

    private val sessionCallback = object : MediaLibrarySession.Callback {

        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
        ): MediaSession.ConnectionResult {
            val sessionCommands =
                MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS.buildUpon()
                    .add(SessionCommand(ACTION_PLAY_URIS, Bundle.EMPTY))
                    .add(SessionCommand(ACTION_ADD_NEXT, Bundle.EMPTY))
                    .add(SessionCommand(ACTION_ADD_END, Bundle.EMPTY))
                    .add(SessionCommand(ACTION_REMOVE_AT, Bundle.EMPTY))
                    .add(SessionCommand(ACTION_MOVE, Bundle.EMPTY))
                    .add(SessionCommand(ACTION_SEEK_INDEX, Bundle.EMPTY))
                    .add(SessionCommand(ACTION_SET_SHUFFLE, Bundle.EMPTY))
                    .add(SessionCommand(ACTION_CYCLE_LOOP, Bundle.EMPTY))
                    .add(SessionCommand(ACTION_REFRESH_ART, Bundle.EMPTY))
                    .add(SessionCommand(ACTION_REFRESH_SONGS, Bundle.EMPTY))
                    .add(SessionCommand(ACTION_SHUFFLE_ALL, Bundle.EMPTY))
                    .add(SessionCommand(ACTION_TOGGLE_SHUFFLE, Bundle.EMPTY))
                    .build()
            // Todos los comandos del player: cambiar la cola, aleatorio o
            // repetir desde Android Auto o los controles del sistema pasa por
            // SessionPlayer, que lo lleva a QueueManager.
            return MediaSession.ConnectionResult.accept(
                sessionCommands,
                MediaSession.ConnectionResult.DEFAULT_PLAYER_COMMANDS,
            )
        }

        // ---- Biblioteca para Android Auto ----

        override fun onGetLibraryRoot(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<MediaItem>> {
            val extras = Bundle().apply {
                putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_BROWSABLE, MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM)
                putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_PLAYABLE, MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM)
                putBoolean(EXTRA_SEARCH_SUPPORTED, true)
            }
            val root = AutoNode(AutoLibrary.ROOT, "8th", browsable = true).toMediaItem()
            return Futures.immediateFuture(LibraryResult.ofItem(root, LibraryParams.Builder().setExtras(extras).build()))
        }

        override fun onGetChildren(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            parentId: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = future {
            val nodes = AutoLibraryStore.get(this@PlaybackService).children(parentId)
            if (nodes == null) {
                LibraryResult.ofError(SessionError.ERROR_BAD_VALUE)
            } else {
                LibraryResult.ofItemList(nodes.page(page, pageSize).map { it.toMediaItem() }, params)
            }
        }

        override fun onGetItem(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            mediaId: String,
        ): ListenableFuture<LibraryResult<MediaItem>> = future {
            val node = AutoLibraryStore.get(this@PlaybackService).node(mediaId)
            if (node == null) LibraryResult.ofError(SessionError.ERROR_BAD_VALUE) else LibraryResult.ofItem(node.toMediaItem(), null)
        }

        override fun onSearch(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            query: String,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<Void>> = future {
            val count = AutoLibraryStore.get(this@PlaybackService).search(query).size
            session.notifySearchResultChanged(browser, query, count, params)
            LibraryResult.ofVoid()
        }

        override fun onGetSearchResult(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            query: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = future {
            val nodes = AutoLibraryStore.get(this@PlaybackService).search(query)
            LibraryResult.ofItemList(nodes.page(page, pageSize).map { it.toMediaItem() }, params)
        }

        /**
         * Auto toca una canción (o pide algo por voz): se resuelve a la lista
         * entera de su contenedor. Los items devueltos los recibe
         * [SessionPlayer.setMediaItems], que los pasa a QueueManager con
         * [pendingQueue] (nombre de la cola, aleatorio).
         */
        override fun onSetMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: List<MediaItem>,
            startIndex: Int,
            startPositionMs: Long,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> = future {
            val library = AutoLibraryStore.get(this@PlaybackService)
            val wanted = mediaItems.getOrNull(startIndex.coerceAtLeast(0)) ?: mediaItems.firstOrNull()
            val queue = when {
                wanted == null -> null
                wanted.mediaId.isNotEmpty() -> library.queueFor(wanted.mediaId)
                else -> library.queueForSearch(wanted.requestMetadata.searchQuery.orEmpty())
            } ?: throw IllegalArgumentException("Nada que reproducir")
            val index = if (queue.shuffled) kotlin.random.Random.nextInt(queue.songs.size) else queue.index
            pendingQueue = queue.copy(index = index)
            MediaSession.MediaItemsWithStartPosition(queue.songs.map { it.queueItem() }, index, C.TIME_UNSET)
        }

        /** Añadir a la cola desde un controlador externo: cada id a su canción. */
        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: List<MediaItem>,
        ): ListenableFuture<List<MediaItem>> = future {
            val library = AutoLibraryStore.get(this@PlaybackService)
            mediaItems.mapNotNull { item ->
                library.queueFor(item.mediaId)?.let { q -> q.songs[q.index].queueItem() }
            }
        }

        // Deprecado en media3 1.8 (sustituido por la negociación
        // de comandos en onConnect), pero aún es el punto de
        // entrada real de "el usuario tocó algo": cancela la
        // restauración y limpia la recuperación de errores.
        // `restoreSession` no depende solo de él (comprueba
        // que el player siga vacío) por si una versión futura
        // deja de invocarlo.
        @Suppress("OVERRIDE_DEPRECATION")
        override fun onPlayerCommandRequest(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            playerCommand: Int,
        ): Int {
            newCommand()
            return SessionResult.RESULT_SUCCESS
        }

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle,
        ): ListenableFuture<SessionResult> {
            val code = try {
                if (handleCustomCommand(customCommand.customAction, args)) {
                    SessionResult.RESULT_SUCCESS
                } else {
                    SessionResult.RESULT_ERROR_BAD_VALUE
                }
            } catch (_: Exception) {
                // A malformed command must never take the service down; the
                // error code lets the sender tell the user.
                SessionResult.RESULT_ERROR_UNKNOWN
            }
            return Futures.immediateFuture(SessionResult(code))
        }
    }

    /** false = argumentos inválidos (p. ej. token de cola caducado). */
    private fun handleCustomCommand(action: String, args: Bundle): Boolean {
        if (action != ACTION_REFRESH_ART && action != ACTION_REFRESH_SONGS) newCommand()
        when (action) {
            ACTION_PLAY_URIS -> {
                // La cola la deja PlayerConnection en el catálogo; un token
                // desconocido (otra app, o ya consumido) no reproduce nada.
                val songs = args.getString(ARG_QUEUE_TOKEN)?.let(PlaybackCatalog::takeStaged)
                if (songs.isNullOrEmpty()) return false
                enqueuePlayQueue(songs, args)
            }

            ACTION_ADD_NEXT -> {
                val song = args.songFromUri() ?: return false
                scope.launch {
                    queueManager.addToQueueNext(song)
                    pushFullState()
                }
            }

            ACTION_ADD_END -> {
                val song = args.songFromUri() ?: return false
                scope.launch {
                    queueManager.addToQueueEnd(song)
                    pushFullState()
                }
            }

            ACTION_REMOVE_AT -> {
                queueManager.removeFromQueue(args.getInt(ARG_INDEX))
                pushFullState()
            }

            ACTION_MOVE -> {
                queueManager.reorderQueue(args.getInt(ARG_FROM), args.getInt(ARG_TO))
                pushFullState()
            }

            ACTION_SEEK_INDEX -> {
                queueManager.seekToIndex(args.getInt(ARG_INDEX))
                pushFullState()
            }

            ACTION_SET_SHUFFLE -> {
                val enable = args.getBoolean(ARG_ENABLE)
                scope.launch {
                    queueManager.toggleShuffle(enable)
                    pushFullState()
                }
            }

            ACTION_CYCLE_LOOP -> {
                queueManager.cycleLoopMode()
                pushFullState()
            }

            ACTION_REFRESH_ART -> resolveArtworkForCurrent()

            ACTION_REFRESH_SONGS -> {
                queueManager.refreshSongs { it.withCatalogArt() }
                resolveArtworkForCurrent()
                pushFullState()
            }

            ACTION_SHUFFLE_ALL -> shuffleAll()

            ACTION_TOGGLE_SHUFFLE -> scope.launch {
                queueManager.toggleShuffle(!queueManager.queueShuffled)
                pushFullState()
            }
        }
        return true
    }

    // ---- Android Auto y controles del sistema ----

    /** Cola que Auto acaba de pedir: la recoge [SessionPlayer.setMediaItems]. */
    private var pendingQueue: AutoQueue? = null

    /** Cola en camino a QueueManager: hasta entonces no vale play/prepare del controlador. */
    private var externalPending = false

    /**
     * El player que ve la sesión. Lo que cambia la cola o el modo
     * (Android Auto, controles del sistema) no toca el ExoPlayer directamente:
     * va a QueueManager, igual que los comandos de la app, para que la cola,
     * la sesión guardada y la interfaz no se desincronicen.
     */
    private inner class SessionPlayer(player: Player) : ForwardingPlayer(player) {
        override fun setMediaItems(mediaItems: List<MediaItem>, startIndex: Int, startPositionMs: Long) =
            playExternal(mediaItems, startIndex)
        override fun setMediaItems(mediaItems: List<MediaItem>, resetPosition: Boolean) = playExternal(mediaItems, 0)
        override fun setMediaItems(mediaItems: List<MediaItem>) = playExternal(mediaItems, 0)
        override fun setMediaItem(mediaItem: MediaItem) = playExternal(listOf(mediaItem), 0)
        override fun setMediaItem(mediaItem: MediaItem, startPositionMs: Long) = playExternal(listOf(mediaItem), 0)
        override fun setMediaItem(mediaItem: MediaItem, resetPosition: Boolean) = playExternal(listOf(mediaItem), 0)
        override fun addMediaItem(mediaItem: MediaItem) = addExternal(listOf(mediaItem))
        override fun addMediaItem(index: Int, mediaItem: MediaItem) = addExternal(listOf(mediaItem))
        override fun addMediaItems(mediaItems: List<MediaItem>) = addExternal(mediaItems)
        override fun addMediaItems(index: Int, mediaItems: List<MediaItem>) = addExternal(mediaItems)

        override fun prepare() {
            if (!externalPending) super.prepare()
        }

        override fun play() {
            if (!externalPending) super.play()
        }

        override fun getShuffleModeEnabled(): Boolean = queueManager.queueShuffled

        override fun setShuffleModeEnabled(shuffleModeEnabled: Boolean) {
            newCommand()
            scope.launch {
                queueManager.toggleShuffle(shuffleModeEnabled)
                pushFullState()
            }
        }

        override fun setRepeatMode(repeatMode: Int) {
            newCommand()
            val target = when (repeatMode) {
                Player.REPEAT_MODE_ONE -> LoopMode.ONE
                Player.REPEAT_MODE_ALL -> LoopMode.ALL
                else -> LoopMode.OFF
            }
            repeat(LoopMode.entries.size) { if (queueManager.loopMode != target) queueManager.cycleLoopMode() }
            pushFullState()
        }
    }

    private fun playExternal(items: List<MediaItem>, startIndex: Int) {
        newCommand()
        val pending = pendingQueue?.takeIf { q -> q.songs.size == items.size }
        pendingQueue = null
        val songs = pending?.songs ?: items.mapNotNull { PlaybackCatalog.get(it.mediaId) }
        if (songs.isEmpty()) return
        externalPending = true
        scope.launch {
            try {
                val failed = queueManager.playQueueList(
                    songs,
                    initialIndex = (pending?.index ?: startIndex).coerceIn(0, songs.size - 1),
                    label = pending?.label ?: "Auto",
                    autoPlay = true,
                    shuffled = pending?.shuffled ?: false,
                )
                PlayerBus.completeResult(failed)
                pushFullState()
                resolveArtworkForCurrent()
            } finally {
                externalPending = false
            }
        }
    }

    private fun addExternal(items: List<MediaItem>) {
        newCommand()
        val songs = items.mapNotNull { PlaybackCatalog.get(it.mediaId) }
        scope.launch {
            for (song in songs) queueManager.addToQueueEnd(song)
            pushFullState()
        }
    }

    /** Item de cola que viaja a [SessionPlayer]: solo el id, la canción sale del catálogo. */
    private fun Song.queueItem(): MediaItem {
        PlaybackCatalog.put(this)
        return MediaItem.Builder().setMediaId(playUri).build()
    }

    private fun AutoNode.toMediaItem(): MediaItem {
        val extras = Bundle().apply {
            if (browsable) {
                val grid = MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_GRID_ITEM
                val list = MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM
                putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_BROWSABLE, if (gridChildren) grid else list)
                putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_PLAYABLE, if (id == AutoLibrary.SONGS) grid else list)
            }
            group?.let { putString(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_GROUP_TITLE, it) }
        }
        val type = when {
            playable && artSong != null -> MediaMetadata.MEDIA_TYPE_MUSIC
            id.startsWith(AutoLibrary.ALBUM) -> MediaMetadata.MEDIA_TYPE_ALBUM
            id.startsWith(AutoLibrary.ARTIST) -> MediaMetadata.MEDIA_TYPE_ARTIST
            id.startsWith(AutoLibrary.PLAYLIST) -> MediaMetadata.MEDIA_TYPE_PLAYLIST
            else -> MediaMetadata.MEDIA_TYPE_FOLDER_MIXED
        }
        val metadata = MediaMetadata.Builder()
            .setTitle(title)
            .setSubtitle(subtitle)
            .setArtist(subtitle)
            .setIsBrowsable(browsable)
            .setIsPlayable(playable)
            .setMediaType(type)
            .setArtworkUri(artSong?.let { AutoArtProvider.uriFor(this@PlaybackService, it.path) })
            .setExtras(extras)
            .build()
        return MediaItem.Builder().setMediaId(id).setMediaMetadata(metadata).build()
    }

    private fun <T> List<T>.page(page: Int, pageSize: Int): List<T> {
        if (pageSize <= 0 || pageSize == Int.MAX_VALUE) return this
        val from = page.toLong() * pageSize
        if (from >= size) return emptyList()
        return subList(from.toInt(), minOf(size, from.toInt() + pageSize))
    }

    /** Futuro de guava resuelto en el scope del servicio (carga de biblioteca en IO). */
    private fun <T> future(block: suspend () -> T): ListenableFuture<T> {
        val result = SettableFuture.create<T>()
        scope.launch {
            try {
                result.set(block())
            } catch (e: CancellationException) {
                result.cancel(false)
                throw e
            } catch (e: Exception) {
                result.setException(e)
            }
        }
        return result
    }

    /** Aleatorio y repetir como botones: Android Auto y la notificación los muestran. */
    private var buttonsState: Pair<Boolean, LoopMode>? = null

    private fun updateButtons() {
        val state = queueManager.queueShuffled to queueManager.loopMode
        if (state == buttonsState || !::session.isInitialized) return
        buttonsState = state
        val shuffle = CommandButton.Builder(
            if (state.first) CommandButton.ICON_SHUFFLE_ON else CommandButton.ICON_SHUFFLE_OFF,
        )
            .setDisplayName(if (state.first) "Quitar aleatorio" else "Aleatorio")
            .setSessionCommand(SessionCommand(ACTION_TOGGLE_SHUFFLE, Bundle.EMPTY))
            .setSlots(CommandButton.SLOT_OVERFLOW)
            .build()
        val repeat = CommandButton.Builder(
            when (state.second) {
                LoopMode.OFF -> CommandButton.ICON_REPEAT_OFF
                LoopMode.ALL -> CommandButton.ICON_REPEAT_ALL
                LoopMode.ONE -> CommandButton.ICON_REPEAT_ONE
            },
        )
            .setDisplayName(
                when (state.second) {
                    LoopMode.OFF -> "Repetir"
                    LoopMode.ALL -> "Repetir una"
                    LoopMode.ONE -> "No repetir"
                },
            )
            .setSessionCommand(SessionCommand(ACTION_CYCLE_LOOP, Bundle.EMPTY))
            .setSlots(CommandButton.SLOT_OVERFLOW)
            .build()
        session.setMediaButtonPreferences(listOf(shuffle, repeat))
    }

    private fun enqueuePlayQueue(songs: List<Song>, args: Bundle) {
        val index = args.getInt(ARG_INDEX, 0)
        val label = args.getString(ARG_LABEL) ?: ""
        val autoPlay = args.getBoolean(ARG_AUTO_PLAY, true)
        val shuffled = args.getBoolean(ARG_SHUFFLED, false)
        val resume = args.getBoolean(ARG_RESUME, false)
        scope.launch {
            val failed = queueManager.playQueueList(
                songs,
                initialIndex = index,
                label = label,
                autoPlay = autoPlay,
                shuffled = shuffled,
                resumeIfSameSong = resume,
            )
            PlayerBus.completeResult(failed)
            pushFullState()
            resolveArtworkForCurrent()
        }
    }

    /**
     * "Aleatorio Todo" service-side: shuffles the whole local library without
     * shipping thousands of items over the session (TransactionTooLarge
     * guard from the old EventChannel design).
     */
    private fun shuffleAll() {
        val revision = restoreGate.revision
        libraryJob = scope.launch {
            val library = try {
                withContext(Dispatchers.IO) { PlaybackGraph.shuffleAllLibrary() }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                PlayerBus.completeResult(1)
                return@launch
            }
            if (!restoreGate.accepts(revision) || library.isEmpty()) return@launch
            val current = queueManager.currentSong
            val currentIndex = library.indexOfFirst { it.playUri == current?.playUri }
            val failed = queueManager.playQueueList(
                library,
                initialIndex = if (currentIndex >= 0) currentIndex else kotlin.random.Random.nextInt(library.size),
                label = "Aleatorio Todo",
                autoPlay = if (current != null) player.playWhenReady else true,
                resumeIfSameSong = currentIndex >= 0,
                shuffled = true,
            )
            PlayerBus.completeResult(failed)
            pushFullState()
            resolveArtworkForCurrent()
        }
    }

    private fun Bundle.songFromUri(): Song? {
        val uri = getString(ARG_URI)?.takeIf { it.isNotEmpty() } ?: return null
        return PlaybackCatalog.get(uri) ?: Song(path = uri, contentUri = uri)
    }

    companion object {
        const val ACTION_PLAY_URIS = "com.xly.u_8th.PLAY_URIS"
        const val ACTION_ADD_NEXT = "com.xly.u_8th.ADD_NEXT"
        const val ACTION_ADD_END = "com.xly.u_8th.ADD_END"
        const val ACTION_REMOVE_AT = "com.xly.u_8th.REMOVE_AT"
        const val ACTION_MOVE = "com.xly.u_8th.MOVE"
        const val ACTION_SEEK_INDEX = "com.xly.u_8th.SEEK_INDEX"
        const val ACTION_SET_SHUFFLE = "com.xly.u_8th.SET_SHUFFLE"
        const val ACTION_CYCLE_LOOP = "com.xly.u_8th.CYCLE_LOOP"
        const val ACTION_REFRESH_ART = "com.xly.u_8th.REFRESH_ART"
        const val ACTION_REFRESH_SONGS = "com.xly.u_8th.REFRESH_ART_SONGS"
        const val ACTION_SHUFFLE_ALL = "com.xly.u_8th.SHUFFLE_ALL"
        const val ACTION_TOGGLE_SHUFFLE = "com.xly.u_8th.TOGGLE_SHUFFLE"

        /** Extra de la raíz con el que Auto muestra la búsqueda. */
        private const val EXTRA_SEARCH_SUPPORTED = "android.media.browse.SEARCH_SUPPORTED"

        internal const val ARG_QUEUE_TOKEN = "queueToken"
        internal const val ARG_URI = "uri"
        internal const val ARG_INDEX = "index"
        internal const val ARG_LABEL = "label"
        internal const val ARG_AUTO_PLAY = "autoPlay"
        internal const val ARG_SHUFFLED = "shuffled"
        internal const val ARG_RESUME = "resume"
        internal const val ARG_ENABLE = "enable"
        internal const val ARG_FROM = "from"
        internal const val ARG_TO = "to"

        const val DEFAULT_CHANNEL_ID = "com.xly.u_8th.playback"
    }
}
