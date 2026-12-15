package com.glancein.kiosk.domain.security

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
        TODO("Red phase stub for FloatArrayCodec.toByteArray: ${floats.size}")
    }

    fun toFloatArray(bytes: ByteArray): FloatArray {
        TODO("Red phase stub for FloatArrayCodec.toFloatArray: ${bytes.size}")
    }
}
