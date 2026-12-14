package com.xly.u_8th.remote

import java.security.MessageDigest
import java.security.SecureRandom

/** Persistencia del emparejamiento (SharedPreferences en la app, memoria en tests). */
interface RemoteAuthStore {
    var pin: String?
    /** Hashes SHA-256 de los tokens emitidos, el más reciente al final. */
    var tokenHashes: List<String>
}

/**
 * Emparejamiento por PIN: el navegador envía el PIN que muestra el móvil y
 * recibe un token aleatorio (cookie). Solo se guarda el hash del token. Los
 * intentos fallidos se limitan por IP para que el PIN de 6 cifras no se
 * pueda adivinar a fuerza bruta desde la red local.
 *
 * También por QR: la web pide un código de un solo uso ([startQr]), lo
 * enseña como QR, el móvil lo escanea y lo aprueba ([approveQr]) y el mismo
 * navegador recoge su token esperando en [awaitQr].
 */
@Suppress("PLATFORM_CLASS_MAPPED_TO_KOTLIN")
class RemoteAuth(
    private val store: RemoteAuthStore,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val random = SecureRandom()
    private val failures = HashMap<String, MutableList<Long>>()

    private class QrRequest(val created: Long, val remote: String, val agent: String) {
        var token: String? = null
    }

    /** Códigos QR vivos, el más antiguo primero. */
    private val qr = LinkedHashMap<String, QrRequest>()

    val pin: String
        @Synchronized get() = store.pin ?: newPin().also { store.pin = it }

    sealed class PairResult {
        data class Ok(val token: String) : PairResult()
        data object WrongPin : PairResult()
        data class Locked(val retryAfterSec: Long) : PairResult()
    }

    @Synchronized
    fun pair(candidate: String, remote: String): PairResult {
        val now = clock()
        val recent = failures.getOrPut(remote) { mutableListOf() }
        recent.removeAll { now - it > LOCK_WINDOW_MS }
        if (recent.size >= MAX_FAILURES) {
            return PairResult.Locked(((recent.first() + LOCK_WINDOW_MS - now) / 1000).coerceAtLeast(1))
        }
        if (!constantTimeEquals(candidate.trim(), pin)) {
            recent.add(now)
            return PairResult.WrongPin
        }
        recent.clear()
        return PairResult.Ok(issueToken())
    }

    private fun issueToken(): String {
        val token = randomHex(24)
        store.tokenHashes = (store.tokenHashes + sha256(token)).takeLast(MAX_TOKENS)
        return token
    }

    private fun randomHex(bytes: Int) = ByteArray(bytes).also(random::nextBytes).joinToString("") { "%02x".format(it) }

    // ---- Emparejamiento por QR ----

    /** Quién pidió el código (para que el móvil pregunte con datos). */
    data class QrInfo(val remote: String, val agent: String)

    sealed class QrPoll {
        data object Pending : QrPoll()
        data object Expired : QrPoll()
        data class Ok(val token: String) : QrPoll()
    }

    /** Nuevo código para el navegador [remote]. Hay un tope: los más viejos caen. */
    @Synchronized
    fun startQr(remote: String, agent: String): String {
        purgeQr()
        while (qr.size >= MAX_QR) qr.remove(qr.keys.first())
        val code = randomHex(16)
        qr[code] = QrRequest(clock(), remote, agent.take(200))
        return code
    }

    @Synchronized
    fun qrInfo(code: String): QrInfo? {
        purgeQr()
        return qr[code]?.let { QrInfo(it.remote, it.agent) }
    }

    /** El móvil acepta el código: el navegador que espera recibe su token. */
    @Synchronized
    fun approveQr(code: String): Boolean {
        purgeQr()
        val r = qr[code] ?: return false
        if (r.token == null) r.token = issueToken()
        (this as Object).notifyAll()
        return true
    }

    /**
     * Espera hasta [timeoutMs] a que el móvil apruebe [code]. Solo el
     * navegador que pidió el código ([remote]) puede recoger el token, una vez.
     */
    @Synchronized
    fun awaitQr(code: String, remote: String, timeoutMs: Long): QrPoll {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (true) {
            purgeQr()
            val r = qr[code]
            if (r == null || r.remote != remote) return QrPoll.Expired
            r.token?.let {
                qr.remove(code)
                return QrPoll.Ok(it)
            }
            val left = deadline - System.currentTimeMillis()
            if (left <= 0) return QrPoll.Pending
            (this as Object).wait(left)
        }
    }

    private fun purgeQr() {
        val now = clock()
        qr.values.removeAll { now - it.created > QR_TTL_MS }
    }

    @Synchronized
    fun isAuthorized(token: String?): Boolean {
        if (token.isNullOrEmpty() || token.length > 128) return false
        val hash = sha256(token)
        return store.tokenHashes.any { constantTimeEquals(it, hash) }
    }

    /** Olvida todos los navegadores emparejados y genera otro PIN. */
    @Synchronized
    fun revokeAll() {
        store.tokenHashes = emptyList()
        store.pin = newPin()
    }

    val pairedCount: Int @Synchronized get() = store.tokenHashes.size

    private fun newPin(): String = (random.nextInt(900_000) + 100_000).toString()

    companion object {
        const val MAX_FAILURES = 5
        const val LOCK_WINDOW_MS = 5 * 60_000L
        const val MAX_TOKENS = 12
        const val MAX_QR = 16
        const val QR_TTL_MS = 2 * 60_000L

        fun sha256(s: String): String =
            MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }

        private fun constantTimeEquals(a: String, b: String): Boolean =
            MessageDigest.isEqual(a.toByteArray(), b.toByteArray())
    }
}
