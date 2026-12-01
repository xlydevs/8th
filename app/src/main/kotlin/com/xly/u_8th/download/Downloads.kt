package com.xly.u_8th.download

import android.content.Context
import android.util.Log
import androidx.core.content.edit
import com.xly.u_8th.EighthApplication
import com.yausername.aria2c.Aria2c
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import java.io.File

/**
 * Cola de descargas de YouTube / YouTube Music en MP3 (máxima calidad,
 * metadatos y portada incrustados). Cada enlace se convierte en sus
 * canciones; se bajan [PARALLEL] a la vez, cada una con aria2c y varias
 * conexiones (YouTube limita la velocidad por conexión). Cualquier enlace o
 * canción se puede cancelar o reintentar. Vive en el proceso: el
 * [DownloadService] solo lo mantiene en primer plano mientras hay trabajo.
 */
object Downloads {

    private const val TAG = "Download"
    private const val PARALLEL = 3
    private const val MAX_JOBS = 40
    private const val KEY_LAST_UPDATE = "ytdlp_last_update"
    private const val UPDATE_EVERY_MS = 3L * 24 * 60 * 60 * 1000

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Any()
    private val engine = Mutex()
    private var engineReady = false
    private var nextId = 1L
    private var jobs = listOf<DownloadJob>()
    /** Proceso de yt-dlp de cada canción en marcha (o de la lectura de una lista). */
    private val processes = HashMap<Long, String>()
    /** Enlaces cuyo resultado ya se avisó (se borra al reintentar). */
    private val notified = HashSet<Long>()
    private lateinit var app: Context

    // ---- Órdenes ----

    /** Encola [url]; devuelve null o el motivo por el que no se puede. */
    fun enqueue(context: Context, url: String): String? {
        app = context.applicationContext
        val clean = YoutubeUrls.extract(url) ?: return "Solo enlaces de YouTube o YouTube Music"
        val treeUri = EighthApplication.get(app).prefs.getTreeUri()
        if (!MusicFolderWriter.canWrite(app, treeUri)) {
            return "Vuelve a elegir la carpeta de música en el móvil y dale permiso para guardar"
        }
        val single = YoutubeUrls.isSingleTrack(clean)
        val job = synchronized(lock) {
            val id = nextId++
            DownloadJob(
                id = id,
                url = clean,
                title = if (single) "Canción" else "Lista",
                single = single,
                resolving = !single,
                items = if (single) listOf(DownloadItem(nextId++, 0, "Preparando…")) else emptyList(),
            ).also { jobs = (jobs + it).takeLast(MAX_JOBS) }
        }
        publish()
        DownloadService.ensureRunning(app)
        if (single) pump() else scope.launch { resolve(job) }
        return null
    }

    fun cancelAll() {
        val ids = synchronized(lock) { jobs.filter { it.active }.map { it.id } }
        ids.forEach(::cancelJob)
    }

    fun cancelJob(jobId: Long) {
        val kill = mutableListOf<String>()
        synchronized(lock) {
            processes.remove(-jobId)?.let(kill::add)
            jobs = jobs.map { j ->
                if (j.id != jobId) j else j.copy(
                    resolving = false,
                    items = j.items.map { i ->
                        if (!i.state.active) i else {
                            processes.remove(i.id)?.let(kill::add)
                            i.copy(state = ItemState.CANCELED, progress = null)
                        }
                    },
                )
            }
        }
        kill.forEach { runCatching { YoutubeDL.getInstance().destroyProcessById(it) } }
        publish()
        jobSettled(jobId)
        pump()
    }

    fun cancelItem(itemId: Long) {
        var jobId = -1L
        val kill = synchronized(lock) {
            jobs = jobs.map { j ->
                j.copy(items = j.items.map { i ->
                    if (i.id == itemId && i.state.active) {
                        jobId = j.id
                        i.copy(state = ItemState.CANCELED, progress = null)
                    } else i
                })
            }
            processes.remove(itemId)
        }
        kill?.let { runCatching { YoutubeDL.getInstance().destroyProcessById(it) } }
        publish()
        if (jobId >= 0) jobSettled(jobId)
        pump()
    }

    /** Vuelve a poner en cola las canciones fallidas o canceladas de un enlace. */
    fun retryJob(context: Context, jobId: Long) {
        app = context.applicationContext
        val again = synchronized(lock) {
            notified.remove(jobId)
            var found: DownloadJob? = null
            jobs = jobs.map { j ->
                if (j.id != jobId) j else {
                    // Lista que ni se pudo leer: se vuelve a leer.
                    val reread = !j.single && j.items.isEmpty()
                    j.copy(
                        error = null,
                        resolving = reread,
                        items = j.items.map { i ->
                            if (i.state == ItemState.FAILED || i.state == ItemState.CANCELED) {
                                i.copy(state = ItemState.QUEUED, progress = null, error = null)
                            } else i
                        },
                    ).also { found = it }
                }
            }
            found
        } ?: return
        publish()
        DownloadService.ensureRunning(app)
        if (again.resolving) scope.launch { resolve(again) } else pump()
    }

