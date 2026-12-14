package com.xly.u_8th.remote

import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel

/**
 * QR de emparejamiento: un enlace `eighth://pair?c=<código>` que el móvil
 * abre (cámara o lector de la app) para aprobar el navegador que lo enseña.
 */
object PairQr {

    private val CODE = Regex("""^eighth://pair\?c=([0-9a-f]{32})$""")

    fun link(code: String) = "eighth://pair?c=$code"

    /** Código de un enlace escaneado; null si no es un QR de 8th. */
    fun codeFrom(text: String?): String? = text?.trim()?.let { CODE.find(it)?.groupValues?.get(1) }

    /** SVG en blanco y negro, con un módulo de margen; la web lo escala. */
    fun svg(text: String): String {
        val m = QRCodeWriter().encode(
            text, BarcodeFormat.QR_CODE, 0, 0,
            mapOf(EncodeHintType.MARGIN to 1, EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M),
        )
        val path = StringBuilder()
        for (y in 0 until m.height) {
            var x = 0
            while (x < m.width) {
                if (!m.get(x, y)) { x++; continue }
                val start = x
                while (x < m.width && m.get(x, y)) x++
                path.append("M$start ${y}h${x - start}v1h-${x - start}z")
            }
        }
        return """<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 ${m.width} ${m.height}" shape-rendering="crispEdges">""" +
            """<rect width="100%" height="100%" fill="#fff"/><path fill="#000" d="$path"/></svg>"""
    }
}
