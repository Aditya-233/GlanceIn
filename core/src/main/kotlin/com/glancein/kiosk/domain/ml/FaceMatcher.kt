package com.glancein.kiosk.domain.ml

import com.glancein.kiosk.domain.model.Employee
import com.glancein.kiosk.domain.model.MatchResult
import kotlin.math.sqrt

data class MatchEvaluation(
    val result: MatchResult,
    val bestName: String?,
    val bestScore: Float,
    val secondName: String?,
    val secondScore: Float,
    val activeEmployeeCount: Int,
)

private data class TopTwoMatches(
    val bestEmp: Employee?,
    val bestScore: Float,
    val secondEmp: Employee?,
    val secondScore: Float,
    val activeCount: Int,
)

class FaceMatcher(
    val threshold: Float = 0.65f,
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
    ): MatchResult = evaluateDetailed(trackingId, liveEmbedding, employees).result

    fun evaluateDetailed(
        trackingId: Int,
        liveEmbedding: FloatArray,
        employees: List<Employee>,
    ): MatchEvaluation {
        if (currentTrackId != trackingId) {
            currentTrackId = trackingId
            recentEmployeeIds.clear()
        }

        val normalizedLive = l2Normalize(liveEmbedding)
        if (normalizedLive.all { it == 0f }) {
            recordVote(null)
            return MatchEvaluation(MatchResult.NoMatch, null, 0f, null, 0f, employees.count { it.isActive })
        }

        val top = findTopTwoMatches(normalizedLive, employees)
        val result = resolveMatchResult(trackingId, top)
        return MatchEvaluation(
            result = result,
            bestName = top.bestEmp?.name,
            bestScore = top.bestScore,
            secondName = top.secondEmp?.name,
            secondScore = top.secondScore,
            activeEmployeeCount = top.activeCount,
        )
    }

    private fun resolveMatchResult(
        trackingId: Int,
        top: TopTwoMatches,
    ): MatchResult {
        val bestEmp = top.bestEmp
        if (bestEmp == null || top.bestScore < threshold) {
            recordVote(null)
            return MatchResult.NoMatch
        }

        val hasRunnerUp = top.secondScore > Float.NEGATIVE_INFINITY
        if (hasRunnerUp && top.bestScore - top.secondScore < margin) {
            recordVote(null)
            return MatchResult.Ambiguous(bestScore = top.bestScore, secondScore = top.secondScore)
        }

        recordVote(bestEmp.id)
        val hits = recentEmployeeIds.count { it == bestEmp.id }
        return if (hits >= hitsRequired) {
            MatchResult.Match(
                employeeId = bestEmp.id,
                name = bestEmp.name,
                score = top.bestScore,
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
    ): TopTwoMatches {
        var bestEmp: Employee? = null
        var bestScore = Float.NEGATIVE_INFINITY
        var secondEmp: Employee? = null
        var secondScore = Float.NEGATIVE_INFINITY
        var activeCount = 0

        for (emp in employees) {
            if (!emp.isActive || emp.embeddings.isEmpty()) continue
            activeCount += 1
            val empBest = emp.embeddings.maxOf { cosineSimilarity(normalizedLive, it) }
            if (empBest > bestScore) {
                secondScore = bestScore
                secondEmp = bestEmp
                bestScore = empBest
                bestEmp = emp
            } else if (empBest > secondScore) {
                secondScore = empBest
                secondEmp = emp
            }
        }
        return TopTwoMatches(bestEmp, bestScore, secondEmp, secondScore, activeCount)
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
