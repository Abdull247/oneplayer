package com.player1.app.security

import java.security.MessageDigest
import java.security.NoSuchAlgorithmException
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/** Outcome of checking a candidate against a stored secret. [upgradedHash] is set when the stored value was plaintext. */
class SecretCheck(val matches: Boolean, val upgradedHash: String? = null)

/**
 * Salted PBKDF2 hashing for the vault PIN and security answer.
 * Stored form: `p1$<algorithm>$<iterations>$<saltHex>$<hashHex>`. Anything else is treated as a legacy plaintext value.
 */
object SecretHasher {
    private const val PREFIX = "p1"
    private const val SEPARATOR = '$'
    private const val PREFERRED_ALGORITHM = "PBKDF2WithHmacSHA256"
    // PBKDF2WithHmacSHA256 only exists from API 26; minSdk 24 falls back to SHA1 (the algorithm is stored per hash).
    private const val FALLBACK_ALGORITHM = "PBKDF2WithHmacSHA1"
    const val DEFAULT_ITERATIONS = 60_000
    private const val SALT_BYTES = 16
    private const val KEY_BITS = 256

    private val random = SecureRandom()

    fun hash(secret: String, iterations: Int = DEFAULT_ITERATIONS, salt: ByteArray = newSalt()): String {
        val algorithm = availableAlgorithm()
        val derived = derive(secret, salt, iterations, algorithm)
        return listOf(PREFIX, algorithm, iterations.toString(), salt.toHex(), derived.toHex())
            .joinToString(SEPARATOR.toString())
    }

    fun isHashed(stored: String): Boolean = parse(stored) != null

    /** Checks [candidate] against a hashed or legacy plaintext [stored] value. A plaintext match returns a replacement hash. */
    fun check(stored: String?, candidate: String): SecretCheck {
        if (stored == null) return SecretCheck(false)
        val parsed = parse(stored)
        if (parsed == null) {
            val ok = constantTimeEquals(stored.toByteArray(Charsets.UTF_8), candidate.toByteArray(Charsets.UTF_8))
            return SecretCheck(ok, if (ok) hash(candidate) else null)
        }
        val derived = try {
            derive(candidate, parsed.salt, parsed.iterations, parsed.algorithm)
        } catch (_: Exception) {
            return SecretCheck(false)
        }
        return SecretCheck(constantTimeEquals(derived, parsed.hash))
    }

    /** Security answers are compared case- and whitespace-insensitively. */
    fun normalizeAnswer(answer: String): String = answer.trim().lowercase(java.util.Locale.ROOT)

    private class Parsed(val algorithm: String, val iterations: Int, val salt: ByteArray, val hash: ByteArray)

    private fun parse(stored: String): Parsed? {
        val parts = stored.split(SEPARATOR)
        if (parts.size != 5 || parts[0] != PREFIX) return null
        if (parts[1] != PREFERRED_ALGORITHM && parts[1] != FALLBACK_ALGORITHM) return null
        val iterations = parts[2].toIntOrNull()?.takeIf { it > 0 } ?: return null
        val salt = parts[3].fromHex() ?: return null
        val hash = parts[4].fromHex() ?: return null
        return Parsed(parts[1], iterations, salt, hash)
    }

    private fun availableAlgorithm(): String = try {
        SecretKeyFactory.getInstance(PREFERRED_ALGORITHM)
        PREFERRED_ALGORITHM
    } catch (_: NoSuchAlgorithmException) {
        FALLBACK_ALGORITHM
    }

    private fun derive(secret: String, salt: ByteArray, iterations: Int, algorithm: String): ByteArray {
        val spec = PBEKeySpec(secret.toCharArray(), salt, iterations, KEY_BITS)
        try {
            return SecretKeyFactory.getInstance(algorithm).generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    private fun newSalt(): ByteArray = ByteArray(SALT_BYTES).also { random.nextBytes(it) }

    private fun constantTimeEquals(a: ByteArray, b: ByteArray): Boolean = MessageDigest.isEqual(a, b)

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(java.util.Locale.ROOT, it) }

    private fun String.fromHex(): ByteArray? {
        if (isEmpty() || length % 2 != 0) return null
        val out = ByteArray(length / 2)
        for (i in out.indices) {
            val hi = Character.digit(this[i * 2], 16)
            val lo = Character.digit(this[i * 2 + 1], 16)
            if (hi < 0 || lo < 0) return null
            out[i] = ((hi shl 4) or lo).toByte()
        }
        return out
    }
}
