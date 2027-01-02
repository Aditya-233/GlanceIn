package com.glancein.kiosk.domain.sync

import com.glancein.kiosk.domain.model.HeartbeatPayload
import com.glancein.kiosk.domain.model.PunchRecord
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

sealed interface UploadResult {
    data class Success(
        val serverTimestampUtcMs: Long,
    ) : UploadResult

    data class RetryableFailure(
        val reason: String,
    ) : UploadResult

    data class AuthFailure(
        val reason: String,
    ) : UploadResult
}

interface PunchUploader {
    suspend fun uploadPunch(punch: PunchRecord): UploadResult

    suspend fun sendHeartbeat(payload: HeartbeatPayload): UploadResult
}

object HeartbeatSerializer {
    private val json =
        Json {
            encodeDefaults = true
            prettyPrint = false
        }

    fun toJson(payload: HeartbeatPayload): String = json.encodeToString(payload)
}
