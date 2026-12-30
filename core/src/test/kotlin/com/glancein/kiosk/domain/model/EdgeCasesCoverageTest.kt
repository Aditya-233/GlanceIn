package com.glancein.kiosk.domain.model

import com.glancein.kiosk.domain.kiosk.KioskEvent
import com.glancein.kiosk.domain.kiosk.KioskState
import com.glancein.kiosk.domain.kiosk.KioskStateMachine
import com.glancein.kiosk.domain.ml.FaceMatcher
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
    fun matcherAndPinAndCodecEdgeCases() {
        val matcher = FaceMatcher(hitsRequired = 2, hitWindow = 2)
        assertEquals(0f, matcher.cosineSimilarity(floatArrayOf(), floatArrayOf(1f)))
        assertEquals(0f, matcher.cosineSimilarity(floatArrayOf(Float.NaN), floatArrayOf(1f)))
        matcher.resetVotes()
        assertEquals(
            MatchResult.NoMatch,
            matcher.evaluate(5, floatArrayOf(1f, 0f), listOf(Employee("e1", "e1", "Empty", emptyList()))),
        )

        val hasher = PinHasher(MonotonicClock { 1_000L })
        assertTrue(hasher.verify("1234", "malformed") is PinVerifyResult.Invalid)
        val floats = floatArrayOf(0.25f, -0.5f, 1.0f)
        val decoded = FloatArrayCodec.toFloatArray(FloatArrayCodec.toByteArray(floats))
        assertEquals(floats.toList(), decoded.toList())
        assertEquals(0, FloatArrayCodec.toFloatArray(byteArrayOf()).size)
    }

    @Test
    fun kioskLockedAndCooldownEdgeCases() {
        val sm = KioskStateMachine()
        val locked = KioskState.Locked("e1", "Rahul", 0.9f, 100L, 10_100L)
        assertTrue(
            sm.reduce(locked, KioskEvent.FrameObserved(1, MatchResult.Pending(1, 2), 200L, 200L)).state
                is KioskState.Locked,
        )
        assertEquals(
            KioskState.Idle,
            sm.reduce(locked, KioskEvent.FrameObserved(1, MatchResult.NoMatch, 300L, 300L)).state,
        )

        val cooldown = KioskState.CooldownNotice("e1", "Rahul", 5_000L)
        assertTrue(
            sm.reduce(cooldown, KioskEvent.Tick(100L, 100L)).state is KioskState.CooldownNotice,
        )
        assertEquals(
            KioskState.Idle,
            sm.reduce(cooldown, KioskEvent.FrameObserved(1, null, 200L, 200L)).state,
        )
        assertTrue(
            sm.reduce(
                cooldown,
                KioskEvent.FrameObserved(1, MatchResult.Match("e1", "Rahul", 0.9f), 300L, 300L),
            ).state is KioskState.Locked,
        )
    }
}
