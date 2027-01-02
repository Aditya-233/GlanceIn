package com.glancein.kiosk.domain.security

import java.nio.ByteBuffer
import java.nio.ByteOrder

interface EmbeddingCipher {
    fun encrypt(
        plain: ByteArray,
        aad: ByteArray,
    ): ByteArray

    fun decrypt(
        cipher: ByteArray,
        aad: ByteArray,
    ): ByteArray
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
