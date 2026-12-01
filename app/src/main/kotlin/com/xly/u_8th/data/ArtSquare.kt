package com.xly.u_8th.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.ByteArrayOutputStream

/**
 * Normaliza portadas: cuadradas (recorte central; las miniaturas de YouTube
 * son 16:9 con bandas a los lados) y como mucho [MAX_SIDE] px, reducidas
 * con filtrado. Antes se reducía con inSampleSize, que parte la imagen por
 * la mitad: una 1280x720 quedaba en 640x360 y se veía borrosa.
 */
object ArtSquare {
    /** Diferencia de lados por debajo de la cual se considera cuadrada. */
    private const val SQUARE_TOLERANCE = 0.03f
    const val MAX_SIDE = 1200
    /** Una portada cuadrada y pequeña por debajo de esto se deja tal cual. */
    private const val KEEP_BYTES = 400 * 1024

    /** true si una imagen [width]x[height] necesita recorte. */
    fun needsCrop(width: Int, height: Int): Boolean {
        if (width <= 0 || height <= 0) return false
        val diff = kotlin.math.abs(width - height).toFloat() / maxOf(width, height)
        return diff > SQUARE_TOLERANCE
    }

    /** Lado final para una imagen [width]x[height] (cuadrado central, ≤ MAX_SIDE). */
    fun targetSide(width: Int, height: Int): Int = minOf(width, height, MAX_SIDE)

    /**
     * Portada lista para mostrar: los mismos bytes si ya es cuadrada, cabe
     * en [MAX_SIDE] y no pesa mucho; si no, JPEG recortado/reducido. null si
     * no se puede decodificar.
     */
    fun normalize(data: ByteArray): ByteArray? {
        if (data.isEmpty()) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(data, 0, data.size, bounds)
        val w = bounds.outWidth
        val h = bounds.outHeight
        if (w <= 0 || h <= 0) return null
        val crop = needsCrop(w, h)
        val side = targetSide(w, h)
        if (!crop && maxOf(w, h) <= MAX_SIDE && data.size <= KEEP_BYTES) return data

        // inSampleSize solo mientras el resultado siga ≥ lado final; el resto
        // lo hace el escalado con filtro.
        var sample = 1
        while (minOf(w, h) / (sample * 2) >= side) sample *= 2
        val bmp = BitmapFactory.decodeByteArray(
            data, 0, data.size,
            BitmapFactory.Options().apply { inSampleSize = sample },
        ) ?: return null
        val srcSide = minOf(bmp.width, bmp.height)
        val square = Bitmap.createBitmap(bmp, (bmp.width - srcSide) / 2, (bmp.height - srcSide) / 2, srcSide, srcSide)
        val finalBmp = if (srcSide > side) Bitmap.createScaledBitmap(square, side, side, true) else square
        val out = ByteArrayOutputStream()
        finalBmp.compress(Bitmap.CompressFormat.JPEG, 90, out)
        if (finalBmp !== square) finalBmp.recycle()
        if (square !== bmp) square.recycle()
        bmp.recycle()
        return out.toByteArray()
    }
}
