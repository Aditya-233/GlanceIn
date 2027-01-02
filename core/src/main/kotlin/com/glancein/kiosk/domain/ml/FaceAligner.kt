package com.glancein.kiosk.domain.ml

import com.glancein.kiosk.domain.model.FaceLandmarks
import com.glancein.kiosk.domain.model.PointF2D
import kotlin.math.abs
import kotlin.math.floor

object FaceAligner {
    const val OUTPUT_SIZE = 128
    const val CHANNELS = 3
    private const val NORM_CENTER = 127.5f
    private const val NORM_SCALE = 128.0f
    private const val BLACK_NORMALIZED = -NORM_CENTER / NORM_SCALE
    private const val OMV_WIDTH = 96f
    private const val OMV_HEIGHT = 112f
    private const val OMV_X_OFFSET = -8f

    // ArcFace 112x112 canonical 4-point template (left eye, right eye, nose tip, mouth center).
    private val arcReferencePoints = listOf(
        PointF2D(38.2946f, 51.6963f),
        PointF2D(73.5318f, 51.5014f),
        PointF2D(56.0252f, 71.7366f),
        PointF2D((41.5493f + 70.7299f) / 2f, (92.3655f + 92.2041f) / 2f),
    )

    /**
     * Computes a 2x3 affine transform matrix [m00, m01, m02, m10, m11, m12]
     * matching face_detection_tflite's `M = K * S` alignment for Intel
     * face-reidentification-retail-0095 (128x128 from the 96x112 crop of ArcFace).
     */
    fun computeSimilarityTransform(landmarks: FaceLandmarks): FloatArray {
        val mouthCenter = PointF2D(
            (landmarks.mouthLeft.x + landmarks.mouthRight.x) * 0.5f,
            (landmarks.mouthLeft.y + landmarks.mouthRight.y) * 0.5f,
        )
        val src = listOf(
            landmarks.leftEye,
            landmarks.rightEye,
            landmarks.noseTip,
            mouthCenter,
        )
        val s = fitSimilarity(src, arcReferencePoints)
        val r = OUTPUT_SIZE.toFloat()
        val kx = r / OMV_WIDTH
        val ky = r / OMV_HEIGHT
        val kt = OMV_X_OFFSET * r / OMV_WIDTH
        return floatArrayOf(
            kx * s[0],
            kx * s[1],
            kx * s[2] + kt,
            ky * s[3],
            ky * s[4],
            ky * s[5],
        )
    }

    private fun fitSimilarity(
        src: List<PointF2D>,
        dst: List<PointF2D>,
    ): FloatArray {
        val n = src.size.toFloat()
        var srcMeanX = 0f
        var srcMeanY = 0f
        var dstMeanX = 0f
        var dstMeanY = 0f
        for (i in src.indices) {
            srcMeanX += src[i].x
            srcMeanY += src[i].y
            dstMeanX += dst[i].x
            dstMeanY += dst[i].y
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
            val dx = dst[i].x - dstMeanX
            val dy = dst[i].y - dstMeanY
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
        val det = m[0] * m[4] - m[1] * m[3]
        if (abs(det) < 1e-8f) {
            return output
        }

        val maxX = (width - 1).toFloat()
        val maxY = (height - 1).toFloat()
        var outIdx = 0
        for (y in 0 until OUTPUT_SIZE) {
            for (x in 0 until OUTPUT_SIZE) {
                val dx = x.toFloat() - m[2]
                val dy = y.toFloat() - m[5]
                val srcX = (m[4] * dx - m[1] * dy) / det
                val srcY = (-m[3] * dx + m[0] * dy) / det
                if (srcX < 0f || srcX > maxX || srcY < 0f || srcY > maxY) {
                    output[outIdx++] = BLACK_NORMALIZED
                    output[outIdx++] = BLACK_NORMALIZED
                    output[outIdx++] = BLACK_NORMALIZED
                } else {
                    sampleBilinearRgb(rgbPixels, width, height, srcX, srcY, output, outIdx)
                    outIdx += CHANNELS
                }
            }
        }
        return output
    }

    private fun sampleBilinearRgb(
        rgbPixels: ByteArray,
        width: Int,
        height: Int,
        srcX: Float,
        srcY: Float,
        output: FloatArray,
        outOffset: Int,
    ) {
        val x0 = floor(srcX).toInt()
        val y0 = floor(srcY).toInt()
        val x1 = (x0 + 1).coerceAtMost(width - 1)
        val y1 = (y0 + 1).coerceAtMost(height - 1)
        val fx = srcX - x0
        val fy = srcY - y0
        val w00 = (1f - fx) * (1f - fy)
        val w10 = fx * (1f - fy)
        val w01 = (1f - fx) * fy
        val w11 = fx * fy
        val i00 = (y0 * width + x0) * CHANNELS
        val i10 = (y0 * width + x1) * CHANNELS
        val i01 = (y1 * width + x0) * CHANNELS
        val i11 = (y1 * width + x1) * CHANNELS
        for (c in 0 until CHANNELS) {
            val v00 = rgbPixels[i00 + c].toInt() and 0xFF
            val v10 = rgbPixels[i10 + c].toInt() and 0xFF
            val v01 = rgbPixels[i01 + c].toInt() and 0xFF
            val v11 = rgbPixels[i11 + c].toInt() and 0xFF
            val interp = w00 * v00 + w10 * v10 + w01 * v01 + w11 * v11
            output[outOffset + c] = (interp - NORM_CENTER) / NORM_SCALE
        }
    }
}
