package com.xly.u_8th.data.backup

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import androidx.core.content.ContextCompat
import com.xly.u_8th.EighthApplication
import com.xly.u_8th.domain.AlbumSort
import com.xly.u_8th.domain.Song
import com.xly.u_8th.domain.StartScreen
import com.xly.u_8th.playback.PlaybackOutput
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

sealed interface BackupState {
    data object Idle : BackupState

    /** Bytes de música; [total] = 0 mientras no se sabe cuánto falta. */
    data class Running(val importing: Boolean, val done: Long = 0, val total: Long = 0) : BackupState

    data class Finished(val importing: Boolean, val ok: Boolean, val message: String) : BackupState
}

sealed interface BackupJob {
    val uri: Uri

    class Export(override val uri: Uri, val songs: List<Song>, val withMusic: Boolean) : BackupJob

    /** [tree]: carpeta donde copiar la música; null, solo los datos. */
    class Import(override val uri: Uri, val tree: Uri?) : BackupJob
}

/**
 * Importar y exportar: el estado que ve la pantalla y el trabajo que hace
 * [BackupService], que sigue aunque se salga de la app.
 */
object Backup {
    private val _state = MutableStateFlow<BackupState>(BackupState.Idle)
    val state: StateFlow<BackupState> = _state.asStateFlow()

    /** Sube con cada importación: la biblioteca y los ajustes han cambiado. */
    private val _imports = MutableStateFlow(0)
    val imports: StateFlow<Int> = _imports.asStateFlow()

    @Volatile
    internal var job: BackupJob? = null

    fun start(context: Context, job: BackupJob) {
        val importing = job is BackupJob.Import
        if (_state.value is BackupState.Running) return
        this.job = job
        _state.value = BackupState.Running(importing)
        runCatching { ContextCompat.startForegroundService(context, Intent(context, BackupService::class.java)) }
            .onFailure { finish(importing, false, "No se pudo empezar") }
    }

    fun cancel(context: Context) {
        context.startService(Intent(context, BackupService::class.java).setAction(BackupService.ACTION_CANCEL))
    }

    /** Resultado visto: la hoja vuelve al principio. */
    fun dismiss() = _state.update { if (it is BackupState.Finished) BackupState.Idle else it }

    internal fun finish(importing: Boolean, ok: Boolean, message: String) {
        _state.value = BackupState.Finished(importing, ok, message)
    }

    suspend fun readInfo(context: Context, uri: Uri): BackupInfo = withContext(Dispatchers.IO) {
        val input = context.contentResolver.openInputStream(uri) ?: throw IOException("No se pudo abrir el archivo")
        BackupReader(input).use { it.readInfo() }
    }

    /** Bytes que ocupa la música, para enseñarlo antes de exportar. */
    suspend fun musicBytes(context: Context, songs: List<Song>): Long = withContext(Dispatchers.IO) {
        val source = source(EighthApplication.get(context))
        songs.sumOf { currentCoroutineContext().ensureActive(); source.size(it) }
    }

    private fun source(app: EighthApplication): MusicSource {
        val tree = app.prefs.getTreeUri()
        return MusicSource(app.contentResolver, tree?.let { app.libraryRepository.resolveFolderPath(it) }, tree)
    }

    // ---- Exportar ----

