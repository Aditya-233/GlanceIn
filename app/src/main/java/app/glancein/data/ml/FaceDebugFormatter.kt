package app.glancein.data.ml

import android.util.Log
import com.glancein.kiosk.domain.ml.FaceMatcher
import com.glancein.kiosk.domain.ml.MatchEvaluation
import com.glancein.kiosk.domain.model.MatchResult
import java.util.Locale

object FaceDebugFormatter {
    private const val TAG = "GlanceInFace"

    fun logEvaluation(
        evaluation: MatchEvaluation,
        backendSummary: String,
        embedding: FloatArray,
    ) {
        if (Log.isLoggable(TAG, Log.INFO)) {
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
            Log.i(
                TAG,
                "[$status] 1st=$bestStr 2nd=$secondStr db=${evaluation.activeEmployeeCount} " +
                    "dim=${embedding.size} $backendSummary",
            )
        }
    }

    fun formatAlignedSummary(
        alignedTensor: FloatArray,
        embedding: FloatArray,
    ): String {
        val norm = FaceMatcher().l2Normalize(embedding)
        var minVal = Float.POSITIVE_INFINITY
        var maxVal = Float.NEGATIVE_INFINITY
        for (v in alignedTensor) {
            if (v < minVal) minVal = v
            if (v > maxVal) maxVal = v
        }
        return String.format(
            Locale.US,
            "crop[%.2f..%.2f] normOk=%s",
            minVal,
            maxVal,
            norm.any { it != 0f },
        )
    }
}
