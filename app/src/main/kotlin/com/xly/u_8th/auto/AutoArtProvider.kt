package com.xly.u_8th.auto

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.xly.u_8th.data.ArtCache
import com.xly.u_8th.playback.PlaybackCatalog
import kotlinx.coroutines.runBlocking
import java.io.File
import java.io.FileNotFoundException

/**
 * Portadas para Android Auto. Auto corre en otro proceso y no puede abrir
 * los `file://` de la caché ni los archivos de la carpeta de música, así
 * que cada carátula del árbol apunta aquí: `content://<app>.autoart/<ruta>`.
 * Solo lectura y solo imágenes de canciones de la biblioteca.
 */
class AutoArtProvider : ContentProvider() {

    override fun onCreate(): Boolean = true

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (mode != "r") throw SecurityException("Solo lectura")
        val context = context ?: throw FileNotFoundException()
        val path = uri.lastPathSegment ?: throw FileNotFoundException()
        val song = AutoLibraryStore.peek()?.song(path)
            ?: PlaybackCatalog.contents().firstOrNull { it.path == path }
            ?: throw FileNotFoundException(path)
        // openFile corre en un hilo del binder, no en el principal: puede esperar.
        val art = runBlocking {
            val cache = ArtCache(context)
            runCatching { cache.sessionArtUri(song) }.getOrNull() ?: runCatching { cache.getArtUri(song) }.getOrNull()
        } ?: throw FileNotFoundException(path)
        return when (art.scheme) {
            "file" -> ParcelFileDescriptor.open(File(art.path ?: throw FileNotFoundException()), ParcelFileDescriptor.MODE_READ_ONLY)
            else -> context.contentResolver.openFileDescriptor(art, "r") ?: throw FileNotFoundException(path)
        }
    }

    override fun getType(uri: Uri): String = "image/*"

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0

    companion object {
        fun authority(context: Context) = context.packageName + ".autoart"

        fun uriFor(context: Context, path: String): Uri =
            Uri.Builder().scheme("content").authority(authority(context)).appendPath(path).build()
    }
}
