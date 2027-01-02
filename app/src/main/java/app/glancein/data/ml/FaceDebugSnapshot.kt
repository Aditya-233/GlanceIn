package app.glancein.data.ml

import android.graphics.Bitmap
import android.graphics.Color
import android.util.Log
import com.glancein.kiosk.domain.ml.FaceAligner
import com.glancein.kiosk.domain.ml.MatchEvaluation
import com.glancein.kiosk.domain.model.MatchResult
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.math.sqrt

data class FaceDebugSnapshot(
    val alignedCropBitmap: Bitmap,
    val cropSummary: String,
    val embeddingNorm: Float,
)

object FaceDebugFormatter {
    private const val TAG = "GlanceInFace"
    private const val NORM_CENTER = 127.5f
    private const val NORM_SCALE = 128.0f
    private const val CHANNELS = 3
    private const val MAX_BYTE = 255

    fun createSnapshot(
        alignedTensor: FloatArray,
        embedding: FloatArray,
    ): FaceDebugSnapshot {
        val size = FaceAligner.OUTPUT_SIZE
        val pixelCount = size * size
        val argb = IntArray(pixelCount)
        var minVal = Float.POSITIVE_INFINITY
        var maxVal = Float.NEGATIVE_INFINITY
        var sum = 0.0
        for (i in 0 until pixelCount) {
            val base = i * CHANNELS
            val rf = alignedTensor[base]
            val gf = alignedTensor[base + 1]
            val bf = alignedTensor[base + 2]
            minVal = minOf(minVal, rf, gf, bf)
            maxVal = maxOf(maxVal, rf, gf, bf)
            sum += rf + gf + bf
            val r = (rf * NORM_SCALE + NORM_CENTER).roundToInt().coerceIn(0, MAX_BYTE)
            val g = (gf * NORM_SCALE + NORM_CENTER).roundToInt().coerceIn(0, MAX_BYTE)
            val b = (bf * NORM_SCALE + NORM_CENTER).roundToInt().coerceIn(0, MAX_BYTE)
            argb[i] = Color.argb(MAX_BYTE, r, g, b)
        }
        val bitmap = Bitmap.createBitmap(argb, size, size, Bitmap.Config.ARGB_8888)
        val mean = (sum / (pixelCount * CHANNELS)).toFloat()
        var normSq = 0.0
        for (v in embedding) {
            normSq += v.toDouble() * v.toDouble()
        }
        val norm = sqrt(normSq).toFloat()
        val cropSummary = String.format(
            Locale.US,
            "crop[%.2f..%.2f u=%.2f] ||v||=%.2f",
            minVal,
            maxVal,
            mean,
            norm,
        )
        return FaceDebugSnapshot(bitmap, cropSummary, norm)
    }

    fun formatBanner(
        evaluation: MatchEvaluation,
        backendSummary: String,
        snapshot: FaceDebugSnapshot?,
    ): String {
        val bestStr = if (evaluation.bestName != null && evaluation.bestScore.isFinite()) {
            String.format(Locale.US, "%s:%.3f", evaluation.bestName, evaluation.bestScore)
        } else {
            "none"
        }
        val secondStr = if (evaluation.secondName != null && evaluation.secondScore.isFinite()) {
            String.format(Locale.US, "%s:%.3f", evaluation.secondName, evaluation.secondScore)
        } else {
            "-"
        }
        val status = when (val res = evaluation.result) {
            is MatchResult.Match -> "MATCH"
            is MatchResult.Pending -> "PEND(${res.hits})"
            is MatchResult.Ambiguous -> "AMBIG"
            MatchResult.NoMatch -> "NO"
        }
        val normStr = snapshot?.let { String.format(Locale.US, "||v||=%.2f", it.embeddingNorm) }.orEmpty()
        val banner = "[$status] 1st=$bestStr 2nd=$secondStr " +
            "db=${evaluation.activeEmployeeCount} $normStr\n$backendSummary"
        if (Log.isLoggable(TAG, Log.INFO)) {
            Log.i(TAG, banner.replace('\n', ' '))
        }
        return banner
    }
}
