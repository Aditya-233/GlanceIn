package com.glancein.kiosk.domain.model

import kotlinx.serialization.Serializable

enum class PunchType {
    IN,
    OUT,
}

enum class SyncStatus {
    PENDING,
    SYNCED,
    FAILED,
}

data class PointF2D(
    val x: Float,
    val y: Float,
)

data class FaceLandmarks(
    val leftEye: PointF2D,
    val rightEye: PointF2D,
    val noseTip: PointF2D,
    val mouthLeft: PointF2D,
    val mouthRight: PointF2D,
)

data class Employee(
    val id: String,
    val employeeCode: String,
    val name: String,
    val embeddings: List<FloatArray>,
    val modelVersion: String = "mobilefacenet-v1",
    val isActive: Boolean = true,
    val spokenName: String? = null,
)

data class FrameObservation(
    val trackingId: Int,
    val boundingBoxWidthPx: Int,
    val faceCenterOffsetRatio: Float = 0f,
    val eulerX: Float = 0f,
    val eulerY: Float = 0f,
    val eulerZ: Float = 0f,
    val leftEyeOpenProb: Float = 0.9f,
    val rightEyeOpenProb: Float = 0.9f,
    val blurScore: Float = 1.0f,
    val lumaScore: Float = 0.5f,
    val embedding: FloatArray? = null,
    val nowMs: Long = 0L,
    val wallMs: Long = 0L,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is FrameObservation) return false
        return trackingId == other.trackingId &&
            boundingBoxWidthPx == other.boundingBoxWidthPx &&
            nowMs == other.nowMs &&
            wallMs == other.wallMs &&
            embedding.contentEquals(other.embedding)
    }

    override fun hashCode(): Int {
        var result = trackingId
        result = 31 * result + boundingBoxWidthPx
        result = 31 * result + nowMs.hashCode()
        result = 31 * result + (embedding?.contentHashCode() ?: 0)
        return result
    }
}

sealed interface MatchResult {
    data object NoMatch : MatchResult

    data class Pending(
        val trackingId: Int,
        val hits: Int,
    ) : MatchResult

    data class Ambiguous(
        val bestScore: Float,
        val secondScore: Float,
    ) : MatchResult

    data class Match(
        val employeeId: String,
        val name: String,
        val score: Float,
        val marginOk: Boolean = true,
        val spokenName: String? = null,
    ) : MatchResult
}

@Serializable
data class PunchRecord(
    val logId: String,
    val employeeId: String,
    val employeeName: String,
    val type: PunchType,
    val deviceTimestampUtcMs: Long,
    val elapsedRealtimeMs: Long,
    val confidence: Float,
)

@Serializable
data class HeartbeatPayload(
    val schemaVersion: Int = 1,
    val deviceId: String,
    val appVersion: String,
    val lastSeenUtcMs: Long,
    val pendingCount: Int,
    val batteryPct: Int,
    val tempC: Float,
    val freeStorageMb: Long,
    val lastInferenceMs: Long,
    val degradedReason: String? = null,
)

fun interface MonotonicClock {
    fun nowMs(): Long
}

fun interface WallClock {
    fun nowMs(): Long
}

fun interface IdGenerator {
    fun nextUuid(): String
}
