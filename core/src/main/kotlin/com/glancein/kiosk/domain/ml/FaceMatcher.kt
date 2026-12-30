package com.glancein.kiosk.domain.ml

import com.glancein.kiosk.domain.model.Employee
import com.glancein.kiosk.domain.model.MatchResult
import kotlin.math.sqrt

interface FaceEmbedder {
    val modelVersion: String
    val embeddingDimension: Int

    fun embed(alignedRgbTensor: FloatArray): FloatArray
}

class FaceMatcher(
    val threshold: Float = 0.75f,
    val margin: Float = 0.08f,
    val hitsRequired: Int = 3,
    val hitWindow: Int = 5,
) {
    private var currentTrackId: Int? = null
    private val recentEmployeeIds = ArrayDeque<String?>()

    fun l2Normalize(vector: FloatArray): FloatArray {
        var normSq = 0.0
        for (v in vector) {
            if (v.isNaN() || v.isInfinite()) return FloatArray(vector.size)
            normSq += v.toDouble() * v.toDouble()
        }
        if (normSq <= 1e-12) return FloatArray(vector.size)
        val invNorm = (1.0 / sqrt(normSq)).toFloat()
        return FloatArray(vector.size) { i -> vector[i] * invNorm }
    }

    fun cosineSimilarity(
        a: FloatArray,
        b: FloatArray,
    ): Float {
        if (a.isEmpty() || a.size != b.size) return 0f
        val normA = l2Normalize(a)
        val normB = l2Normalize(b)
        var dot = 0f
        for (i in normA.indices) {
            dot += normA[i] * normB[i]
        }
        return if (dot.isNaN()) 0f else dot.coerceIn(-1f, 1f)
    }

    fun evaluate(
        trackingId: Int,
        liveEmbedding: FloatArray,
        employees: List<Employee>,
    ): MatchResult {
        if (currentTrackId != trackingId) {
            currentTrackId = trackingId
            recentEmployeeIds.clear()
        }

        val normalizedLive = l2Normalize(liveEmbedding)
        if (normalizedLive.all { it == 0f }) {
            recordVote(null)
            return MatchResult.NoMatch
        }

        val (bestEmp, bestScore, secondScore) = findTopTwoMatches(normalizedLive, employees)

        if (bestEmp == null || bestScore < threshold) {
            recordVote(null)
            return MatchResult.NoMatch
        }

        val hasRunnerUp = secondScore > Float.NEGATIVE_INFINITY
        if (hasRunnerUp && bestScore - secondScore < margin) {
            recordVote(null)
            return MatchResult.Ambiguous(bestScore = bestScore, secondScore = secondScore)
        }

        recordVote(bestEmp.id)
        val hits = recentEmployeeIds.count { it == bestEmp.id }
        return if (hits >= hitsRequired) {
            MatchResult.Match(
                employeeId = bestEmp.id,
                name = bestEmp.name,
                score = bestScore,
                marginOk = true,
                spokenName = bestEmp.spokenName,
            )
        } else {
            MatchResult.Pending(trackingId = trackingId, hits = hits)
        }
    }

    private fun findTopTwoMatches(
        normalizedLive: FloatArray,
        employees: List<Employee>,
    ): Triple<Employee?, Float, Float> {
        var bestEmp: Employee? = null
        var bestScore = Float.NEGATIVE_INFINITY
        var secondScore = Float.NEGATIVE_INFINITY

        for (emp in employees) {
            if (!emp.isActive || emp.embeddings.isEmpty()) continue
            val empBest = emp.embeddings.maxOf { cosineSimilarity(normalizedLive, it) }
            if (empBest > bestScore) {
                secondScore = bestScore
                bestScore = empBest
                bestEmp = emp
            } else if (empBest > secondScore) {
                secondScore = empBest
            }
        }
        return Triple(bestEmp, bestScore, secondScore)
    }

    fun resetVotes() {
        currentTrackId = null
        recentEmployeeIds.clear()
    }

    private fun recordVote(employeeId: String?) {
        if (recentEmployeeIds.size >= hitWindow) {
            recentEmployeeIds.removeFirst()
        }
        recentEmployeeIds.addLast(employeeId)
    }
}