    fun retryItem(context: Context, itemId: Long) {
        app = context.applicationContext
        synchronized(lock) {
            jobs.firstOrNull { j -> j.items.any { it.id == itemId } }?.let { notified.remove(it.id) }
            jobs = jobs.map { j ->
                j.copy(error = null, items = j.items.map { i ->
                    if (i.id == itemId && !i.state.active && i.state != ItemState.DONE) {
                        i.copy(state = ItemState.QUEUED, progress = null, error = null)
                    } else i
                })
            }
        }
        publish()
        DownloadService.ensureRunning(app)
        pump()
    }

    /** Quita de la lista los enlaces terminados. */
    fun clearFinished() {
        synchronized(lock) { jobs = jobs.filter { it.active } }
        publish()
    }

    // ---- Trabajo ----

    private fun publish() {
        DownloadBus.publish(DownloadStatus(synchronized(lock) { jobs }))
    }

    private fun update(jobId: Long, f: (DownloadJob) -> DownloadJob) {
        synchronized(lock) { jobs = jobs.map { if (it.id == jobId) f(it) else it } }
        publish()
    }

    private fun updateItem(itemId: Long, f: (DownloadItem) -> DownloadItem) {
        synchronized(lock) {
            jobs = jobs.map { j -> if (j.items.none { it.id == itemId }) j else j.copy(items = j.items.map { if (it.id == itemId) f(it) else it }) }
        }
        publish()
    }

    /** Lee las canciones de una lista sin bajarlas. */
    private suspend fun resolve(job: DownloadJob) {
        try {
            ensureEngine()
            val processId = "res-${job.id}-${System.nanoTime()}"
            synchronized(lock) { processes[-job.id] = processId }
            val request = YoutubeDLRequest(job.url).apply {
                addOption("--flat-playlist")
                addOption("--dump-single-json")
                addOption("--yes-playlist")
                addOption("--socket-timeout", "30")
            }
            val out = YoutubeDL.getInstance().execute(request, processId, null).out
            val root = JSONObject(out)
            val entries = root.optJSONArray("entries")
            val title = cleanTitle(root.optString("title").ifBlank { "Lista" })
            val owner = artistName(root.optString("channel").ifBlank { root.optString("uploader") })
            synchronized(lock) {
                processes.remove(-job.id)
                jobs = jobs.map { j ->
                    if (j.id != job.id || !j.resolving) j else {
                        val items = (0 until (entries?.length() ?: 0)).map { k ->
                            val e = entries!!.optJSONObject(k)
                            DownloadItem(
                                id = nextId++,
                                index = k + 1,
                                title = e?.optString("title")?.ifBlank { null } ?: "Canción ${k + 1}",
                                artist = artistName(e?.optString("channel")?.ifBlank { e.optString("uploader") }) ?: owner,
                            )
                        }
                        j.copy(
                            title = title,
                            resolving = false,
                            items = items,
                            error = if (items.isEmpty()) "La lista está vacía o es privada" else null,
                        )
                    }
                }
            }
        } catch (e: YoutubeDL.CanceledException) {
            synchronized(lock) { processes.remove(-job.id) }
        } catch (e: Exception) {
            Log.w(TAG, "No se pudo leer la lista", e)
            synchronized(lock) { processes.remove(-job.id) }
            update(job.id) { if (it.resolving) it.copy(resolving = false, error = errorText(e) ?: "No se pudo leer la lista") else it }
        }
        publish()
        jobSettled(job.id)
        pump()
    }

    /** Arranca canciones en cola hasta tener [PARALLEL] en marcha. */
    private fun pump() {
        val start = mutableListOf<Pair<DownloadJob, DownloadItem>>()
        synchronized(lock) {
            var running = jobs.sumOf { j -> j.items.count { it.state == ItemState.DOWNLOADING || it.state == ItemState.CONVERTING } }
            for (j in jobs) {
                if (j.resolving) continue
                for (i in j.items) {
                    if (running >= PARALLEL) break
                    if (i.state == ItemState.QUEUED) {
                        start += j to i
                        running++
                    }
                }
            }
            val ids = start.map { it.second.id }.toSet()
            jobs = jobs.map { j -> j.copy(items = j.items.map { if (it.id in ids) it.copy(state = ItemState.DOWNLOADING, progress = null) else it }) }
        }
        if (start.isNotEmpty()) publish()
        for ((j, i) in start) scope.launch { runItem(j, i) }
    }

