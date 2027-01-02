package com.glancein.kiosk.domain.ml

import com.glancein.kiosk.domain.model.FaceLandmarks
import com.glancein.kiosk.domain.model.PointF2D
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class FaceAlignerTest {
    private val intel0095Ref = FaceLandmarks(
        leftEye = PointF2D(0.31556875f * 128f, 0.4615741f * 128f),
        rightEye = PointF2D(0.6826229f * 128f, 0.4615741f * 128f),
        noseTip = PointF2D(0.5002625f * 128f, 0.64050536f * 128f),
        mouthLeft = PointF2D(0.34947188f * 128f, 0.82469196f * 128f),
        mouthRight = PointF2D(0.6534365f * 128f, 0.82469196f * 128f),
    )

    @Test
    fun identityAlignmentProducesNearIdentityMatrix() {
        val m = FaceAligner.computeSimilarityTransform(intel0095Ref)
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
            leftEye = PointF2D(intel0095Ref.leftEye.x * 2f + 10f, intel0095Ref.leftEye.y * 2f + 20f),
            rightEye = PointF2D(intel0095Ref.rightEye.x * 2f + 10f, intel0095Ref.rightEye.y * 2f + 20f),
            noseTip = PointF2D(intel0095Ref.noseTip.x * 2f + 10f, intel0095Ref.noseTip.y * 2f + 20f),
            mouthLeft = PointF2D(intel0095Ref.mouthLeft.x * 2f + 10f, intel0095Ref.mouthLeft.y * 2f + 20f),
            mouthRight = PointF2D(intel0095Ref.mouthRight.x * 2f + 10f, intel0095Ref.mouthRight.y * 2f + 20f),
        )
        val m = FaceAligner.computeSimilarityTransform(scaled)
        val mappedX = m[0] * scaled.noseTip.x + m[1] * scaled.noseTip.y + m[2]
        val mappedY = m[3] * scaled.noseTip.x + m[4] * scaled.noseTip.y + m[5]
        assertEquals(intel0095Ref.noseTip.x, mappedX, 1.0f)
        assertEquals(intel0095Ref.noseTip.y, mappedY, 1.0f)
    }

    @Test
    fun alignNormalizesRgbValuesAndClampsSafely() {
        val width = 140
        val height = 140
        val rgb = ByteArray(width * height * 3) { idx ->
            when (idx % 3) {
                0 -> 0.toByte()
                1 -> 128.toByte()
                else -> 255.toByte()
            }
        }
        val out = FaceAligner.align(rgb, width, height, intel0095Ref)
        assertEquals(128 * 128 * 3, out.size)
        assertTrue(out.all { it in -1.01f..1.01f })
        // Empty / invalid buffer returns zeroed array safely
        val emptyOut = FaceAligner.align(ByteArray(0), 0, 0, intel0095Ref)
        assertEquals(128 * 128 * 3, emptyOut.size)
    }
}
