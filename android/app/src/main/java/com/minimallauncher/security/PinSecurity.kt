package com.minimallauncher.security

import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * PIN hashing and wrong-guess lockout, kept free of Android types so it can
 * be unit tested on the JVM.
 *
 * Stored format: "pbkdf2$<iterations>$<salt hex>$<hash hex>".
 * PINs saved by older builds are a bare SHA-256 hex string; they still
 * verify, and callers should re-save them with [hash] after a match.
 */
object PinSecurity {
    // PBKDF2-HMAC-SHA1 exists on every Android version this app supports
    // (minSdk 21); the SHA-256 variant needs API 26.
    private const val ALGORITHM = "PBKDF2WithHmacSHA1"
    const val ITERATIONS = 120_000
    private const val SALT_BYTES = 16
    private const val KEY_BITS = 256

    const val FREE_ATTEMPTS = 5
    const val BASE_LOCK_MS = 30_000L
    const val MAX_LOCK_MS = 15 * 60_000L

    /** Where the wrong-PIN lock and the forgotten-PIN wait are saved. */
    const val LOCK_KEY = "pinLock"
    const val RESET_KEY = "pinReset"

    /** A forgotten PIN can be removed this long after asking. */
    const val RESET_WAIT_MS = 24 * 60 * 60_000L

    private val random = SecureRandom()

    fun hash(pin: String, iterations: Int = ITERATIONS): String {
        val salt = ByteArray(SALT_BYTES).also { random.nextBytes(it) }
        return "pbkdf2$$iterations$${hex(salt)}$${hex(derive(pin, salt, iterations))}"
    }

    fun verify(pin: String, stored: String?): Boolean {
        if (stored.isNullOrEmpty()) return false
        val parts = stored.split('$')
        if (parts.size == 4 && parts[0] == "pbkdf2") {
            val iterations = parts[1].toIntOrNull()?.takeIf { it > 0 } ?: return false
            val salt = unhex(parts[2]) ?: return false
            val expected = unhex(parts[3]) ?: return false
            return MessageDigest.isEqual(expected, derive(pin, salt, iterations))
        }
        return MessageDigest.isEqual(stored.toByteArray(), legacySha256(pin).toByteArray())
    }

    fun isLegacy(stored: String?): Boolean =
        !stored.isNullOrEmpty() && !stored.startsWith("pbkdf2$")

    /** How long to lock after [failures] wrong guesses in a row (0 = no lock). */
    fun lockDurationMs(failures: Int): Long {
        if (failures < FREE_ATTEMPTS) return 0
        val doublings = (failures - FREE_ATTEMPTS).coerceAtMost(10)
        return (BASE_LOCK_MS shl doublings).coerceAtMost(MAX_LOCK_MS)
    }

    /**
     * A running lockout. Timed with the uptime clock, which the user cannot
     * change, while the phone has not rebooted; after a reboot the uptime
     * clock restarts, so it falls back to wall-clock time.
     */
    data class Lock(val lockMs: Long, val wallStart: Long, val elapsedStart: Long, val bootCount: Int?)

    fun remainingLockMs(lock: Lock?, nowWall: Long, nowElapsed: Long, bootCount: Int?): Long {
        if (lock == null || lock.lockMs <= 0) return 0
        val sameBoot = bootCount != null && bootCount == lock.bootCount &&
            nowElapsed >= lock.elapsedStart
        val remaining = if (sameBoot) {
            lock.lockMs - (nowElapsed - lock.elapsedStart)
        } else {
            lock.wallStart + lock.lockMs - nowWall
        }
        return remaining.coerceIn(0L, lock.lockMs)
    }

    fun encodeLock(lock: Lock): String =
        "${lock.lockMs}|${lock.wallStart}|${lock.elapsedStart}|${lock.bootCount ?: -1}"

    fun decodeLock(s: String?): Lock? {
        val p = s?.split('|') ?: return null
        if (p.size != 4) return null
        return Lock(
            p[0].toLongOrNull() ?: return null,
            p[1].toLongOrNull() ?: return null,
            p[2].toLongOrNull() ?: return null,
            p[3].toIntOrNull()?.takeIf { it >= 0 },
        )
    }

    private fun derive(pin: String, salt: ByteArray, iterations: Int): ByteArray {
        val spec = PBEKeySpec(pin.toCharArray(), salt, iterations, KEY_BITS)
        try {
            return SecretKeyFactory.getInstance(ALGORITHM).generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    internal fun legacySha256(input: String): String =
        hex(MessageDigest.getInstance("SHA-256").digest(input.toByteArray()))

    private fun hex(bytes: ByteArray) = bytes.joinToString("") { "%02x".format(it) }

    private fun unhex(s: String): ByteArray? {
        if (s.isEmpty() || s.length % 2 != 0) return null
        return try {
            ByteArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
        } catch (e: NumberFormatException) {
            null
        }
    }
}
