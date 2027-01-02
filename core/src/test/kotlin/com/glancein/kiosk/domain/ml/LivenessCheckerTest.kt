package com.glancein.kiosk.domain.ml

import com.glancein.kiosk.domain.model.FrameObservation
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class LivenessCheckerTest {
    private fun frame(
        trackId: Int = 1,
        width: Int = 220,
        yaw: Float = 0f,
        roll: Float = 0f,
        leftEye: Float = 0.9f,
        rightEye: Float = 0.9f,
    ) = FrameObservation(
        trackingId = trackId,
        boundingBoxWidthPx = width,
        eulerY = yaw,
        eulerZ = roll,
        leftEyeOpenProb = leftEye,
        rightEyeOpenProb = rightEye,
    )

    @Test
    fun blinkSequencePassesLiveness() {
        val checker = BlinkPoseLivenessChecker()
        assertEquals(LivenessStatus.Pending, checker.evaluate(frame(leftEye = 0.9f, rightEye = 0.9f)))
        assertEquals(LivenessStatus.Pending, checker.evaluate(frame(leftEye = 0.15f, rightEye = 0.15f)))
        assertEquals(LivenessStatus.LivePassed, checker.evaluate(frame(leftEye = 0.85f, rightEye = 0.85f)))
    }

    @Test
    fun staticPhotoNeverPasses() {
        val checker = BlinkPoseLivenessChecker()
        repeat(20) {
            assertEquals(LivenessStatus.Pending, checker.evaluate(frame(leftEye = 0.9f, rightEye = 0.9f)))
        }
    }

    @Test
    fun rejectsExtremePoseOrTooSmallFace() {
        val checker = BlinkPoseLivenessChecker()
        assertTrue(checker.evaluate(frame(yaw = 22f)) is LivenessStatus.Rejected)
        assertTrue(checker.evaluate(frame(roll = 18f)) is LivenessStatus.Rejected)
        assertTrue(checker.evaluate(frame(width = 140)) is LivenessStatus.Rejected)
    }

    @Test
    fun trackingIdSwitchResetsBlinkState() {
        val checker = BlinkPoseLivenessChecker()
        checker.evaluate(frame(trackId = 1, leftEye = 0.15f, rightEye = 0.15f))
        assertEquals(LivenessStatus.Pending, checker.evaluate(frame(trackId = 2, leftEye = 0.9f, rightEye = 0.9f)))
    }

    @Test
    fun passiveLivenessPassesWithNaturalMicroMotionAndCachesTrack() {
        val checker = PassiveLivenessChecker(requiredFrames = 3)
        assertEquals(LivenessStatus.Pending, checker.evaluate(frame(yaw = 0.0f)))
        assertEquals(LivenessStatus.Pending, checker.evaluate(frame(yaw = 0.4f)))
        assertEquals(LivenessStatus.LivePassed, checker.evaluate(frame(yaw = 0.8f)))
        assertEquals(1f, checker.progress)
        // Remains LivePassed for subsequent frames of the same trackingId
        assertEquals(LivenessStatus.LivePassed, checker.evaluate(frame(yaw = 0.8f)))
    }

    @Test
    fun passiveLivenessRejectsFrozenPhotoAndResetsOnNewTrack() {
        val checker = PassiveLivenessChecker(requiredFrames = 3)
        repeat(6) {
            assertEquals(LivenessStatus.Pending, checker.evaluate(frame(trackId = 1, yaw = 0f)))
        }
        assertTrue(checker.evaluate(frame(trackId = 1, width = 100)) is LivenessStatus.Rejected)
        assertTrue(
            checker.evaluate(
                frame(trackId = 1).copy(faceCenterOffsetRatio = 0.5f),
            ) is LivenessStatus.Rejected,
        )
        assertTrue(checker.evaluate(frame(trackId = 1, yaw = 25f)) is LivenessStatus.Rejected)
        assertTrue(checker.evaluate(frame(trackId = 1, roll = 20f)) is LivenessStatus.Rejected)
        assertEquals(LivenessStatus.Pending, checker.evaluate(frame(trackId = 2, leftEye = 0.8f)))
        assertEquals(LivenessStatus.Pending, checker.evaluate(frame(trackId = 2, rightEye = 0.7f)))
        assertEquals(LivenessStatus.LivePassed, checker.evaluate(frame(trackId = 2, roll = 0.5f)))
        assertEquals(1f, checker.progress)
        assertEquals(LivenessStatus.Pending, checker.evaluate(frame(trackId = 3, yaw = 0f)))
        checker.reset()
        assertEquals(0f, checker.progress)
        val instantChecker = PassiveLivenessChecker(requiredFrames = 0)
        assertEquals(1f, instantChecker.progress)
    }
}
