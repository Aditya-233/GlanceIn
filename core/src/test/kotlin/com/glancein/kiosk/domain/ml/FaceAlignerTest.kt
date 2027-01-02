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
    fun canonicalArcFaceLandmarksMapToIntel0095Coordinates() {
        val m = FaceAligner.computeSimilarityTransform(arcFaceRef)
        assertEquals(6, m.size)
        val eyeX = m[0] * arcFaceRef.leftEye.x + m[1] * arcFaceRef.leftEye.y + m[2]
        val eyeY = m[3] * arcFaceRef.leftEye.x + m[4] * arcFaceRef.leftEye.y + m[5]
        assertEquals(0.31556875f * 128f, eyeX, 0.5f)
        assertEquals(0.4615741f * 128f, eyeY, 0.5f)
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
        assertEquals(0.500223f * 128f, mappedX, 1.0f)
        assertEquals(0.64050536f * 128f, mappedY, 1.0f)
    }

    @Test
    fun alignNormalizesBilinearlyUsesBlackBorderAndHandlesDegenerateInputs() {
        val width = 140
        val height = 140
        val rgb = ByteArray(width * height * 3) { idx ->
            when (idx % 3) {
                0 -> 0.toByte()
                1 -> 128.toByte()
                else -> 255.toByte()
            }
        }
        val out = FaceAligner.align(rgb, width, height, arcFaceRef)
        assertEquals(128 * 128 * 3, out.size)
        assertTrue(out.all { it in -1.01f..1.01f })

        // Far-shifted landmarks force out-of-bounds pixels to hit black border (-127.5 / 128.0)
        val shifted = FaceLandmarks(
            leftEye = PointF2D(500f, 500f),
            rightEye = PointF2D(540f, 500f),
            noseTip = PointF2D(520f, 520f),
            mouthLeft = PointF2D(505f, 540f),
            mouthRight = PointF2D(535f, 540f),
        )
        val borderOut = FaceAligner.align(rgb, width, height, shifted)
        assertEquals(-127.5f / 128.0f, borderOut[0], 1e-4f)

        // Top-left shifted landmarks hit srcX < 0 and srcY < 0 black border
        val topLeft = FaceLandmarks(
            leftEye = PointF2D(-20f, -20f),
            rightEye = PointF2D(20f, -20f),
            noseTip = PointF2D(0f, 0f),
            mouthLeft = PointF2D(-15f, 20f),
            mouthRight = PointF2D(15f, 20f),
        )
        val topLeftOut = FaceAligner.align(rgb, width, height, topLeft)
        assertEquals(-127.5f / 128.0f, topLeftOut[0], 1e-4f)

        // Coincident landmarks hit degenerate determinant guard safely
        val same = PointF2D(10f, 10f)
        val degenerate = FaceAligner.align(rgb, width, height, FaceLandmarks(same, same, same, same, same))
        assertEquals(128 * 128 * 3, degenerate.size)

        // Empty / invalid buffers return zeroed array safely
        assertEquals(128 * 128 * 3, FaceAligner.align(ByteArray(0), 0, 10, arcFaceRef).size)
        assertEquals(128 * 128 * 3, FaceAligner.align(ByteArray(0), 10, 0, arcFaceRef).size)
        assertEquals(128 * 128 * 3, FaceAligner.align(ByteArray(10), 10, 10, arcFaceRef).size)
    }
}
