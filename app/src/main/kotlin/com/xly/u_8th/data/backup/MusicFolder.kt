package com.xly.u_8th.data.backup

import android.content.ContentResolver
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.provider.OpenableColumns
import androidx.core.net.toUri
import com.xly.u_8th.domain.Song
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicInteger

/** Lee los archivos de las canciones para exportarlos. */
internal class MusicSource(private val resolver: ContentResolver, folderPath: String?, treeUri: String?) {
    private val folder = folderPath?.trimEnd('/')?.plus("/")
    private val treeId = treeUri?.let { runCatching { DocumentsContract.getTreeDocumentId(it.toUri()) }.getOrNull() }
    private val taken = HashSet<String>()

    fun size(song: Song): Long {
        song.filePath?.let { File(it).length() }?.takeIf { it > 0 }?.let { return it }
        if (!song.isContentUri) return File(song.path).length()
        return runCatching { resolver.openAssetFileDescriptor(song.playUri.toUri(), "r")?.use { it.length } }.getOrNull()?.coerceAtLeast(0) ?: 0
    }

    fun open(song: Song): InputStream? = runCatching {
        if (song.isContentUri) resolver.openInputStream(song.playUri.toUri()) else File(song.path).inputStream()
    }.getOrNull()

    /** Ruta de [song] dentro de la carpeta de música, sin repetir; null si no se sabe. */
    fun relativePath(song: Song): String? {
        val path = safeMusicPath(rawPath(song) ?: return null) ?: return null
        if (taken.add(path.lowercase())) return path
        val base = path.substringBeforeLast('.')
        val extension = path.substringAfterLast('.')
        return generateSequence(2) { it + 1 }.map { "$base ($it).$extension" }.first { taken.add(it.lowercase()) }
    }

    private fun rawPath(song: Song): String? {
        val file = song.filePath ?: song.path.takeUnless { it.startsWith("content://") }
        if (file != null) return if (folder != null && file.startsWith(folder)) file.removePrefix(folder) else file.substringAfterLast('/')
        val uri = song.playUri.toUri()
        val docId = runCatching { DocumentsContract.getDocumentId(uri) }.getOrNull()
        if (docId != null && treeId != null && docId.startsWith(treeId)) return docId.removePrefix(treeId)
        return runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
        }.getOrNull()
    }
}

/**
 * Crea archivos en la carpeta de música elegida. Cada uno se escribe con
 * otro nombre y se renombra al acabar: si se corta, no queda una canción a medias.
 */
internal class MusicTarget(private val resolver: ContentResolver, private val tree: Uri) {
    private class Child(val id: String, val isDir: Boolean, val size: Long)

    private val rootId = DocumentsContract.getTreeDocumentId(tree)
    private val listings = HashMap<String, MutableMap<String, Child>>()

    /** Archivos creados, para que Android los indexe. */
    val written = ArrayList<String>()

    /** ¿Hay ya un archivo igual (mismo sitio y tamaño)? */
    fun has(path: String, size: Long): Boolean {
        var dir = rootId
        val parts = path.split('/')
        for (part in parts.dropLast(1)) dir = children(dir)[part.lowercase()]?.takeIf { it.isDir }?.id ?: return false
        return size > 0 && children(dir)[parts.last().lowercase()]?.size == size
    }

    fun write(path: String, copy: (OutputStream) -> Unit) {
        val parts = path.split('/')
        var dir = rootId
        for (part in parts.dropLast(1)) dir = folder(dir, part)
        val siblings = children(dir)
        val name = freeName(parts.last(), siblings.keys)
        val partName = "$name.part"
        siblings.remove(partName.lowercase())?.let { runCatching { DocumentsContract.deleteDocument(resolver, uri(it.id)) } }
        val temp = DocumentsContract.createDocument(resolver, uri(dir), BINARY, partName) ?: throw IOException("No se pudo crear $name")
        try {
            (resolver.openOutputStream(temp) ?: throw IOException("No se pudo escribir $name")).use(copy)
            val done = DocumentsContract.renameDocument(resolver, temp, name) ?: temp
            val id = DocumentsContract.getDocumentId(done)
            siblings[name.lowercase()] = Child(id, isDir = false, size = -1)
            filePath(id)?.let(written::add)
        } catch (e: Throwable) {
            runCatching { DocumentsContract.deleteDocument(resolver, temp) }
            throw e
        }
    }

    private fun folder(parent: String, name: String): String {
        val siblings = children(parent)
        siblings[name.lowercase()]?.takeIf { it.isDir }?.let { return it.id }
        val created = DocumentsContract.createDocument(resolver, uri(parent), Document.MIME_TYPE_DIR, name)
            ?: throw IOException("No se pudo crear la carpeta $name")
        val id = DocumentsContract.getDocumentId(created)
        siblings[name.lowercase()] = Child(id, isDir = true, size = 0)
        listings[id] = HashMap()
        return id
    }

    private fun freeName(name: String, taken: Set<String>): String {
        if (name.lowercase() !in taken) return name
        val base = name.substringBeforeLast('.')
        val extension = name.substringAfterLast('.')
        return generateSequence(2) { it + 1 }.map { "$base ($it).$extension" }.first { it.lowercase() !in taken }
    }

    private fun children(dir: String): MutableMap<String, Child> = listings.getOrPut(dir) {
        val out = HashMap<String, Child>()
        resolver.query(
            DocumentsContract.buildChildDocumentsUriUsingTree(tree, dir),
            arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE, Document.COLUMN_SIZE),
            null, null, null,
        )?.use { c ->
            while (c.moveToNext()) {
                val name = c.getString(1) ?: continue
                out[name.lowercase()] = Child(c.getString(0) ?: continue, c.getString(2) == Document.MIME_TYPE_DIR, c.getLong(3))
            }
        }
        out
    }

    private fun uri(id: String) = DocumentsContract.buildDocumentUriUsingTree(tree, id)

    /** "primary:Music/a.mp3" o "1A2B-3C4D:Music/a.mp3" -> ruta de verdad. */
    private fun filePath(id: String): String? {
        val volume = id.substringBefore(':', "").ifEmpty { return null }
        val root = if (volume == "primary") "/storage/emulated/0" else "/storage/$volume"
        return "$root/${id.substringAfter(':')}"
    }

    private companion object {
        /** Tipo genérico: con uno de audio, Android puede cambiar la extensión. */
        const val BINARY = "application/octet-stream"
    }
}

/** Indexa [paths] y espera a que Android termine (con un tope). */
internal suspend fun scanMusic(context: Context, paths: List<String>) {
    if (paths.isEmpty()) return
    val left = AtomicInteger(paths.size)
    val done = CompletableDeferred<Unit>()
    MediaScannerConnection.scanFile(context, paths.toTypedArray(), null) { _, _ ->
        if (left.decrementAndGet() == 0) done.complete(Unit)
    }
    withTimeoutOrNull(30_000L + paths.size * 500L) { done.await() }
}