    internal suspend fun export(app: EighthApplication, job: BackupJob.Export): String {
        val resolver = app.contentResolver
        try {
            val source = source(app)
            val music = ArrayList<Pair<Song, SongRef>>()
            val refs = ArrayList<SongRef>()
            val lyrics = LinkedHashMap<String, ByteArray>()
            for (song in job.songs) {
                currentCoroutineContext().ensureActive()
                val lrc = app.lyricsRepository.lrcFileFor(song)
                val lrcBytes = if (lrc.isFile) runCatching { lrc.readBytes() }.getOrNull() else null
                val ref = SongRef(
                    path = song.path,
                    title = song.displayTitle,
                    artist = song.artist,
                    album = song.album,
                    durationMs = song.durationMs ?: 0,
                    file = source.relativePath(song).orEmpty(),
                    size = source.size(song),
                    lyrics = if (lrcBytes != null) lrc.nameWithoutExtension else "",
                )
                if (lrcBytes != null) lyrics[ref.lyrics] = lrcBytes
                refs += ref
                if (job.withMusic && ref.file.isNotEmpty() && ref.size > 0) music += song to ref
            }
            // Lo que aún esperaba de una copia anterior también se va en esta.
            val stash = app.restoreStash
            for (ref in stash.pending()) {
                refs += ref
                stash.lyricsOf(ref)?.let { lyrics.putIfAbsent(ref.lyrics, it) }
            }
            val playlists = app.playlistStore.current
            val plays = app.listeningHistory.snapshot()
            val prefs = app.prefs
            val data = BackupData(
                plays = plays,
                playlists = playlists,
                settings = buildMap {
                    put("crossfade", prefs.getCrossfadeSec().toString())
                    put("columns", prefs.getGridColumns()?.toString().orEmpty())
                    put("album_sort", prefs.getAlbumSort().name)
                    put("start_screen", prefs.getStartScreen().name)
                },
                albumOrder = prefs.getAlbumOrder(),
                songs = refs,
                covers = app.playlistCovers.loadAll(playlists.map { it.id }),
                lyrics = lyrics,
            )
            val total = music.sumOf { it.second.size }
            val info = BackupInfo(System.currentTimeMillis(), plays.size, playlists.size, job.songs.size, music.size, total)

            val out = runCatching { resolver.openOutputStream(job.uri, "wt") }.getOrNull()
                ?: resolver.openOutputStream(job.uri) ?: throw IOException("No se pudo crear el archivo")
            var unread = job.songs.size.takeIf { job.withMusic }?.minus(music.size) ?: 0
            BackupWriter(out).use { writer ->
                writer.writeData(info, data)
                val progress = progress(importing = false, total)
                for ((song, ref) in music) {
                    val input = source.open(song)
                    if (input == null) {
                        unread++
                        continue
                    }
                    input.use { writer.writeMusic(ref.file, it, progress) }
                }
            }
            return when {
                !job.withMusic -> "Copia guardada, sin la música."
                unread == 0 -> "Copia guardada con ${songs(music.size)}."
                else -> "Copia guardada. ${songs(unread)} sin copiar: no se pudieron leer."
            }
        } catch (e: Throwable) {
            // Una copia a medias no sirve y ocupa.
            runCatching { DocumentsContract.deleteDocument(resolver, job.uri) }
            throw e
        }
    }

    // ---- Importar ----

    internal suspend fun import(app: EighthApplication, job: BackupJob.Import): String {
        val input = app.contentResolver.openInputStream(job.uri) ?: throw IOException("No se pudo abrir el archivo")
        BackupReader(input).use { reader ->
            val info = reader.readInfo()
            val data = reader.readData()
            restoreData(app, data)
            try {
                if (job.tree == null || info.musicFiles == 0) return "Datos importados."
                return importMusic(app, reader, info, data, job.tree)
            } finally {
                // También si se cancela: lo que ya se copió se ve.
                _imports.update { it + 1 }
            }
        }
    }

    private suspend fun restoreData(app: EighthApplication, data: BackupData) {
        // Primero lo pendiente: sin ello, las listas no encontrarían sus canciones.
        val inPlaylists = data.playlists.flatMapTo(HashSet()) { it.songPaths }
        val needed = data.songs.filter { it.path in inPlaylists || it.lyrics in data.lyrics }
        if (needed.isNotEmpty()) app.restoreStash.add(needed, data.lyrics)
        app.listeningHistory.import(data.plays.map { it.copy(path = markRestored(it.path)) })
        for ((id, jpeg) in data.covers) app.playlistCovers.restore(id, jpeg)
        app.playlistStore.update { mergePlaylists(it, data.playlists) }

        val prefs = app.prefs
        val s = data.settings
        s["crossfade"]?.toIntOrNull()?.let {
            prefs.setCrossfadeSec(it)
            PlaybackOutput.setCrossfadeMs(prefs.getCrossfadeSec() * 1000L)
        }
        s["columns"]?.let { prefs.setGridColumns(it.toIntOrNull()?.takeIf { n -> n in 1..12 }) }
        AlbumSort.entries.firstOrNull { it.name == s["album_sort"] }?.let { prefs.setAlbumSort(it) }
        StartScreen.entries.firstOrNull { it.name == s["start_screen"] }?.let { prefs.setStartScreen(it) }
        if (data.albumOrder.isNotEmpty()) prefs.saveAlbumOrder((data.albumOrder + prefs.getAlbumOrder()).distinct())
    }

