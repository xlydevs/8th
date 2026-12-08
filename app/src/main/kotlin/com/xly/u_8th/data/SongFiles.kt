package com.xly.u_8th.data

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import androidx.core.net.toUri

/*
 * Acceso de escritura a los archivos de las canciones, compartido por el
 * borrado y la edición de etiquetas.
 */

/** Árbol de la carpeta de música, solo si hay permiso de escritura. */
internal fun writableMusicTree(resolver: ContentResolver, treeUri: String?): Uri? {
    if (treeUri.isNullOrEmpty() || !treeUri.startsWith("content://")) return null
    val uri = treeUri.toUri()
    val canWrite = resolver.persistedUriPermissions.any { it.uri == uri && it.isWritePermission }
    return uri.takeIf { canWrite }
}

/** Documento del árbol (almacenamiento interno) que corresponde a [path], o null. */
internal fun documentInTree(tree: Uri, path: String): Uri? {
    val treeId = runCatching { DocumentsContract.getTreeDocumentId(tree) }.getOrNull() ?: return null
    val docId = primaryDocumentId(path) ?: return null
    if (!isInsideTree(treeId, docId)) return null
    return runCatching { DocumentsContract.buildDocumentUriUsingTree(tree, docId) }.getOrNull()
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
