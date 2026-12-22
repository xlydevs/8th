package com.xly.u_8th.data

import android.app.RecoverableSecurityException
import android.content.Context
import android.content.IntentSender
import android.media.MediaMetadataRetriever
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.core.net.toUri
import com.xly.u_8th.domain.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.jaudiotagger.audio.AudioFileIO
import org.jaudiotagger.tag.FieldKey
import org.jaudiotagger.tag.TagOptionSingleton
import org.jaudiotagger.tag.images.ArtworkFactory
import org.jaudiotagger.tag.reference.PictureTypes
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.logging.Level
import java.util.logging.Logger
import kotlin.coroutines.resume

/** Etiqueta editable y su clave en jaudiotagger. */
enum class TagField(val key: FieldKey) {
    TITLE(FieldKey.TITLE),
    ARTIST(FieldKey.ARTIST),
    ALBUM(FieldKey.ALBUM),
    ALBUM_ARTIST(FieldKey.ALBUM_ARTIST),
    YEAR(FieldKey.YEAR),
    GENRE(FieldKey.GENRE),
    TRACK(FieldKey.TRACK),
}

/** Qué hacer con la portada incrustada. */
sealed interface CoverChange {
    data object Keep : CoverChange
    data object Remove : CoverChange
    class Replace(val jpeg: ByteArray) : CoverChange
}

/** Cambios para una canción: solo los campos presentes se tocan ("" borra). */
class TagChanges(val fields: Map<TagField, String>, val cover: CoverChange = CoverChange.Keep) {
    val isEmpty: Boolean get() = fields.isEmpty() && cover == CoverChange.Keep
}

/**
 * La canción como quedará con [changes]: la pantalla la enseña al guardar,
 * sin esperar a que se escriba el archivo y el sistema lo relea.
 */
fun Song.withTags(changes: TagChanges): Song {
    fun tag(field: TagField, now: String?): String? =
        if (field in changes.fields) changes.fields[field]?.trim()?.ifEmpty { null } else now
    val album = tag(TagField.ALBUM, album)
    return copy(
        title = tag(TagField.TITLE, title),
        artist = MetadataFixes.artistFor(album, tag(TagField.ARTIST, artist)),
        album = album,
        year = if (TagField.YEAR in changes.fields) tag(TagField.YEAR, null)?.take(4)?.toIntOrNull() else year,
        // MediaStore codifica disco * 1000 + pista: el disco se conserva.
        trackNumber = if (TagField.TRACK in changes.fields) {
            tag(TagField.TRACK, null)?.toIntOrNull()?.takeIf { it > 0 }?.let { it + (trackNumber ?: 0) / 1000 * 1000 }
        } else {
            trackNumber
        },
        albumArt = when (val cover = changes.cover) {
            CoverChange.Keep -> albumArt
            CoverChange.Remove -> null
            is CoverChange.Replace -> cover.jpeg
        },
    )
}

/**
 * Reescribe las etiquetas y la portada de los archivos con jaudiotagger (el
 * audio no se toca).
 *
 * Cada archivo se copia a la caché, jaudiotagger reescribe esa copia y esta
 * se vuelca sobre el original por el mismo descriptor: la canción conserva
 * su URI (playlists, cola) y MediaStore solo tiene que releerla.
 *
 * Permisos, igual que [SongDeleter]: documento SAF o carpeta de música con
 * escritura, ruta directa o MediaStore; si el archivo no es de la app, el
 * sistema pide permiso ([Result.request]) y luego se reintenta.
 */
class TagEditor(private val context: Context) {

    class Edit(val song: Song, val changes: TagChanges)

    class WriteRequest(val intentSender: IntentSender, val edits: List<Edit>)

    class Result(val edited: List<Edit>, val failed: List<Edit>, val request: WriteRequest?)

    private val resolver get() = context.contentResolver

