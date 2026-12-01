package com.xly.u_8th.download

import android.content.Context
import android.media.MediaScannerConnection
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.core.net.toUri
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.File
import kotlin.coroutines.resume

/**
 * Copia los MP3 terminados a la carpeta de música elegida por el usuario
 * (árbol SAF o ruta directa) y avisa a MediaStore para que la biblioteca
 * los vea al releer.
 */
class MusicFolderWriter(
    private val context: Context,
    private val treeUri: String,
    /** Ruta real de la carpeta, si se puede resolver (para MediaStore). */
    private val folderPath: String?,
) {

    /** Devuelve la ruta en disco del archivo copiado, si se conoce. */
    fun copy(src: File): String? {
        if (treeUri.startsWith("/") || treeUri.startsWith("file://")) {
            val dir = File(if (treeUri.startsWith("file://")) treeUri.toUri().path!! else treeUri)
            val dest = uniqueFile(dir, src.name)
            src.copyTo(dest)
            return dest.path
        }
        val resolver = context.contentResolver
        val tree = treeUri.toUri()
        val parent = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        // Sin extensión: el proveedor añade ".mp3" por el MIME y numera si
        // ya existe un archivo con el mismo nombre.
        val doc = DocumentsContract.createDocument(resolver, parent, "audio/mpeg", src.nameWithoutExtension)
            ?: error("No se pudo crear el archivo en la carpeta de música")
        try {
            resolver.openOutputStream(doc)!!.use { out -> src.inputStream().use { it.copyTo(out) } }
        } catch (e: Exception) {
            runCatching { DocumentsContract.deleteDocument(resolver, doc) }
            throw e
        }
        val name = resolver.query(doc, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
        return if (folderPath != null && name != null) "$folderPath/$name" else null
    }

    /** Indexa [paths] en MediaStore y espera a que termine. */
    suspend fun scan(paths: List<String>) {
        if (paths.isEmpty()) return
        suspendCancellableCoroutine { cont ->
            var pending = paths.size
            MediaScannerConnection.scanFile(context, paths.toTypedArray(), null) { _, _ ->
                synchronized(this) {
                    pending--
                    if (pending == 0 && cont.isActive) cont.resume(Unit)
                }
            }
        }
    }

    companion object {
        /** ¿Se puede escribir en la carpeta de música? (el permiso SAF
         *  antiguo era solo de lectura: hay que volver a elegirla). */
        fun canWrite(context: Context, treeUri: String?): Boolean {
            if (treeUri.isNullOrEmpty()) return false
            if (treeUri.startsWith("/") || treeUri.startsWith("file://")) {
                return File(if (treeUri.startsWith("file://")) treeUri.toUri().path!! else treeUri).canWrite()
            }
            val uri = treeUri.toUri()
            return context.contentResolver.persistedUriPermissions.any { it.uri == uri && it.isWritePermission }
        }
    }

    private fun uniqueFile(dir: File, name: String): File {
        var f = File(dir, name)
        var n = 1
        while (f.exists()) f = File(dir, "${name.substringBeforeLast('.')} ($n).${name.substringAfterLast('.')}").also { n++ }
        return f
    }
}
