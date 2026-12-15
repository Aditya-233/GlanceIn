package com.glancein.kiosk.domain.security

import com.glancein.kiosk.domain.model.MonotonicClock

sealed interface PinVerifyResult {
    data object Success : PinVerifyResult

    data class Invalid(
        val remainingAttempts: Int,
    ) : PinVerifyResult

    data class LockedOut(
        val retryAfterMs: Long,
    ) : PinVerifyResult
}

class PinHasher(
    private val clock: MonotonicClock,
    private val maxAttempts: Int = 5,
    private val lockoutMs: Long = 60_000L,
) {
    fun hash(pin: String): String {
        TODO("Red phase stub for PinHasher.hash: len=${pin.length}")
    }

    fun verify(
        pin: String,
        storedHash: String,
    ): PinVerifyResult {
        TODO("Red phase stub for PinHasher.verify: ${clock.nowMs()}, $maxAttempts, $lockoutMs, ${pin.length}, ${storedHash.length}")
    }
}
