package com.glancein.kiosk.domain.ml

import com.glancein.kiosk.domain.model.FaceLandmarks

object FaceAligner {
    const val OUTPUT_SIZE = 112
    const val CHANNELS = 3

    fun computeSimilarityTransform(landmarks: FaceLandmarks): FloatArray {
        TODO("Red phase stub for FaceAligner.computeSimilarityTransform: $landmarks")
    }

    fun align(
        rgbPixels: ByteArray,
        width: Int,
        height: Int,
        landmarks: FaceLandmarks,
    ): FloatArray {
        TODO("Red phase stub for FaceAligner.align: ${rgbPixels.size}, $width x $height, $landmarks")
    }
}
