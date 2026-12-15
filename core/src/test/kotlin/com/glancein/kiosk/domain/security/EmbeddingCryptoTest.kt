package com.glancein.kiosk.domain.security

import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Test

class EmbeddingCryptoTest {
    @Test
    fun roundTrip768ByteFloatArrayCodec() {
        val original = FloatArray(192) { i -> (i - 96) / 100f }
        val bytes = FloatArrayCodec.toByteArray(original)
        assertEquals(768, bytes.size)
        val decoded = FloatArrayCodec.toFloatArray(bytes)
        assertArrayEquals(original, decoded, 1e-6f)
    }

    private fun assertEquals(expected: Int, actual: Int) {
        org.junit.jupiter.api.Assertions.assertEquals(expected, actual)
    }
}