    private fun stillWanted(itemId: Long) = synchronized(lock) {
        jobs.any { j -> j.items.any { it.id == itemId && it.state.active } }
    }

    private suspend fun runItem(job: DownloadJob, item: DownloadItem) {
        var error: String? = null
        var saved = false
        val work = File(app.cacheDir, "ytdl/${item.id}-${System.currentTimeMillis()}").apply { mkdirs() }
        try {
            ensureEngine()
            val ctx = EighthApplication.get(app)
            val treeUri = ctx.prefs.getTreeUri()
            if (treeUri == null || !MusicFolderWriter.canWrite(app, treeUri)) {
                error = "Sin permiso para guardar en la carpeta de música"
            } else {
                // aria2c (varias conexiones) es mucho más rápido; si falla
                // con alguna canción, se reintenta con el descargador normal.
                error = fetch(job, item, work, aria2 = true)
                if (error != null && stillWanted(item.id)) {
                    work.listFiles()?.forEach { it.deleteRecursively() }
                    updateItem(item.id) { it.copy(state = ItemState.DOWNLOADING, progress = null) }
                    error = fetch(job, item, work, aria2 = false)
                }
                if (error == null && stillWanted(item.id)) {
                    val writer = MusicFolderWriter(app, treeUri, ctx.libraryRepository.resolveFolderPath(treeUri))
                    val files = work.listFiles { f -> f.extension.equals("mp3", true) }.orEmpty()
                    if (files.isEmpty()) error = "No se generó el MP3"
                    val paths = files.mapNotNull { f ->
                        runCatching { writer.copy(f) }
                            .onSuccess { saved = true }
                            .onFailure { error = "No se pudo guardar: ${it.message}" }
                            .getOrNull()
                    }
                    writer.scan(paths)
                    if (saved) DownloadBus.emit(DownloadEvent.LibraryChanged)
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Descarga fallida", e)
            error = e.message ?: "Error desconocido"
        } finally {
            work.deleteRecursively()
        }
        updateItem(item.id) {
            if (it.state == ItemState.CANCELED) it
            else if (saved) it.copy(state = ItemState.DONE, progress = 1f, error = null)
            else it.copy(state = ItemState.FAILED, progress = null, error = error ?: "La descarga falló")
        }
        jobSettled(job.id)
        pump()
    }

    /** Ejecuta yt-dlp para una canción; devuelve el error o null. */
    private fun fetch(job: DownloadJob, item: DownloadItem, work: File, aria2: Boolean): String? {
        val request = buildRequest(job, item, work, aria2)
        val processId = "dl-${item.id}-${System.nanoTime()}"
        synchronized(lock) {
            if (!stillWanted(item.id)) return null
            processes[item.id] = processId
        }
        return try {
            YoutubeDL.getInstance().execute(request, processId) { progress, _, line ->
                onLine(item, line, progress)
            }
            null
        } catch (e: YoutubeDL.CanceledException) {
            null
        } catch (e: Exception) {
            Log.w(TAG, "yt-dlp falló (aria2=$aria2)", e)
            // Con el MP3 ya hecho, un aviso tardío no es un fallo.
            if (work.listFiles { f -> f.extension.equals("mp3", true) }.orEmpty().isNotEmpty()) null
            else errorText(e) ?: "La descarga falló"
        } finally {
            synchronized(lock) { if (processes[item.id] == processId) processes.remove(item.id) }
        }
    }

    private fun buildRequest(job: DownloadJob, item: DownloadItem, work: File, aria2: Boolean) = YoutubeDLRequest(job.url).apply {
        addOption("-f", "bestaudio/best")
        addOption("--extract-audio")
        addOption("--audio-format", "mp3")
        addOption("--audio-quality", "0")
        addOption("--embed-metadata")
        addOption("--embed-thumbnail")
        addOption("--convert-thumbnails", "jpg")
        // Portada cuadrada (las miniaturas de YouTube son 16:9).
        addOption(
            "--ppa",
            "ThumbnailsConvertor+FFmpeg_o:-c:v mjpeg -vf crop=\"'if(gt(ih,iw),iw,ih)':'if(gt(iw,ih),ih,iw)'\"",
        )
        // Vídeos normales (sin ficha de YouTube Music): "Artista - Título
        // (Official Video)" pasa a artista + título limpio. Las pistas de
        // YouTube Music ya traen artista/título/álbum y no se tocan.
        addOption("--parse-metadata", """%(track&@|)s%(title)s:^(?P<artist>[^@].*?) [-–—] (?P<track>.+)$""")
        addCommands(
            listOf(
                "--replace-in-metadata", "track",
                """\s*[\(\[][^\)\]]*\b(?i:official|video|audio|lyrics?|visuali[sz]er|remaster(?:ed)?|4k|hd|hq|mv)\b[^\)\]]*[\)\]]""",
                "",
            ),
        )
        // Sin la descripción del vídeo (enlaces, letra…) en las etiquetas.
        addOption("--parse-metadata", ":(?P<meta_description>)")
        addOption("--parse-metadata", ":(?P<meta_synopsis>)")
        addOption("--parse-metadata", ":(?P<meta_purl>)")
        if (job.single) {
            addOption("--no-playlist")
        } else {
            // Solo esta canción de la lista: conserva el número de pista y
            // los datos del álbum igual que si se bajara la lista entera.
            addOption("--yes-playlist")
            addOption("--playlist-items", item.index.toString())
            if (YoutubeUrls.isMusicAlbum(job.url)) {
                addOption("--parse-metadata", "playlist_index:%(track_number)s")
            }
        }
        if (aria2) addOption("--downloader", "libaria2c.so")
        addOption("--concurrent-fragments", "4")
        addOption("--no-mtime")
        addOption("--retries", "10")
        addOption("--fragment-retries", "10")
        addOption("--socket-timeout", "30")
        addOption("-o", "${work.absolutePath}/%(artist,uploader)s - %(track,title)s.%(ext)s")
    }

    private fun onLine(item: DownloadItem, line: String, progress: Float) {
        Log.d(TAG, line)
        when {
            line.startsWith("[ExtractAudio]") || line.startsWith("[EmbedThumbnail]") || line.startsWith("[Metadata]") ->
                updateItem(item.id) { if (it.state.active) it.copy(state = ItemState.CONVERTING, progress = null) else it }
            DESTINATION.containsMatchIn(line) -> {
                val name = File(DESTINATION.find(line)!!.groupValues[1].trim()).nameWithoutExtension
                // Canción suelta: el título real llega con el nombre del archivo.
                if (item.index == 0 && !name.endsWith(".webp") && !name.endsWith(".jpg")) {
                    val artist = name.substringBefore(" - ", "").ifBlank { null }
                    val title = if (artist != null) name.substringAfter(" - ") else name
                    updateItem(item.id) { if (it.state.active) it.copy(title = title, artist = artist) else it }
                }
            }
            progress in 0f..100f -> updateItem(item.id) {
                if (it.state == ItemState.DOWNLOADING) it.copy(progress = progress / 100f) else it
            }
        }
    }

    /** Si el enlace ya no tiene nada en marcha, avisa del resultado. */
    private fun jobSettled(jobId: Long) {
        val job = synchronized(lock) {
            val j = jobs.firstOrNull { it.id == jobId }
            if (j == null || j.active || !notified.add(jobId)) return
            j
        }
        val canceledAll = job.items.isNotEmpty() && job.items.all { it.state == ItemState.CANCELED || it.state == ItemState.DONE } && job.done == 0
        val error = job.error ?: job.items.firstOrNull { it.state == ItemState.FAILED }?.error
        DownloadBus.emit(DownloadEvent.Finished(job.done, if (canceledAll) null else error))
    }

    private suspend fun ensureEngine() = engine.withLock {
        if (!engineReady) {
            YoutubeDL.getInstance().init(app)
            FFmpeg.getInstance().init(app)
            Aria2c.getInstance().init(app)
            engineReady = true
        }
        // YouTube cambia a menudo: yt-dlp se actualiza cada pocos días.
        val prefs = app.getSharedPreferences("downloads", Context.MODE_PRIVATE)
        val last = prefs.getLong(KEY_LAST_UPDATE, 0L)
        if (System.currentTimeMillis() - last > UPDATE_EVERY_MS) {
            runCatching { YoutubeDL.getInstance().updateYoutubeDL(app, YoutubeDL.UpdateChannel._STABLE) }
                .onSuccess { prefs.edit { putLong(KEY_LAST_UPDATE, System.currentTimeMillis()) } }
        }
    }

    private fun errorText(e: Exception): String? =
        e.message?.lineSequence()?.lastOrNull { it.contains("ERROR") }?.substringAfter("ERROR:")?.trim()?.ifBlank { null }

    /** "Album - Nombre" (YouTube Music) → "Nombre". */
    private fun cleanTitle(t: String) = t.removePrefix("Album - ").removePrefix("Álbum - ").trim()

    private fun artistName(s: String?) = s?.removeSuffix(" - Topic")?.trim()?.ifBlank { null }

    private val DESTINATION = Regex("""Destination:\s*(.+)$""")
}
