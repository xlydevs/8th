package com.xly.u_8th

import com.xly.u_8th.remote.RemoteAuth
import com.xly.u_8th.remote.RemoteAuthStore
import com.xly.u_8th.ui.components.browserName
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PairQrAuthTest {

    private class MemStore : RemoteAuthStore {
        override var pin: String? = "123456"
        override var tokenHashes: List<String> = emptyList()
    }

    @Test
    fun `codes expire and only the requesting browser collects the token`() {
        var now = 0L
        val auth = RemoteAuth(MemStore()) { now }
        val code = auth.startQr("10.0.0.5", "UA")
        assertTrue(auth.approveQr(code))
        assertEquals(RemoteAuth.QrPoll.Expired, auth.awaitQr(code, "10.0.0.9", 0))
        val ok = auth.awaitQr(code, "10.0.0.5", 0) as RemoteAuth.QrPoll.Ok
        assertTrue(auth.isAuthorized(ok.token))

        val late = auth.startQr("10.0.0.5", "UA")
        assertEquals(RemoteAuth.QrPoll.Pending, auth.awaitQr(late, "10.0.0.5", 0))
        now += RemoteAuth.QR_TTL_MS + 1
        assertNull(auth.qrInfo(late))
        assertEquals(false, auth.approveQr(late))
    }

    @Test
    fun `old codes fall off when too many are requested`() {
        val auth = RemoteAuth(MemStore()) { 0L }
        val first = auth.startQr("a", "")
        repeat(RemoteAuth.MAX_QR) { auth.startQr("a", "") }
        assertNull(auth.qrInfo(first))
    }

    @Test
    fun `browser names are short`() {
        assertEquals("Chrome en macOS", browserName("Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 Chrome/140.0 Safari/537.36"))
        assertEquals("Firefox en Windows", browserName("Mozilla/5.0 (Windows NT 10.0; rv:140.0) Gecko/20100101 Firefox/140.0"))
        assertEquals("un navegador", browserName(""))
    }

    @Test
    fun `qr svg decodes back to the pairing link`() {
        val link = com.xly.u_8th.remote.PairQr.link("ab".repeat(16))
        val svg = com.xly.u_8th.remote.PairQr.svg(link)
        val size = Regex("viewBox=\"0 0 (\\d+) ").find(svg)!!.groupValues[1].toInt()
        val scale = 4
        val px = IntArray(size * size * scale * scale) { 0xFFFFFF }
        Regex("M(\\d+) (\\d+)h(\\d+)").findAll(svg).forEach { m ->
            val (x, y, w) = m.destructured
            for (dx in 0 until w.toInt()) for (sy in 0 until scale) for (sx in 0 until scale) {
                px[(y.toInt() * scale + sy) * size * scale + (x.toInt() + dx) * scale + sx] = 0
            }
        }
        val source = com.google.zxing.RGBLuminanceSource(size * scale, size * scale, px)
        val bitmap = com.google.zxing.BinaryBitmap(com.google.zxing.common.HybridBinarizer(source))
        assertEquals(link, com.google.zxing.qrcode.QRCodeReader().decode(bitmap).text)
    }
}
