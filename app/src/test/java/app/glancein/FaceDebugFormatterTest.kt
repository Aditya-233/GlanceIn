package app.glancein

import android.app.Application
import app.glancein.data.ml.FaceDebugFormatter
import com.glancein.kiosk.domain.ml.FaceAligner
import com.glancein.kiosk.domain.ml.MatchEvaluation
import com.glancein.kiosk.domain.model.MatchResult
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
    fun createSnapshotAndFormatBannerProduceReadableDiagnostics() {
        val tensor = FloatArray(FaceAligner.OUTPUT_SIZE * FaceAligner.OUTPUT_SIZE * FaceAligner.CHANNELS) { 0.5f }
        val emb = floatArrayOf(0.6f, 0.8f)
        val snap = FaceDebugFormatter.createSnapshot(tensor, emb)
        assertEquals(128, snap.alignedCropBitmap.width)
        assertEquals(128, snap.alignedCropBitmap.height)
        assertEquals(1.0f, snap.embeddingNorm, 1e-3f)

        val eval = MatchEvaluation(
            result = MatchResult.Pending(1, 2),
            bestName = "Adarsha",
            bestScore = 0.412f,
            secondName = null,
            secondScore = Float.NEGATIVE_INFINITY,
            activeEmployeeCount = 1,
        )
        val banner = FaceDebugFormatter.formatBanner(eval, "LiteRT ab=0.12", snap)
        assertTrue(banner.contains("[PEND(2)]"))
        assertTrue(banner.contains("Adarsha:0.412"))
        assertTrue(banner.contains("db=1"))
        assertTrue(banner.contains("LiteRT ab=0.12"))
    }
}
