package com.glancein.kiosk.domain.ml

import com.glancein.kiosk.domain.model.FrameObservation
import kotlin.math.abs

sealed interface LivenessStatus {
    data object Pending : LivenessStatus

    data object LivePassed : LivenessStatus

    data class Rejected(
        val reason: String,
    ) : LivenessStatus
}

interface LivenessChecker {
    fun evaluate(observation: FrameObservation): LivenessStatus

    fun reset()
}

interface FaceEmbedder {
    val modelVersion: String
    val embeddingDimension: Int

    fun embed(alignedRgbTensor: FloatArray): FloatArray
}

class BlinkPoseLivenessChecker(
    private val minFaceWidthPx: Int = 180,
    private val maxYawDeg: Float = 18f,
    private val maxRollDeg: Float = 15f,
    private val eyeClosedThreshold: Float = 0.25f,
    private val eyeOpenThreshold: Float = 0.75f,
) : LivenessChecker {
    private var lastTrackingId: Int? = null
    private var sawEyesClosed = false

    override fun evaluate(observation: FrameObservation): LivenessStatus {
        if (lastTrackingId != observation.trackingId) {
            lastTrackingId = observation.trackingId
            sawEyesClosed = false
        }

        val rejection = when {
            observation.boundingBoxWidthPx < minFaceWidthPx -> "Move closer to camera"
            abs(observation.eulerY) > maxYawDeg -> "Look straight at camera"
            abs(observation.eulerZ) > maxRollDeg -> "Keep head level"
            else -> null
        }
        if (rejection != null) {
            return LivenessStatus.Rejected(rejection)
        }

        val left = observation.leftEyeOpenProb
        val right = observation.rightEyeOpenProb
        if (left < 0f || right < 0f) {
            return LivenessStatus.Pending
        }

        return if (left <= eyeClosedThreshold && right <= eyeClosedThreshold) {
            sawEyesClosed = true
            LivenessStatus.Pending
        } else if (sawEyesClosed && left >= eyeOpenThreshold && right >= eyeOpenThreshold) {
            sawEyesClosed = false
            LivenessStatus.LivePassed
        } else {
            LivenessStatus.Pending
        }
    }

    override fun reset() {
        lastTrackingId = null
        sawEyesClosed = false
    }
}

class PassiveLivenessChecker(
    private val minFaceWidthPx: Int = DEFAULT_MIN_FACE_WIDTH_PX,
    private val maxCenterOffset: Float = DEFAULT_MAX_CENTER_OFFSET,
    private val maxYawDeg: Float = DEFAULT_MAX_YAW_DEG,
    private val maxRollDeg: Float = DEFAULT_MAX_ROLL_DEG,
    private val requiredFrames: Int = DEFAULT_REQUIRED_FRAMES,
    private val minMicroMotion: Float = DEFAULT_MIN_MICRO_MOTION,
) : LivenessChecker {
    private var lastTrackingId: Int? = null
    private var passedTrackingId: Int? = null
    private var baseline: FrameObservation? = null
    private var validFrames = 0
    private var sawMicroMotion = false

    val progress: Float
        get() = when {
            passedTrackingId != null && passedTrackingId == lastTrackingId -> 1f
            requiredFrames <= 0 -> 1f
            else -> (validFrames.toFloat() / requiredFrames.toFloat()).coerceIn(0f, 1f)
        }

    override fun evaluate(observation: FrameObservation): LivenessStatus {
        if (lastTrackingId != observation.trackingId) {
            lastTrackingId = observation.trackingId
            passedTrackingId = null
            baseline = observation
            validFrames = 0
            sawMicroMotion = false
        }

        val rejection = framingError(observation)
        if (rejection != null) {
            validFrames = 0
            return LivenessStatus.Rejected(rejection)
        }

        if (passedTrackingId == observation.trackingId) {
            return LivenessStatus.LivePassed
        }

        updateMicroMotion(observation)
        validFrames += 1
        return if (validFrames >= requiredFrames && sawMicroMotion) {
            passedTrackingId = observation.trackingId
            LivenessStatus.LivePassed
        } else {
            LivenessStatus.Pending
        }
    }

    override fun reset() {
        lastTrackingId = null
        passedTrackingId = null
        baseline = null
        validFrames = 0
        sawMicroMotion = false
    }

    private fun framingError(obs: FrameObservation): String? = when {
        obs.boundingBoxWidthPx < minFaceWidthPx -> "Move closer to camera"
        abs(obs.faceCenterOffsetRatio) > maxCenterOffset -> "Center your face"
        abs(obs.eulerY) > maxYawDeg -> "Look straight at camera"
        abs(obs.eulerZ) > maxRollDeg -> "Keep head level"
        else -> null
    }

    private fun updateMicroMotion(obs: FrameObservation) {
        val ref = baseline ?: obs.also { baseline = it }
        val delta = maxOf(
            abs(obs.eulerX - ref.eulerX),
            abs(obs.eulerY - ref.eulerY),
            abs(obs.eulerZ - ref.eulerZ),
            abs(obs.leftEyeOpenProb - ref.leftEyeOpenProb),
            abs(obs.rightEyeOpenProb - ref.rightEyeOpenProb),
        )
        if (delta >= minMicroMotion) {
            sawMicroMotion = true
        }
    }

    private companion object {
        const val DEFAULT_MIN_FACE_WIDTH_PX = 150
        const val DEFAULT_MAX_CENTER_OFFSET = 0.30f
        const val DEFAULT_MAX_YAW_DEG = 18f
        const val DEFAULT_MAX_ROLL_DEG = 15f
        const val DEFAULT_REQUIRED_FRAMES = 4
        const val DEFAULT_MIN_MICRO_MOTION = 0.005f
    }
}
