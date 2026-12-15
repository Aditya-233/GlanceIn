package com.glancein.kiosk.domain.model

import com.glancein.kiosk.domain.ml.BlinkPoseLivenessChecker
import com.glancein.kiosk.domain.ml.FaceMatcher
import com.glancein.kiosk.domain.ml.LivenessStatus
import com.glancein.kiosk.domain.security.FloatArrayCodec
import com.glancein.kiosk.domain.security.PinHasher
import com.glancein.kiosk.domain.security.PinVerifyResult
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class EdgeCasesCoverageTest {
    @Test
    fun frameObservationEqualityAndHashCode() {
        val emb = floatArrayOf(1f, 0f)
        val a = FrameObservation(1, 200, embedding = emb, nowMs = 10L, wallMs = 20L)
        val b = FrameObservation(1, 200, embedding = emb.copyOf(), nowMs = 10L, wallMs = 20L)
        val c = FrameObservation(2, 180, embedding = null, nowMs = 11L, wallMs = 21L)
        assertEquals(a, a)
        assertEquals(a, b)
        assertEquals(a.hashCode(), b.hashCode())
        assertNotEquals(a, c)
        assertFalse(a.equals("other"))
        assertTrue(c.hashCode() != 0)
    }

    @Test
    fun matcherAndLivenessAndPinEdgeCases() {
        val matcher = FaceMatcher(hitsRequired = 2, hitWindow = 2)
        assertEquals(0f, matcher.cosineSimilarity(floatArrayOf(), floatArrayOf(1f)))
        assertEquals(0f, matcher.cosineSimilarity(floatArrayOf(Float.NaN), floatArrayOf(1f)))
        matcher.resetVotes()

        val liveness = BlinkPoseLivenessChecker()
        assertEquals(LivenessStatus.Pending, liveness.evaluate(FrameObservation(1, 220, leftEyeOpenProb = -1f)))
        liveness.reset()

        val hasher = PinHasher(MonotonicClock { 1_000L })
        assertTrue(hasher.verify("1234", "malformed") is PinVerifyResult.Invalid)
        assertEquals(0, FloatArrayCodec.toFloatArray(byteArrayOf()).size)
    }
}
