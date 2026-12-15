package com.glancein.kiosk.domain.ml

import com.glancein.kiosk.domain.model.FaceLandmarks
import com.glancein.kiosk.domain.model.PointF2D
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class FaceAlignerTest {
    private val arcFaceRef = FaceLandmarks(
        leftEye = PointF2D(38.2946f, 51.6963f),
        rightEye = PointF2D(73.5318f, 51.5014f),
        noseTip = PointF2D(56.0252f, 71.7366f),
        mouthLeft = PointF2D(41.5493f, 92.3655f),
        mouthRight = PointF2D(70.7299f, 92.2041f),
    )

    @Test
    fun identityAlignmentProducesNearIdentityMatrix() {
        val m = FaceAligner.computeSimilarityTransform(arcFaceRef)
        assertEquals(6, m.size)
        assertEquals(1f, m[0], 1e-2f)
        assertEquals(0f, m[1], 1e-2f)
        assertEquals(0f, m[2], 0.5f)
        assertEquals(0f, m[3], 1e-2f)
        assertEquals(1f, m[4], 1e-2f)
        assertEquals(0f, m[5], 0.5f)
    }

    @Test
    fun scaledFaceMapsBackWithinOnePixel() {
        val scaled = FaceLandmarks(
            leftEye = PointF2D(arcFaceRef.leftEye.x * 2f + 10f, arcFaceRef.leftEye.y * 2f + 20f),
            rightEye = PointF2D(arcFaceRef.rightEye.x * 2f + 10f, arcFaceRef.rightEye.y * 2f + 20f),
            noseTip = PointF2D(arcFaceRef.noseTip.x * 2f + 10f, arcFaceRef.noseTip.y * 2f + 20f),
            mouthLeft = PointF2D(arcFaceRef.mouthLeft.x * 2f + 10f, arcFaceRef.mouthLeft.y * 2f + 20f),
            mouthRight = PointF2D(arcFaceRef.mouthRight.x * 2f + 10f, arcFaceRef.mouthRight.y * 2f + 20f),
        )
        val m = FaceAligner.computeSimilarityTransform(scaled)
        val mappedX = m[0] * scaled.noseTip.x + m[1] * scaled.noseTip.y + m[2]
        val mappedY = m[3] * scaled.noseTip.x + m[4] * scaled.noseTip.y + m[5]
        assertEquals(arcFaceRef.noseTip.x, mappedX, 1.0f)
        assertEquals(arcFaceRef.noseTip.y, mappedY, 1.0f)
    }

    @Test
    fun alignNormalizesRgbValuesAndClampsSafely() {
        val width = 120
        val height = 120
        val rgb = ByteArray(width * height * 3) { idx ->
            when (idx % 3) {
                0 -> 0.toByte()
                1 -> 128.toByte()
                else -> 255.toByte()
            }
        }
        val out = FaceAligner.align(rgb, width, height, arcFaceRef)
        assertEquals(112 * 112 * 3, out.size)
        assertTrue(out.all { it in -1.01f..1.01f })
        // Empty / invalid buffer returns zeroed array safely
        val emptyOut = FaceAligner.align(ByteArray(0), 0, 0, arcFaceRef)
        assertEquals(112 * 112 * 3, emptyOut.size)
    }
}
