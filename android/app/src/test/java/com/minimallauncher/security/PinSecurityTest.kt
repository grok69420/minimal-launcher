package com.minimallauncher.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PinSecurityTest {
    // Few iterations keep the test fast; the format is the same.
    private fun quickHash(pin: String) = PinSecurity.hash(pin, iterations = 1000)

    @Test
    fun rightPinVerifiesAndWrongPinDoesNot() {
        val stored = quickHash("1234")
        assertTrue(PinSecurity.verify("1234", stored))
        assertFalse(PinSecurity.verify("1235", stored))
        assertFalse(PinSecurity.verify("1234", null))
        assertFalse(PinSecurity.verify("1234", ""))
    }

    @Test
    fun samePinGetsADifferentSaltEachTime() {
        assertNotEquals(quickHash("1234"), quickHash("1234"))
        assertTrue(quickHash("1234").startsWith("pbkdf2\$1000\$"))
    }

    @Test
    fun pinsSavedByOlderBuildsStillWorkAndAreFlaggedForUpgrade() {
        val legacy = PinSecurity.legacySha256("4321")
        assertTrue(PinSecurity.verify("4321", legacy))
        assertFalse(PinSecurity.verify("0000", legacy))
        assertTrue(PinSecurity.isLegacy(legacy))
        assertFalse(PinSecurity.isLegacy(quickHash("4321")))
    }

    @Test
    fun corruptStoredValuesNeverMatch() {
        assertFalse(PinSecurity.verify("1234", "pbkdf2\$abc\$00\$00"))
        assertFalse(PinSecurity.verify("1234", "pbkdf2\$1000\$zz\$00"))
        assertFalse(PinSecurity.verify("1234", "pbkdf2\$1000\$\$"))
    }

    @Test
    fun lockoutStartsAfterFiveMissesAndDoublesUpToFifteenMinutes() {
        assertEquals(0L, PinSecurity.lockDurationMs(4))
        assertEquals(30_000L, PinSecurity.lockDurationMs(5))
        assertEquals(60_000L, PinSecurity.lockDurationMs(6))
        assertEquals(15 * 60_000L, PinSecurity.lockDurationMs(50))
    }
}
