package com.player1.app.security

import android.content.SharedPreferences

/** Result of a PIN or security-answer attempt. */
sealed class VaultAttempt {
    object Success : VaultAttempt()
    object Wrong : VaultAttempt()
    class Locked(val remainingMs: Long) : VaultAttempt()
}

/**
 * Vault PIN and security answer storage on top of the `vault_prefs` preferences.
 * Values are salted hashes; legacy plaintext values are rewritten as hashes after their first successful check.
 * PIN and answer attempts share one lockout counter, so the recovery question cannot be used to bypass the limit.
 */
class VaultCredentials(
    private val prefs: SharedPreferences,
    private val clock: () -> Long = System::currentTimeMillis
) {
    companion object {
        const val KEY_PIN = "vault_pin"
        const val KEY_ANSWER = "vault_security_answer"
        private const val KEY_FAILURES = "vault_failures"
        private const val KEY_LOCKED_UNTIL = "vault_locked_until"
    }

    fun hasPin(): Boolean = prefs.getString(KEY_PIN, null) != null

    @Synchronized
    fun setCredentials(pin: String, answer: String) {
        prefs.edit()
            .putString(KEY_PIN, SecretHasher.hash(pin))
            .putString(KEY_ANSWER, SecretHasher.hash(SecretHasher.normalizeAnswer(answer)))
            .putInt(KEY_FAILURES, 0)
            .putLong(KEY_LOCKED_UNTIL, 0L)
            .apply()
    }

    @Synchronized
    fun remainingLockoutMs(): Long = LockoutPolicy.remainingMs(loadState(), clock())

    @Synchronized
    fun checkPin(pin: String): VaultAttempt = check(KEY_PIN, pin)

    @Synchronized
    fun checkAnswer(answer: String): VaultAttempt = check(KEY_ANSWER, SecretHasher.normalizeAnswer(answer))

    private fun check(key: String, candidate: String): VaultAttempt {
        val now = clock()
        val state = loadState()
        val remaining = LockoutPolicy.remainingMs(state, now)
        if (remaining > 0L) return VaultAttempt.Locked(remaining)

        val result = SecretHasher.check(prefs.getString(key, null), candidate)
        if (result.matches) {
            val editor = prefs.edit().putInt(KEY_FAILURES, 0).putLong(KEY_LOCKED_UNTIL, 0L)
            result.upgradedHash?.let { editor.putString(key, it) }
            editor.apply()
            return VaultAttempt.Success
        }
        val failed = LockoutPolicy.onFailure(state, now)
        prefs.edit().putInt(KEY_FAILURES, failed.failures).putLong(KEY_LOCKED_UNTIL, failed.lockedUntilMs).apply()
        return VaultAttempt.Wrong
    }

    private fun loadState() = LockoutState(prefs.getInt(KEY_FAILURES, 0), prefs.getLong(KEY_LOCKED_UNTIL, 0L))
}
