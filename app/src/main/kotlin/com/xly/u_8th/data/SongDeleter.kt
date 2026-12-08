package com.xly.u_8th.data

import android.app.RecoverableSecurityException
import android.content.ContentResolver
import android.content.Context
import android.content.IntentSender
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.core.net.toUri
import com.xly.u_8th.domain.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Borra canciones del almacenamiento del teléfono.
 *
 * Por orden, para no pedir permisos de más:
 * 1. Documento SAF (biblioteca leída por árbol): se borra con el permiso
 *    de la carpeta.
 * 2. Archivo dentro de la carpeta de música con permiso de escritura (el
 *    que se da al elegirla): se borra como documento del árbol, sin
 *    diálogo del sistema.
 * 3. Ruta directa: `File.delete()`.
 * 4. Fila de MediaStore: borrado directo si la app es la dueña; si no, el
 *    sistema pide confirmación ([Result.request]). Desde Android 11 un solo
 *    diálogo para todas y el propio sistema borra; en Android 10 un diálogo
 *    por canción que solo da permiso, y hay que reintentar.
 */
class SongDeleter(private val context: Context) {

    class SystemRequest(
        val intentSender: IntentSender,
        val songs: List<Song>,
        /** true: al aceptar, el sistema ya las borró. false: reintentar. */
        val systemDeletes: Boolean,
    )

    class Result(
        val deleted: List<Song>,
        val failed: List<Song>,
        val request: SystemRequest?,
    )

    private val resolver: ContentResolver get() = context.contentResolver

    suspend fun delete(songs: List<Song>, musicTreeUri: String?): Result = withContext(Dispatchers.IO) {
        val tree = writableTree(musicTreeUri)
        val deleted = mutableListOf<Song>()
        val failed = mutableListOf<Song>()
        val needSystem = mutableListOf<Song>()
        var grantSender: IntentSender? = null
        val scanPaths = mutableListOf<String>()

        for (song in songs) {
            val contentUri = (song.contentUri ?: song.path).takeIf { it.startsWith("content://") }?.toUri()
            val filePath = (song.filePath ?: song.path).takeIf { it.startsWith("/") }

            if (contentUri != null && contentUri.authority != MediaStore.AUTHORITY) {
                if (deleteDocument(contentUri)) deleted += song else failed += song
                continue
            }
            if (filePath != null && tree != null) {
                val doc = documentInTree(tree, filePath)
                if (doc != null && deleteDocument(doc)) {
                    deleted += song
                    continue
                }
            }
            if (contentUri == null) {
                val file = filePath?.let(::File)
                if (file != null && (file.delete() || !file.exists())) {
                    deleted += song
                    scanPaths += file.path
                } else {
                    failed += song
                }
                continue
            }
            try {
                resolver.delete(contentUri, null, null)
                deleted += song
            } catch (e: SecurityException) {
                when {
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> needSystem += song
                    Build.VERSION.SDK_INT == Build.VERSION_CODES.Q && e is RecoverableSecurityException -> {
                        needSystem += song
                        if (grantSender == null) grantSender = e.userAction.actionIntent.intentSender
                    }
                    else -> failed += song
                }
            } catch (_: Exception) {
                failed += song
            }
        }

        // Rutas directas: que MediaStore suelte la fila del archivo borrado.
        if (scanPaths.isNotEmpty()) {
            runCatching { MediaScannerConnection.scanFile(context, scanPaths.toTypedArray(), null, null) }
        }

        val request = when {
            needSystem.isEmpty() -> null
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> {
                val uris = needSystem.map { (it.contentUri ?: it.path).toUri() }
                runCatching { MediaStore.createDeleteRequest(resolver, uris).intentSender }.getOrNull()
                    ?.let { SystemRequest(it, needSystem, systemDeletes = true) }
            }
            else -> grantSender?.let { SystemRequest(it, needSystem, systemDeletes = false) }
        }
        if (request == null) failed += needSystem
        Result(deleted, failed, request)
    }

    private fun deleteDocument(uri: Uri): Boolean =
        try {
            DocumentsContract.deleteDocument(resolver, uri)
        } catch (_: Exception) {
            false
        }

    /** Árbol de la carpeta de música, solo si hay permiso de escritura. */
    private fun writableTree(treeUri: String?): Uri? {
        if (treeUri.isNullOrEmpty() || !treeUri.startsWith("content://")) return null
        val uri = treeUri.toUri()
        val canWrite = resolver.persistedUriPermissions.any { it.uri == uri && it.isWritePermission }
        return uri.takeIf { canWrite }
    }

    /** Documento del árbol (almacenamiento interno) que corresponde a [path], o null. */
    private fun documentInTree(tree: Uri, path: String): Uri? {
        val treeId = runCatching { DocumentsContract.getTreeDocumentId(tree) }.getOrNull() ?: return null
        val docId = primaryDocumentId(path) ?: return null
        if (!isInsideTree(treeId, docId)) return null
        return runCatching { DocumentsContract.buildDocumentUriUsingTree(tree, docId) }.getOrNull()
    }
}

// Alias del almacenamiento interno que MediaStore puede devolver en DATA.
@Suppress("SdCardPath")
private val PRIMARY_ROOTS = listOf("/storage/emulated/0/", "/sdcard/", "/storage/self/primary/")

/** "/storage/emulated/0/Music/a.mp3" -> "primary:Music/a.mp3" (ids del proveedor externalstorage). */
internal fun primaryDocumentId(path: String): String? {
    val root = PRIMARY_ROOTS.firstOrNull { path.startsWith(it) } ?: return null
    return "primary:" + path.removePrefix(root)
}

/** ¿[docId] cuelga del árbol [treeId]? ("primary:" es la raíz entera). */
internal fun isInsideTree(treeId: String, docId: String): Boolean =
    if (treeId.endsWith(":")) docId.startsWith(treeId) else docId.startsWith(treeId.trimEnd('/') + "/")