    /** Etiquetas actuales del archivo (vacías si no se pueden leer). */
    suspend fun read(song: Song): Map<TagField, String> = withContext(Dispatchers.IO) {
        val retriever = MediaMetadataRetriever()
        try {
            if (song.isContentUri) {
                retriever.setDataSource(context, song.playUri.toUri())
            } else {
                retriever.setDataSource(song.filePath ?: song.path)
            }
            fun get(key: Int) = retriever.extractMetadata(key)?.trim().orEmpty()
            mapOf(
                TagField.TITLE to get(MediaMetadataRetriever.METADATA_KEY_TITLE),
                TagField.ARTIST to get(MediaMetadataRetriever.METADATA_KEY_ARTIST),
                TagField.ALBUM to get(MediaMetadataRetriever.METADATA_KEY_ALBUM),
                TagField.ALBUM_ARTIST to get(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST),
                TagField.YEAR to get(MediaMetadataRetriever.METADATA_KEY_YEAR)
                    .ifEmpty { get(MediaMetadataRetriever.METADATA_KEY_DATE).take(4) }
                    .takeIf { it != "0" }.orEmpty(),
                TagField.GENRE to get(MediaMetadataRetriever.METADATA_KEY_GENRE),
                TagField.TRACK to get(MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER).substringBefore('/'),
            )
        } catch (_: Exception) {
            emptyMap()
        } finally {
            runCatching { retriever.release() }
        }
    }

    suspend fun apply(edits: List<Edit>, musicTreeUri: String?): Result = withContext(Dispatchers.IO) {
        val tree = writableMusicTree(resolver, musicTreeUri)
        val edited = mutableListOf<Edit>()
        val failed = mutableListOf<Edit>()
        val needGrant = mutableListOf<Edit>()
        var grantSender: IntentSender? = null
        val scanPaths = mutableListOf<String>()
        val work = File(context.cacheDir, "tag_edit").apply { mkdirs() }

        for (edit in edits) {
            val song = edit.song
            val contentUri = (song.contentUri ?: song.path).takeIf { it.startsWith("content://") }?.toUri()
            val filePath = (song.filePath ?: song.path).takeIf { it.startsWith("/") }
            val ext = fileExtension(song)
            if (!supportsTags(ext) || (edit.changes.cover is CoverChange.Replace && !supportsCover(ext))) {
                failed += edit
                continue
            }
            try {
                val pfd = openForWrite(contentUri, filePath, tree) ?: run {
                    failed += edit
                    continue
                }
                pfd.use { rewrite(it, ext, edit.changes, work) }
                edited += edit
                filePath?.let { scanPaths += it }
            } catch (e: SecurityException) {
                when {
                    contentUri?.authority != MediaStore.AUTHORITY -> failed += edit
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> needGrant += edit
                    Build.VERSION.SDK_INT == Build.VERSION_CODES.Q && e is RecoverableSecurityException -> {
                        needGrant += edit
                        if (grantSender == null) grantSender = e.userAction.actionIntent.intentSender
                    }
                    else -> failed += edit
                }
            } catch (_: Exception) {
                failed += edit
            }
        }
        work.listFiles()?.forEach { it.delete() }

        // MediaStore relee las etiquetas nuevas antes de recargar la biblioteca.
        if (scanPaths.isNotEmpty()) scan(scanPaths)

        val request = when {
            needGrant.isEmpty() -> null
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> {
                val uris = needGrant.map { (it.song.contentUri ?: it.song.path).toUri() }
                runCatching { MediaStore.createWriteRequest(resolver, uris).intentSender }.getOrNull()
                    ?.let { WriteRequest(it, needGrant) }
            }
            else -> grantSender?.let { WriteRequest(it, needGrant) }
        }
        if (request == null) failed += needGrant
        Result(edited, failed, request)
    }

