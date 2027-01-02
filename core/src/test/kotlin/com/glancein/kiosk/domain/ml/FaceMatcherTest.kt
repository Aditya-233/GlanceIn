package com.glancein.kiosk.domain.ml

import com.glancein.kiosk.domain.model.Employee
import com.glancein.kiosk.domain.model.MatchResult
import kotlin.math.sqrt
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class FaceMatcherTest {
    private fun unitVec(index: Int, dim: Int = 192): FloatArray =
        FloatArray(dim) { if (it == index) 1f else 0f }

    private fun employee(id: String, name: String, vararg vecs: FloatArray, active: Boolean = true) =
        Employee(id = id, employeeCode = id, name = name, embeddings = vecs.toList(), isActive = active)

    @Test
    fun identicalAndOrthogonalVectors() {
        val matcher = FaceMatcher()
        assertEquals(0.38f, matcher.threshold)
        val v1 = unitVec(0)
        val v2 = unitVec(1)
        assertEquals(1.0f, matcher.cosineSimilarity(v1, v1), 1e-5f)
        assertEquals(0.0f, matcher.cosineSimilarity(v1, v2), 1e-5f)
        val unnormalized = FloatArray(192) { if (it == 0) 5f else 0f }
        assertEquals(1.0f, matcher.cosineSimilarity(unnormalized, v1), 1e-5f)
    }

    @Test
    fun thresholdGateRejectsBelow075AndAcceptsAt075() {
        val matcher = FaceMatcher(threshold = 0.75f, margin = 0.08f, hitsRequired = 1, hitWindow = 1)
        val enrolled = unitVec(0)
        val emp = employee("e1", "Rahul", enrolled)

        val below = FloatArray(192) { i ->
            when (i) {
                0 -> 0.749f
                1 -> sqrt(1f - 0.749f * 0.749f)
                else -> 0f
            }
        }
        assertEquals(MatchResult.NoMatch, matcher.evaluate(1, below, listOf(emp)))

        val atThreshold = FloatArray(192) { i ->
            when (i) {
                0 -> 0.750f
                1 -> sqrt(1f - 0.750f * 0.750f)
                else -> 0f
            }
        }
        val result = matcher.evaluate(2, atThreshold, listOf(emp))
        assertTrue(result is MatchResult.Match)
    }

    @Test
    fun marginGuardRejectsAmbiguousLookalike() {
        val matcher = FaceMatcher(threshold = 0.75f, margin = 0.08f, hitsRequired = 1, hitWindow = 1)
        val e1 = employee("e1", "Alice", unitVec(0))
        val e2Vec = FloatArray(192) { i ->
            when (i) {
                0 -> 0.94f
                2 -> sqrt(1f - 0.94f * 0.94f)
                else -> 0f
            }
        }
        val e2 = employee("e2", "Bob", e2Vec)

        val live = FloatArray(192) { i ->
            when (i) {
                0 -> 0.82f
                1 -> sqrt(1f - 0.82f * 0.82f)
                else -> 0f
            }
        }
        val result = matcher.evaluate(1, live, listOf(e1, e2))
        assertTrue(result is MatchResult.Ambiguous)
    }

    @Test
    fun multiAngleEmployeeMatchesBestOfFive() {
        val matcher = FaceMatcher(hitsRequired = 1, hitWindow = 1)
        val emp = employee("e1", "Rahul", unitVec(1), unitVec(2), unitVec(3), unitVec(4), unitVec(5))
        val result = matcher.evaluate(1, unitVec(4), listOf(emp))
        assertTrue(result is MatchResult.Match)
        assertEquals("e1", (result as MatchResult.Match).employeeId)
    }

    @Test
    fun threeOfFiveTemporalVotingAndTrackingIdReset() {
        val matcher = FaceMatcher(hitsRequired = 3, hitWindow = 5)
        val emp = employee("e1", "Rahul", unitVec(0))
        val list = listOf(emp)

        val p1 = matcher.evaluateDetailed(10, unitVec(0), list)
        assertTrue(p1.result is MatchResult.Pending)
        assertEquals("Rahul", p1.bestName)
        assertEquals(1.0f, p1.bestScore, 1e-5f)
        assertEquals(null, p1.secondName)
        assertEquals(1, p1.activeEmployeeCount)
        assertTrue(matcher.evaluate(10, unitVec(0), list) is MatchResult.Pending)
        // Tracking ID switches -> resets buffer
        assertTrue(matcher.evaluate(11, unitVec(0), list) is MatchResult.Pending)
        assertTrue(matcher.evaluate(11, unitVec(0), list) is MatchResult.Pending)
        val confirmed = matcher.evaluate(11, unitVec(0), list)
        assertTrue(confirmed is MatchResult.Match)
    }

    @Test
    fun inactiveEmployeeIgnoredAndZeroVectorSafe() {
        val matcher = FaceMatcher(hitsRequired = 1, hitWindow = 1)
        val inactive = employee("e1", "Old", unitVec(0), active = false)
        assertEquals(MatchResult.NoMatch, matcher.evaluate(1, unitVec(0), listOf(inactive)))
        assertEquals(MatchResult.NoMatch, matcher.evaluate(1, FloatArray(192), listOf(employee("e2", "A", unitVec(0)))))
    }
}
