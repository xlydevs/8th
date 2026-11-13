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
 */
class RemoteAuth(
    private val store: RemoteAuthStore,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val random = SecureRandom()
    private val failures = HashMap<String, MutableList<Long>>()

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
        val token = ByteArray(24).also(random::nextBytes).joinToString("") { "%02x".format(it) }
        store.tokenHashes = (store.tokenHashes + sha256(token)).takeLast(MAX_TOKENS)
        return PairResult.Ok(token)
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

        fun sha256(s: String): String =
            MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }

        private fun constantTimeEquals(a: String, b: String): Boolean =
            MessageDigest.isEqual(a.toByteArray(), b.toByteArray())
    }
}
