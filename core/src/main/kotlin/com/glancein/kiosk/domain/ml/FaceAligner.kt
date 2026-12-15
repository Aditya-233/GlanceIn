package com.glancein.kiosk.domain.ml

import com.glancein.kiosk.domain.model.FaceLandmarks
import com.glancein.kiosk.domain.model.PointF2D
import kotlin.math.roundToInt

object FaceAligner {
    const val OUTPUT_SIZE = 112
    const val CHANNELS = 3
    private const val NORM_CENTER = 127.5f
    private const val NORM_SCALE = 128.0f

    private val referencePoints = listOf(
        PointF2D(38.2946f, 51.6963f),
        PointF2D(73.5318f, 51.5014f),
        PointF2D(56.0252f, 71.7366f),
        PointF2D(41.5493f, 92.3655f),
        PointF2D(70.7299f, 92.2041f),
    )

    /**
     * Computes a 2x3 similarity transform matrix [a, -b, tx, b, a, ty] mapping
     * the detected 5 facial landmarks onto the 112x112 ArcFace reference coordinates.
     */
    fun computeSimilarityTransform(landmarks: FaceLandmarks): FloatArray {
        val src = listOf(
            landmarks.leftEye,
            landmarks.rightEye,
            landmarks.noseTip,
            landmarks.mouthLeft,
            landmarks.mouthRight,
        )
        val n = src.size.toFloat()
        var srcMeanX = 0f
        var srcMeanY = 0f
        var dstMeanX = 0f
        var dstMeanY = 0f
        for (i in src.indices) {
            srcMeanX += src[i].x
            srcMeanY += src[i].y
            dstMeanX += referencePoints[i].x
            dstMeanY += referencePoints[i].y
        }
        srcMeanX /= n
        srcMeanY /= n
        dstMeanX /= n
        dstMeanY /= n

        var srcVar = 0f
        var numA = 0f
        var numB = 0f
        for (i in src.indices) {
            val sx = src[i].x - srcMeanX
            val sy = src[i].y - srcMeanY
            val dx = referencePoints[i].x - dstMeanX
            val dy = referencePoints[i].y - dstMeanY
            srcVar += sx * sx + sy * sy
            numA += sx * dx + sy * dy
            numB += sx * dy - sy * dx
        }
        val denom = if (srcVar < 1e-6f) 1e-6f else srcVar
        val a = numA / denom
        val b = numB / denom
        val tx = dstMeanX - (a * srcMeanX - b * srcMeanY)
        val ty = dstMeanY - (b * srcMeanX + a * srcMeanY)
        return floatArrayOf(a, -b, tx, b, a, ty)
    }

    fun align(
        rgbPixels: ByteArray,
        width: Int,
        height: Int,
        landmarks: FaceLandmarks,
    ): FloatArray {
        val output = FloatArray(OUTPUT_SIZE * OUTPUT_SIZE * CHANNELS)
        if (width <= 0 || height <= 0 || rgbPixels.size < width * height * CHANNELS) {
            return output
        }
        val m = computeSimilarityTransform(landmarks)
        val a = m[0]
        val b = m[3]
        val tx = m[2]
        val ty = m[5]
        val det = a * a + b * b
        val safeDet = if (det < 1e-8f) 1e-8f else det

        var outIdx = 0
        for (y in 0 until OUTPUT_SIZE) {
            for (x in 0 until OUTPUT_SIZE) {
                val dx = x.toFloat() - tx
                val dy = y.toFloat() - ty
                val srcX = ((a * dx + b * dy) / safeDet).roundToInt().coerceIn(0, width - 1)
                val srcY = ((-b * dx + a * dy) / safeDet).roundToInt().coerceIn(0, height - 1)
                val baseIdx = (srcY * width + srcX) * CHANNELS
                for (c in 0 until CHANNELS) {
                    val unsigned = rgbPixels[baseIdx + c].toInt() and 0xFF
                    output[outIdx++] = (unsigned - NORM_CENTER) / NORM_SCALE
                }
            }
        }
        return output
    }
}
