package com.player1.app.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SecretHasherTest {
    @Test
    fun hashVerifiesAndRejects() {
        val stored = SecretHasher.hash("1234")
        assertTrue(SecretHasher.isHashed(stored))
        assertTrue(SecretHasher.check(stored, "1234").matches)
        assertFalse(SecretHasher.check(stored, "1235").matches)
        assertNull(SecretHasher.check(stored, "1234").upgradedHash)
    }

    @Test
    fun hashesAreSalted() {
        assertNotEquals(SecretHasher.hash("1234"), SecretHasher.hash("1234"))
    }

    @Test
    fun hashDoesNotContainSecret() {
        assertFalse(SecretHasher.hash("987654").contains("987654"))
    }

    @Test
    fun usesAtLeastTenThousandIterations() {
        val iterations = SecretHasher.hash("1234").split('$')[2].toInt()
        assertTrue(iterations >= 10_000)
    }

    @Test
    fun plaintextMatchIsUpgradedToHash() {
        val result = SecretHasher.check("1234", "1234")
        assertTrue(result.matches)
        val upgraded = result.upgradedHash
        assertNotNull(upgraded)
        assertTrue(SecretHasher.isHashed(upgraded!!))
        assertTrue(SecretHasher.check(upgraded, "1234").matches)
    }

    @Test
    fun plaintextMismatchIsNotUpgraded() {
        val result = SecretHasher.check("1234", "0000")
        assertFalse(result.matches)
        assertNull(result.upgradedHash)
    }

    @Test
    fun missingStoredValueNeverMatches() {
        assertFalse(SecretHasher.check(null, "").matches)
    }

    @Test
    fun plaintextThatLooksLikeAHashIsStillPlaintext() {
        val lookalike = "p1\$not\$a\$real\$hash"
        assertFalse(SecretHasher.isHashed(lookalike))
        assertTrue(SecretHasher.check(lookalike, lookalike).matches)
    }

    @Test
    fun answerIsNormalised() {
        assertEquals("rex", SecretHasher.normalizeAnswer("  ReX \n"))
        val stored = SecretHasher.hash(SecretHasher.normalizeAnswer("  Rex "))
        assertTrue(SecretHasher.check(stored, SecretHasher.normalizeAnswer("REX")).matches)
    }
}
