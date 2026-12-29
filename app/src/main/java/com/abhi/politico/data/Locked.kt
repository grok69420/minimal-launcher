package com.abhi.politico.data

import kotlinx.serialization.Serializable
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.PublicKey
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import java.util.zip.GZIPInputStream
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** The file did not come from abhi's laptop, or was changed on the way. */
class BadSignature : SecurityException("signature")
/** The file is genuine but this code does not open it. */
class WrongCode : SecurityException("code")
class BadFile(why: String) : IOException(why)

/** The locked daily file: signature first, then the edition number, and only then the lock. */
object Locked {
    private const val MAX_OPEN = 40 * 1024 * 1024

    @Serializable private data class Envelope(val v: Int, val rev: Long, val made: String, val nonce: String, val data: String, val sig: String)
    class Checked internal constructor(val rev: Long, val made: String, internal val head: ByteArray, internal val nonce: ByteArray, internal val data: ByteArray)

    fun publicKey(base64: String): PublicKey =
        KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(Base64.getDecoder().decode(base64)))

    /** Checks who made the file. Throws [BadSignature] or [BadFile]. */
    fun check(blob: ByteArray, key: PublicKey): Checked {
        val e = try { Edition.json.decodeFromString(Envelope.serializer(), blob.decodeToString()) }
            catch (x: IllegalArgumentException) { throw BadFile("not a locked file") }
        val nonce: ByteArray; val data: ByteArray; val sig: ByteArray
        try {
            nonce = Base64.getDecoder().decode(e.nonce); data = Base64.getDecoder().decode(e.data); sig = Base64.getDecoder().decode(e.sig)
        } catch (x: IllegalArgumentException) { throw BadFile("broken base64") }
        val head = "${e.v}|${e.rev}|${e.made}".encodeToByteArray()
        val good = try {
            Signature.getInstance("SHA256withECDSA").run { initVerify(key); update(head); update(nonce); update(data); verify(sig) }
        } catch (x: GeneralSecurityException) { false }
        if (!good) throw BadSignature()
        if (e.v != 1) throw BadFile("format ${e.v} needs a newer app")
        if (nonce.size != 12) throw BadFile("nonce")
        return Checked(e.rev, e.made, head, nonce, data)
    }

    /** Unlocks a checked file. Throws [WrongCode] or [BadFile]. */
    fun open(c: Checked, key: SecretKey): Edition {
        val packed = try {
            Cipher.getInstance("AES/GCM/NoPadding").run {
                init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, c.nonce)); updateAAD(c.head); doFinal(c.data)
            }
        } catch (x: GeneralSecurityException) { throw WrongCode() }
        val ed = try { Edition.parse(gunzip(packed, MAX_OPEN).decodeToString()) }
            catch (x: IllegalArgumentException) { throw BadFile("content does not read") }
        if (ed.rev != c.rev) throw BadFile("edition number does not match")
        return ed
    }

    /** Refuses output larger than [max], so a small file cannot fill the memory. */
    fun gunzip(gz: ByteArray, max: Int): ByteArray = GZIPInputStream(gz.inputStream()).use { input ->
        val out = ByteArrayOutputStream(); val buf = ByteArray(16 * 1024)
        while (true) {
            val n = input.read(buf); if (n < 0) break
            if (out.size() + n > max) throw BadFile("too large")
            out.write(buf, 0, n)
        }
        out.toByteArray()
    }
}

/** The 25 characters abhi types once. */
object ReaderCode {
    const val LETTERS = "0123456789ABCDEFGHJKMNPQRSTVWXYZ" // no I, L, O or U
    const val LENGTH = 25

    fun clean(typed: String): String = typed.uppercase(java.util.Locale.ROOT)
        .filter { it in 'A'..'Z' || it in '0'..'9' }
        .map { when (it) { 'O' -> '0'; 'I', 'L' -> '1'; else -> it } }.joinToString("")

    /** The last character is made from the other 24, so a typing mistake shows at once. */
    fun typedRight(code: String): Boolean {
        if (code.length != LENGTH || code.any { it !in LETTERS }) return false
        val h = MessageDigest.getInstance("SHA-256").digest(code.take(24).encodeToByteArray())
        val n = ((h[0].toLong() and 255) shl 24) or ((h[1].toLong() and 255) shl 16) or ((h[2].toLong() and 255) shl 8) or (h[3].toLong() and 255)
        return LETTERS[(n % 32).toInt()] == code[24]
    }

    /** HKDF-SHA256 with one output block, which is exactly the 32 bytes needed. */
    fun key(code: String): SecretKeySpec {
        fun hmac(key: ByteArray, data: ByteArray) = Mac.getInstance("HmacSHA256").run { init(SecretKeySpec(key, "HmacSHA256")); doFinal(data) }
        val prk = hmac("daily-content-v1".encodeToByteArray(), code.encodeToByteArray())
        return SecretKeySpec(hmac(prk, "aes-256-gcm".encodeToByteArray() + 1.toByte()), "AES")
    }
}
