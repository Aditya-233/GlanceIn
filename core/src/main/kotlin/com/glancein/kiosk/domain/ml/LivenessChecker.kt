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