    /** Descriptor de lectura y escritura del archivo; lanza SecurityException sin permiso. */
    private fun openForWrite(contentUri: Uri?, filePath: String?, tree: Uri?): ParcelFileDescriptor? {
        if (contentUri != null && contentUri.authority != MediaStore.AUTHORITY) {
            return resolver.openFileDescriptor(contentUri, "rw")
        }
        if (filePath != null && tree != null) {
            documentInTree(tree, filePath)?.let { doc ->
                runCatching { resolver.openFileDescriptor(doc, "rw") }.getOrNull()?.let { return it }
            }
        }
        if (contentUri == null) {
            val file = filePath?.let(::File)?.takeIf { it.isFile } ?: return null
            return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_WRITE)
        }
        return resolver.openFileDescriptor(contentUri, "rw")
    }

    private fun rewrite(pfd: ParcelFileDescriptor, ext: String, changes: TagChanges, work: File) {
        val copy = File(work, "song.$ext")
        // Los streams no se cierran: cerrarlos cerraría el descriptor de `pfd`.
        val src = FileInputStream(pfd.fileDescriptor).channel
        val size = src.size()
        copy.outputStream().use { out -> src.transferTo(0, size, out.channel) }

        writeTags(copy, changes)
        val length = copy.length()
        check(length > MIN_OUTPUT_BYTES && length > size / 4) { "copia sospechosa: $length de $size bytes" }

        val dst = FileOutputStream(pfd.fileDescriptor).channel
        copy.inputStream().use { inp ->
            var written = 0L
            while (written < length) written += dst.transferFrom(inp.channel, written, length - written)
        }
        dst.truncate(length)
        dst.force(true)
    }

    private suspend fun scan(paths: List<String>) = suspendCancellableCoroutine { cont ->
        var pending = paths.size
        MediaScannerConnection.scanFile(context, paths.toTypedArray(), null) { _, _ ->
            synchronized(this) {
                pending--
                if (pending == 0 && cont.isActive) cont.resume(Unit)
            }
        }
    }

    /** Extensión del archivo ("mp3"…): de la ruta o, si no hay, del nombre que da el proveedor. */
    fun fileExtension(song: Song): String {
        val path = (song.filePath ?: song.path).takeIf { it.startsWith("/") }
        path?.substringAfterLast('/')?.substringAfterLast('.', "")?.lowercase()?.takeIf { it.isNotEmpty() }?.let { return it }
        val uri = song.playUri.takeIf { it.startsWith("content://") }?.toUri() ?: return ""
        val name = runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull()
        return name?.substringAfterLast('.', "")?.lowercase().orEmpty()
    }

    private companion object {
        const val MIN_OUTPUT_BYTES = 1024L
    }
}

/** Formatos que jaudiotagger sabe reescribir. */
private val TAG_FORMATS = setOf("mp3", "m4a", "mp4", "m4b", "flac", "ogg", "oga", "wav", "aif", "aiff")

/** Formatos con etiquetas editables (Opus, por ejemplo, no). */
fun supportsTags(ext: String): Boolean = ext.lowercase() in TAG_FORMATS

/** Formatos en los que se puede incrustar portada. */
fun supportsCover(ext: String): Boolean = ext.lowercase() in setOf("mp3", "m4a", "mp4", "m4b", "flac", "ogg", "oga")

/**
 * Aplica [changes] a [file] en el sitio: solo los campos presentes ("" borra
 * el campo) y la portada según [TagChanges.cover].
 */
internal fun writeTags(file: File, changes: TagChanges) {
    configureTagger()
    val audio = AudioFileIO.read(file)
    val tag = audio.tagOrCreateAndSetDefault
    for ((field, value) in changes.fields) {
        val text = value.trim()
        if (text.isEmpty()) tag.deleteField(field.key) else tag.setField(field.key, text)
    }
    when (val cover = changes.cover) {
        CoverChange.Keep -> Unit
        CoverChange.Remove -> tag.deleteArtworkField()
        is CoverChange.Replace -> {
            tag.deleteArtworkField()
            val (width, height) = jpegSize(cover.jpeg) ?: (0 to 0)
            val artwork = ArtworkFactory.getNew().apply {
                binaryData = cover.jpeg
                mimeType = "image/jpeg"
                pictureType = PictureTypes.DEFAULT_ID
                this.width = width
                this.height = height
            }
            tag.setField(artwork)
        }
    }
    audio.commit()
}

@Volatile
private var taggerConfigured = false

/** Modo Android (sin java.awt) y sin el log de jaudiotagger. */
private fun configureTagger() {
    if (taggerConfigured) return
    TagOptionSingleton.getInstance().isAndroid = true
    Logger.getLogger("org.jaudiotagger").level = Level.OFF
    taggerConfigured = true
}

/** Ancho y alto de un JPEG leídos de su cabecera SOF; null si no lo es. */
internal fun jpegSize(bytes: ByteArray): Pair<Int, Int>? {
    fun u8(i: Int) = bytes[i].toInt() and 0xFF
    fun u16(i: Int) = (u8(i) shl 8) or u8(i + 1)
    if (bytes.size < 4 || u8(0) != 0xFF || u8(1) != 0xD8) return null
    var i = 2
    while (i + 9 < bytes.size) {
        if (u8(i) != 0xFF) return null
        val marker = u8(i + 1)
        if (marker == 0xFF) {
            i++
            continue
        }
        val isSof = marker in 0xC0..0xCF && marker != 0xC4 && marker != 0xC8 && marker != 0xCC
        if (isSof) return u16(i + 7) to u16(i + 5)
        i += 2 + u16(i + 2)
    }
    return null
}
