package com.glancein.kiosk.domain.admin

import com.glancein.kiosk.domain.model.Employee
import com.glancein.kiosk.domain.model.FrameObservation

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
) {
    fun processFrame(
        faceCount: Int,
        observation: FrameObservation?,
        existingEmployees: List<Employee> = emptyList(),
    ): EnrollmentStepResult {
        TODO("Red phase stub for EnrollmentQualityGate: $faceCount, $observation, ${existingEmployees.size}, $angleTimeoutMs")
    }

    fun reset() {
        TODO("Red phase stub for EnrollmentQualityGate.reset")
    }
}
