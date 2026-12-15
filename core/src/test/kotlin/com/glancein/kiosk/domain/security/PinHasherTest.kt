package com.glancein.kiosk.domain.security

import com.glancein.kiosk.domain.model.MonotonicClock
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class PinHasherTest {
    @Test
    fun saltedHashProducesUniqueDigestsAndVerifies() {
        var now = 0L
        val hasher = PinHasher(MonotonicClock { now })
        val h1 = hasher.hash("123456")
        val h2 = hasher.hash("123456")
        assertNotEquals(h1, h2)
        assertEquals(PinVerifyResult.Success, hasher.verify("123456", h1))
        assertEquals(PinVerifyResult.Success, hasher.verify("123456", h2))
        assertTrue(hasher.verify("123457", h1) is PinVerifyResult.Invalid)
        now += 1L
    }

    @Test
    fun fiveWrongAttemptsTrigger60SecondLockoutAndSuccessResetsCounter() {
        var now = 1_000L
        val hasher = PinHasher(MonotonicClock { now }, maxAttempts = 5, lockoutMs = 60_000L)
        val stored = hasher.hash("998877")

        repeat(4) { idx ->
            val res = hasher.verify("000000", stored)
            assertEquals(PinVerifyResult.Invalid(4 - idx), res)
        }
        val fifth = hasher.verify("000000", stored)
        assertTrue(fifth is PinVerifyResult.LockedOut)

        now += 30_000L
        assertTrue(hasher.verify("998877", stored) is PinVerifyResult.LockedOut)

        now += 31_000L
        assertEquals(PinVerifyResult.Success, hasher.verify("998877", stored))
    }
}