    private suspend fun importMusic(app: EighthApplication, reader: BackupReader, info: BackupInfo, data: BackupData, tree: Uri): String {
        val target = MusicTarget(app.contentResolver, tree)
        val here = SongMatcher(app.libraryRepository.restoreSongs().orEmpty())
        val byFile = data.songs.filter { it.file.isNotEmpty() }.associateBy { it.file }
        fun present(file: String, ref: SongRef?) = ref != null && (here.has(ref) || target.has(file, ref.size))

        val missing = byFile.values.filterNot { present(it.file, it) }.sumOf { it.size }
        val primary = DocumentsContract.getTreeDocumentId(tree).startsWith("primary:")
        if (primary && Environment.getExternalStorageDirectory().usableSpace < missing) {
            throw IOException("No hay espacio para la música. Los datos sí se han importado")
        }
        val progress = progress(importing = true, info.musicBytes)
        var already = 0
        var inFolder = false
        try {
            while (true) {
                currentCoroutineContext().ensureActive()
                val file = reader.nextMusic() ?: break
                if (present(file, byFile[file])) {
                    already++
                    inFolder = inFolder || target.has(file, byFile[file]?.size ?: 0)
                    reader.copyMusic(null, progress)
                } else {
                    target.write(file) { out -> reader.copyMusic(out, progress) }
                }
            }
        } finally {
            withContext(kotlinx.coroutines.NonCancellable) {
                scanMusic(app, target.written)
                // Carpeta recién elegida: pasa a ser la de la biblioteca si tiene la música.
                if ((inFolder || target.written.isNotEmpty()) && app.prefs.getTreeUri() != tree.toString()) {
                    app.prefs.setLibrarySource(tree.toString())
                }
            }
        }
        val copied = target.written.size
        return when {
            already == 0 -> "Datos importados y ${songs(copied)} en tu carpeta de música."
            copied == 0 -> "Datos importados. La música ya estaba en el teléfono."
            else -> "Datos importados y ${songs(copied)} en tu carpeta de música; $already ya estaban."
        }
    }

    private fun songs(n: Int) = if (n == 1) "1 canción" else "$n canciones"

    /** Avisa del avance sin saturar y corta si se ha cancelado. */
    private suspend fun progress(importing: Boolean, total: Long): (Int) -> Unit {
        val context = currentCoroutineContext()
        var done = 0L
        var last = 0L
        return { n ->
            context.ensureActive()
            done += n
            val now = System.nanoTime()
            if (now - last > 200_000_000) {
                last = now
                _state.value = BackupState.Running(importing, done, total)
            }
        }
    }

    // ---- Enlazar lo importado con la biblioteca ----

    private val relinking = Mutex()

    /** Con cada biblioteca cargada: busca las canciones que esperaban las listas y las letras. */
    suspend fun relink(app: EighthApplication, songs: List<Song>) = withContext(Dispatchers.IO) {
        relinking.withLock {
            val stash = app.restoreStash
            val pending = stash.pending()
            if (pending.isEmpty() || songs.isEmpty()) return@withLock
            val matcher = SongMatcher(songs)
            val found = pending.mapNotNull { ref -> matcher.find(ref)?.let { ref to it } }
            if (found.isEmpty()) return@withLock
            for ((ref, song) in found) {
                val lrc = stash.lyricsOf(ref) ?: continue
                val file = app.lyricsRepository.lrcFileFor(song)
                if (!file.exists()) runCatching { file.writeBytes(lrc) }
            }
            app.lyricsRepository.invalidateLyricIndex()
            val paths = found.associate { (ref, song) -> ref.path to song.path }
            app.playlistStore.update { relinkPlaylists(it, paths) }
            stash.resolved(found.map { it.first })
        }
    }
}
