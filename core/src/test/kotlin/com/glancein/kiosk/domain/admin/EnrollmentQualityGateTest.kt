package com.glancein.kiosk.domain.admin

import com.glancein.kiosk.domain.model.Employee
import com.glancein.kiosk.domain.model.FrameObservation
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class EnrollmentQualityGateTest {
    private fun vec(idx: Int = 0) = FloatArray(192) { if (it == idx) 1f else 0f }

    private fun obs(
        yaw: Float = 0f,
        pitch: Float = 0f,
        roll: Float = 0f,
        width: Int = 220,
        centerOffset: Float = 0f,
        blur: Float = 0.9f,
        luma: Float = 0.5f,
        eye: Float = 0.9f,
        nowMs: Long = 100L,
        emb: FloatArray = vec(0),
    ) = FrameObservation(
        trackingId = 1,
        boundingBoxWidthPx = width,
        faceCenterOffsetRatio = centerOffset,
        eulerX = pitch,
        eulerY = yaw,
        eulerZ = roll,
        leftEyeOpenProb = eye,
        rightEyeOpenProb = eye,
        blurScore = blur,
        lumaScore = luma,
        embedding = emb,
        nowMs = nowMs,
    )

    @Test
    fun rejectsBadQualityFrames() {
        val gate = EnrollmentQualityGate()
        assertEquals(EnrollmentStepResult.Rejected(QualityRejection.NO_FACE), gate.processFrame(0, null))
        assertEquals(EnrollmentStepResult.Rejected(QualityRejection.MULTIPLE_FACES), gate.processFrame(2, obs()))
        assertEquals(EnrollmentStepResult.Rejected(QualityRejection.TOO_SMALL), gate.processFrame(1, obs(width = 120)))
        assertEquals(
            EnrollmentStepResult.Rejected(QualityRejection.OFF_CENTER),
            gate.processFrame(1, obs(centerOffset = 0.5f)),
        )
        assertEquals(EnrollmentStepResult.Rejected(QualityRejection.BLURRY), gate.processFrame(1, obs(blur = 0.1f)))
        assertEquals(
            EnrollmentStepResult.Rejected(QualityRejection.TOO_DARK),
            gate.processFrame(1, obs(luma = 0.05f)),
        )
        assertEquals(
            EnrollmentStepResult.Rejected(QualityRejection.TOO_BRIGHT),
            gate.processFrame(1, obs(luma = 0.98f)),
        )
        assertEquals(
            EnrollmentStepResult.Rejected(QualityRejection.EYES_CLOSED),
            gate.processFrame(1, obs(eye = 0.1f)),
        )
        assertEquals(EnrollmentStepResult.Rejected(QualityRejection.TILTED), gate.processFrame(1, obs(roll = 20f)))
    }

    @Test
    fun completesFiveAnglesAndRejectsDuplicateEmployee() {
        val gate = EnrollmentQualityGate()
        val poses = listOf(
            0f to 0f,
            -18f to 0f,
            18f to 0f,
            0f to 15f,
            0f to -15f,
        )
        var last: EnrollmentStepResult? = null
        var t = 100L
        for ((yaw, pitch) in poses) {
            repeat(3) {
                t += 100L
                last = gate.processFrame(1, obs(yaw = yaw, pitch = pitch, nowMs = t))
            }
        }
        assertTrue(last is EnrollmentStepResult.Completed)
        assertEquals(5, (last as EnrollmentStepResult.Completed).embeddings.size)

        gate.reset()
        val existing = listOf(Employee("e1", "e1", "Existing", listOf(vec(0))))
        var dupResult: EnrollmentStepResult? = null
        t = 100L
        for ((yaw, pitch) in poses) {
            repeat(3) {
                t += 100L
                dupResult = gate.processFrame(1, obs(yaw = yaw, pitch = pitch, nowMs = t), existing)
            }
        }
        assertEquals(EnrollmentStepResult.Rejected(QualityRejection.DUPLICATE_EMPLOYEE), dupResult)
    }

    @Test
    fun rejectsWrongPoseTimeoutAndDifferentPerson() {
        val gate = EnrollmentQualityGate(angleTimeoutMs = 5_000L)
        assertEquals(
            EnrollmentStepResult.Rejected(QualityRejection.WRONG_POSE),
            gate.processFrame(1, obs(yaw = 25f, nowMs = 100L)),
        )
        assertEquals(
            EnrollmentStepResult.Rejected(QualityRejection.TIMEOUT),
            gate.processFrame(1, obs(yaw = 0f, nowMs = 6_000L)),
        )

        gate.reset()
        val poses = listOf(0f to 0f, -18f to 0f, 18f to 0f, 0f to 15f, 0f to -15f)
        var last: EnrollmentStepResult? = null
        var t = 100L
        poses.forEachIndexed { idx, (yaw, pitch) ->
            repeat(3) {
                t += 100L
                val emb = if (idx == 4) vec(99) else vec(0)
                last = gate.processFrame(1, obs(yaw = yaw, pitch = pitch, nowMs = t, emb = emb))
            }
        }
        assertEquals(EnrollmentStepResult.Rejected(QualityRejection.NOT_SAME_PERSON), last)
    }
}
