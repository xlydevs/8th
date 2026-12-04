package com.xly.u_8th.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.os.Build
import android.net.Uri
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * Portadas que el usuario elige para sus playlists. Van como JPEG en
 * `files/playlist_covers/<id>.jpg`, fuera de las prefs: así el codec de
 * playlists no cambia y una portada borrada no deja rastro.
 */
class PlaylistCovers(context: Context) {
    private val appContext = context.applicationContext
    private val dir = File(appContext.filesDir, "playlist_covers")

    private fun fileFor(id: String) = File(dir, "${id.filter { it.isLetterOrDigit() }}.jpg")

    /** Todas las portadas guardadas, por id de playlist. Bloqueante (IO). */
    fun loadAll(ids: Collection<String>): Map<String, ByteArray> =
        ids.mapNotNull { id ->
            val f = fileFor(id)
            if (f.isFile) runCatching { id to f.readBytes() }.getOrNull() else null
        }.toMap()

    /**
     * Lee la imagen de [uri], la recorta al cuadrado central, la reduce a
     * [SIZE] px y la guarda. Devuelve los bytes guardados o null si no se
     * pudo decodificar. Bloqueante (IO).
     */
    fun save(id: String, uri: Uri): ByteArray? = runCatching {
        val decoded = decode(uri) ?: return null
        val side = minOf(decoded.width, decoded.height)
        val square = Bitmap.createBitmap(decoded, (decoded.width - side) / 2, (decoded.height - side) / 2, side, side)
        val target = minOf(side, SIZE)
        val scaled = if (side == target) square else Bitmap.createScaledBitmap(square, target, target, true)
        val bytes = ByteArrayOutputStream().use { out ->
            scaled.compress(Bitmap.CompressFormat.JPEG, 90, out)
            out.toByteArray()
        }
        if (scaled !== square) scaled.recycle()
        if (square !== decoded) square.recycle()
        decoded.recycle()
        dir.mkdirs()
        fileFor(id).writeBytes(bytes)
        bytes
    }.getOrNull()

    /**
     * Decodifica ya reducida (lado corto >= [SIZE]). ImageDecoder aplica la
     * rotación EXIF de las fotos de cámara; BitmapFactory (Android < 9) no.
     */
    private fun decode(uri: Uri): Bitmap? {
        val resolver = appContext.contentResolver
        if (Build.VERSION.SDK_INT >= 28) {
            val source = ImageDecoder.createSource(resolver, uri)
            return ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                val short = minOf(info.size.width, info.size.height)
                if (short > SIZE) {
                    val f = SIZE.toFloat() / short
                    decoder.setTargetSize((info.size.width * f).toInt(), (info.size.height * f).toInt())
                }
                // Software: createBitmap/compress no aceptan bitmaps HARDWARE.
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (minOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= SIZE) sample *= 2
        return resolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        }
    }

    fun delete(id: String) {
        fileFor(id).delete()
    }

    private companion object {
        const val SIZE = 800
    }
}
