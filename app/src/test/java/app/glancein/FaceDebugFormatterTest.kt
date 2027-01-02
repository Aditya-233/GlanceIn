package app.glancein

import android.app.Application
import app.glancein.data.ml.FaceDebugFormatter
import app.glancein.data.ml.MlKitFaceAnalyzer
import com.glancein.kiosk.domain.ml.FaceAligner
import com.glancein.kiosk.domain.ml.MatchEvaluation
import com.glancein.kiosk.domain.model.MatchResult
import com.glancein.kiosk.domain.model.PointF2D
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class FaceDebugFormatterTest {
    @Test
    fun orderLandmarksAlwaysPutsSmallerXOnLeft() {
        val ordered = MlKitFaceAnalyzer.orderLandmarksForImage(
            eyeA = PointF2D(300f, 200f),
            eyeB = PointF2D(150f, 200f),
            noseBase = PointF2D(225f, 260f),
            mouthA = PointF2D(270f, 320f),
            mouthB = PointF2D(180f, 320f),
        )
        assertEquals(150f, ordered.leftEye.x, 1e-4f)
        assertEquals(300f, ordered.rightEye.x, 1e-4f)
        assertEquals(180f, ordered.mouthLeft.x, 1e-4f)
        assertEquals(270f, ordered.mouthRight.x, 1e-4f)
    }

    @Test
    fun debugFormatterFormatsSummaryAndLogsEvaluationSafely() {
        val tensor = FloatArray(FaceAligner.OUTPUT_SIZE * FaceAligner.OUTPUT_SIZE * FaceAligner.CHANNELS) { 0.5f }
        val emb = floatArrayOf(0.6f, 0.8f)
        val summary = FaceDebugFormatter.formatAlignedSummary(tensor, emb)
        assertTrue(summary.contains("normOk=true"))

        val eval = MatchEvaluation(
            result = MatchResult.Pending(1, 2),
            bestName = "Adarsha",
            bestScore = 0.412f,
            secondName = null,
            secondScore = Float.NEGATIVE_INFINITY,
            activeEmployeeCount = 1,
        )
        FaceDebugFormatter.logEvaluation(eval, "LiteRT ab=0.58", emb)
    }
}
