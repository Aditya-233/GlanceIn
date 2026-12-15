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

        val guard = com.glancein.kiosk.domain.kiosk.ThermalGuard()
        assertEquals(
            com.glancein.kiosk.domain.kiosk.AnalysisProfile.PAUSED,
            guard.evaluate(com.glancein.kiosk.domain.kiosk.ThermalReading(26, null, 46.5f, 0L)),
        )
        assertEquals(
            com.glancein.kiosk.domain.kiosk.AnalysisProfile.MINIMAL,
            guard.evaluate(com.glancein.kiosk.domain.kiosk.ThermalReading(26, null, 43.5f, 100L)),
        )
        assertEquals(
            com.glancein.kiosk.domain.kiosk.AnalysisProfile.REDUCED,
            guard.evaluate(com.glancein.kiosk.domain.kiosk.ThermalReading(26, null, 40.5f, 200L)),
        )

        val sm = com.glancein.kiosk.domain.kiosk.KioskStateMachine()
        val locked = com.glancein.kiosk.domain.kiosk.KioskState.Locked("e1", "Rahul", 0.9f, 100L, 10_100L)
        assertTrue(
            sm.reduce(
                locked,
                com.glancein.kiosk.domain.kiosk.KioskEvent.FrameObserved(1, MatchResult.Pending(1, 2), 200L, 200L),
            ).state is com.glancein.kiosk.domain.kiosk.KioskState.Locked,
        )
        assertEquals(
            com.glancein.kiosk.domain.kiosk.KioskState.Idle,
            sm.reduce(
                locked,
                com.glancein.kiosk.domain.kiosk.KioskEvent.FrameObserved(1, MatchResult.NoMatch, 300L, 300L),
            ).state,
        )

        // ThermalGuard API 26 step-up from PAUSED -> MINIMAL -> REDUCED -> NORMAL
        assertEquals(
            com.glancein.kiosk.domain.kiosk.AnalysisProfile.MINIMAL,
            guard.evaluate(com.glancein.kiosk.domain.kiosk.ThermalReading(26, null, 43.9f, 300L)),
        )
        assertEquals(
            com.glancein.kiosk.domain.kiosk.AnalysisProfile.REDUCED,
            guard.evaluate(com.glancein.kiosk.domain.kiosk.ThermalReading(26, null, 40.5f, 400L)),
        )
        assertEquals(
            com.glancein.kiosk.domain.kiosk.AnalysisProfile.NORMAL,
            guard.evaluate(com.glancein.kiosk.domain.kiosk.ThermalReading(26, null, 37.9f, 500L)),
        )

        // FaceMatcher empty employee embeddings + CooldownNotice Tick
        assertEquals(
            MatchResult.NoMatch,
            matcher.evaluate(5, floatArrayOf(1f, 0f), listOf(Employee("e1", "e1", "Empty", emptyList()))),
        )
        val cooldown = com.glancein.kiosk.domain.kiosk.KioskState.CooldownNotice("e1", "Rahul", 5_000L)
        assertTrue(
            sm.reduce(cooldown, com.glancein.kiosk.domain.kiosk.KioskEvent.Tick(100L, 100L)).state
                is com.glancein.kiosk.domain.kiosk.KioskState.CooldownNotice,
        )
        assertEquals(
            com.glancein.kiosk.domain.kiosk.KioskState.Idle,
            sm.reduce(
                cooldown,
                com.glancein.kiosk.domain.kiosk.KioskEvent.FrameObserved(1, null, 200L, 200L),
            ).state,
        )

        val wd = com.glancein.kiosk.domain.kiosk.CameraWatchdog(baseStallMs = 100L, maxRebindAttempts = 0)
        wd.onFrame(0L, expectedIntervalMs = 100L)
        assertEquals(
            com.glancein.kiosk.domain.kiosk.WatchdogAction.None,
            wd.onTick(500L, isLocked = true),
        )
        assertEquals(
            com.glancein.kiosk.domain.kiosk.WatchdogAction.RestartProcess,
            wd.onTick(600L, isLocked = false),
        )
    }
}
