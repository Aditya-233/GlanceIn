package com.glancein.kiosk.domain.ml

import com.glancein.kiosk.domain.model.Employee
import com.glancein.kiosk.domain.model.MatchResult

class FaceMatcher(
    val threshold: Float = 0.75f,
    val margin: Float = 0.08f,
    val hitsRequired: Int = 3,
    val hitWindow: Int = 5,
) {
    fun l2Normalize(vector: FloatArray): FloatArray {
        TODO("Red phase stub for l2Normalize: ${vector.size}")
    }

    fun cosineSimilarity(
        a: FloatArray,
        b: FloatArray,
    ): Float {
        TODO("Red phase stub for cosineSimilarity: ${a.size} vs ${b.size}")
    }

    fun evaluate(
        trackingId: Int,
        liveEmbedding: FloatArray,
        employees: List<Employee>,
    ): MatchResult {
        TODO("Red phase stub for evaluate: $trackingId, ${liveEmbedding.size}, ${employees.size}")
    }

    fun resetVotes() {
        TODO("Red phase stub for resetVotes")
    }
}
