package com.glancein.kiosk.domain.ml

import com.glancein.kiosk.domain.model.FrameObservation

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

class BlinkPoseLivenessChecker : LivenessChecker {
    override fun evaluate(observation: FrameObservation): LivenessStatus {
        TODO("Red phase stub for BlinkPoseLivenessChecker: $observation")
    }

    override fun reset() {
        TODO("Red phase stub for BlinkPoseLivenessChecker.reset")
    }
}
