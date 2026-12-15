package com.glancein.kiosk.domain.admin

import com.glancein.kiosk.domain.ml.FaceMatcher
import com.glancein.kiosk.domain.model.Employee
import com.glancein.kiosk.domain.model.FrameObservation
import kotlin.math.abs

enum class EnrollmentAngle {
    FRONT,
    LEFT,
    RIGHT,
    UP,
    DOWN,
}

enum class QualityRejection {
    NO_FACE,
    MULTIPLE_FACES,
    TOO_SMALL,
    OFF_CENTER,
    BLURRY,
    TOO_DARK,
    TOO_BRIGHT,
    EYES_CLOSED,
    TILTED,
    WRONG_POSE,
    NOT_SAME_PERSON,
    DUPLICATE_EMPLOYEE,
    TIMEOUT,
}

sealed interface EnrollmentStepResult {
    data class Rejected(
        val reason: QualityRejection,
    ) : EnrollmentStepResult

    data class Qualifying(
        val angle: EnrollmentAngle,
        val consecutiveHits: Int,
    ) : EnrollmentStepResult

    data class AngleCaptured(
        val angle: EnrollmentAngle,
        val nextAngle: EnrollmentAngle?,
    ) : EnrollmentStepResult

    data class Completed(
        val embeddings: List<FloatArray>,
    ) : EnrollmentStepResult
}

class EnrollmentQualityGate(
    private val angleTimeoutMs: Long = 15_000L,
    private val duplicateThreshold: Float = 0.78f,
    private val samePersonFloor: Float = 0.55f,
) {
    private val matcher = FaceMatcher(threshold = duplicateThreshold, hitsRequired = 1, hitWindow = 1)
    private val capturedEmbeddings = mutableListOf<FloatArray>()
    private var currentAngleIndex = 0
    private var consecutiveHits = 0
    private var angleStartMs: Long? = null

    fun processFrame(
        faceCount: Int,
        observation: FrameObservation?,
        existingEmployees: List<Employee> = emptyList(),
    ): EnrollmentStepResult {
        val precheckError = when {
            faceCount == 0 || observation == null -> {
                consecutiveHits = 0
                QualityRejection.NO_FACE
            }
            faceCount > 1 -> {
                consecutiveHits = 0
                QualityRejection.MULTIPLE_FACES
            }
            else -> null
        }
        return if (precheckError != null || observation == null) {
            EnrollmentStepResult.Rejected(precheckError ?: QualityRejection.NO_FACE)
        } else {
            processValidObservation(observation, existingEmployees)
        }
    }

    private fun processValidObservation(
        observation: FrameObservation,
        existingEmployees: List<Employee>,
    ): EnrollmentStepResult {
        val start = angleStartMs ?: observation.nowMs.also { angleStartMs = it }
        if (observation.nowMs - start >= angleTimeoutMs) {
            reset()
            return EnrollmentStepResult.Rejected(QualityRejection.TIMEOUT)
        }

        val angle = EnrollmentAngle.entries[currentAngleIndex]
        val qualityError = validateQuality(observation, angle)
        if (qualityError != null) {
            consecutiveHits = 0
            return EnrollmentStepResult.Rejected(qualityError)
        }

        consecutiveHits += 1
        val embedding = observation.embedding
        return when {
            consecutiveHits < REQUIRED_HITS -> EnrollmentStepResult.Qualifying(angle, consecutiveHits)
            embedding == null -> EnrollmentStepResult.Rejected(QualityRejection.BLURRY)
            else -> captureAngleAndAdvance(angle, embedding, existingEmployees)
        }
    }

    private fun captureAngleAndAdvance(
        angle: EnrollmentAngle,
        embedding: FloatArray,
        existingEmployees: List<Employee>,
    ): EnrollmentStepResult {
        capturedEmbeddings.add(matcher.l2Normalize(embedding))
        consecutiveHits = 0
        angleStartMs = null
        currentAngleIndex += 1

        return if (currentAngleIndex >= EnrollmentAngle.entries.size) {
            finalizeEnrollment(existingEmployees)
        } else {
            EnrollmentStepResult.AngleCaptured(angle, EnrollmentAngle.entries[currentAngleIndex])
        }
    }

    fun reset() {
        capturedEmbeddings.clear()
        currentAngleIndex = 0
        consecutiveHits = 0
        angleStartMs = null
    }

    private fun validateQuality(
        obs: FrameObservation,
        angle: EnrollmentAngle,
    ): QualityRejection? = when {
        obs.boundingBoxWidthPx < MIN_FACE_WIDTH_PX -> QualityRejection.TOO_SMALL
        abs(obs.faceCenterOffsetRatio) > MAX_CENTER_OFFSET -> QualityRejection.OFF_CENTER
        obs.blurScore < MIN_BLUR_SCORE -> QualityRejection.BLURRY
        obs.lumaScore < MIN_LUMA -> QualityRejection.TOO_DARK
        obs.lumaScore > MAX_LUMA -> QualityRejection.TOO_BRIGHT
        obs.leftEyeOpenProb < MIN_EYE_OPEN || obs.rightEyeOpenProb < MIN_EYE_OPEN -> QualityRejection.EYES_CLOSED
        abs(obs.eulerZ) > MAX_ROLL_DEG -> QualityRejection.TILTED
        !matchesPose(obs, angle) -> QualityRejection.WRONG_POSE
        else -> null
    }

    private fun matchesPose(
        obs: FrameObservation,
        angle: EnrollmentAngle,
    ): Boolean = when (angle) {
        EnrollmentAngle.FRONT -> abs(obs.eulerY) <= 10f && abs(obs.eulerX) <= 10f
        EnrollmentAngle.LEFT -> obs.eulerY <= -12f
        EnrollmentAngle.RIGHT -> obs.eulerY >= 12f
        EnrollmentAngle.UP -> obs.eulerX >= 10f
        EnrollmentAngle.DOWN -> obs.eulerX <= -10f
    }

    private fun finalizeEnrollment(existingEmployees: List<Employee>): EnrollmentStepResult {
        val result = capturedEmbeddings.toList()
        val first = result.first()
        val samePerson = result.all { matcher.cosineSimilarity(first, it) >= samePersonFloor }
        if (!samePerson) {
            reset()
            return EnrollmentStepResult.Rejected(QualityRejection.NOT_SAME_PERSON)
        }
        val duplicate = existingEmployees.any { emp ->
            emp.isActive && emp.embeddings.any { enrolled ->
                result.any { candidate -> matcher.cosineSimilarity(candidate, enrolled) >= duplicateThreshold }
            }
        }
        if (duplicate) {
            reset()
            return EnrollmentStepResult.Rejected(QualityRejection.DUPLICATE_EMPLOYEE)
        }
        reset()
        return EnrollmentStepResult.Completed(result)
    }

    private companion object {
        const val REQUIRED_HITS = 3
        const val MIN_FACE_WIDTH_PX = 160
        const val MAX_CENTER_OFFSET = 0.40f
        const val MIN_BLUR_SCORE = 0.35f
        const val MIN_LUMA = 0.15f
        const val MAX_LUMA = 0.90f
        const val MIN_EYE_OPEN = 0.45f
        const val MAX_ROLL_DEG = 15f
    }
}
