package com.glancein.kiosk.domain.security

import com.glancein.kiosk.domain.model.MonotonicClock
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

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
    private val random = SecureRandom()
    private var failedAttempts = 0
    private var lockoutUntilMs = 0L

    fun hash(pin: String): String {
        val salt = ByteArray(SALT_BYTES)
        random.nextBytes(salt)
        val digest = pbkdf2(pin, salt)
        return "${salt.toHex()}:${digest.toHex()}"
    }

    fun verify(
        pin: String,
        storedHash: String,
    ): PinVerifyResult {
        val now = clock.nowMs()
        if (now < lockoutUntilMs) {
            return PinVerifyResult.LockedOut(retryAfterMs = lockoutUntilMs - now)
        }

        val parts = storedHash.split(':')
        if (parts.size != 2) {
            return recordFailure(now)
        }
        val salt = parts[0].fromHex()
        val expected = parts[1].fromHex()
        val actual = pbkdf2(pin, salt)

        return if (MessageDigest.isEqual(expected, actual)) {
            failedAttempts = 0
            lockoutUntilMs = 0L
            PinVerifyResult.Success
        } else {
            recordFailure(now)
        }
    }

    private fun recordFailure(now: Long): PinVerifyResult {
        failedAttempts += 1
        val remaining = (maxAttempts - failedAttempts).coerceAtLeast(0)
        return if (remaining == 0) {
            lockoutUntilMs = now + lockoutMs
            PinVerifyResult.LockedOut(retryAfterMs = lockoutMs)
        } else {
            PinVerifyResult.Invalid(remainingAttempts = remaining)
        }
    }

    private fun pbkdf2(
        pin: String,
        salt: ByteArray,
    ): ByteArray {
        val spec = PBEKeySpec(pin.toCharArray(), salt, ITERATIONS, KEY_BITS)
        return try {
            SecretKeyFactory.getInstance(ALGORITHM).generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }

    private fun String.fromHex(): ByteArray =
        ByteArray(length / 2) { i -> substring(i * 2, i * 2 + 2).toInt(16).toByte() }

    private companion object {
        const val ALGORITHM = "PBKDF2WithHmacSHA256"
        const val ITERATIONS = 100_000
        const val KEY_BITS = 256
        const val SALT_BYTES = 16
    }
}

object FloatArrayCodec {
    fun toByteArray(floats: FloatArray): ByteArray {
        val buffer = ByteBuffer.allocate(floats.size * Float.SIZE_BYTES).order(ByteOrder.LITTLE_ENDIAN)
        for (value in floats) {
            buffer.putFloat(value)
        }
        return buffer.array()
    }

    fun toFloatArray(bytes: ByteArray): FloatArray {
        require(bytes.size % Float.SIZE_BYTES == 0) { "Invalid byte array length: ${bytes.size}" }
        val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        return FloatArray(bytes.size / Float.SIZE_BYTES) { buffer.float }
    }
}
