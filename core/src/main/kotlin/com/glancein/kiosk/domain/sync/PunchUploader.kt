package com.glancein.kiosk.domain.sync

import com.glancein.kiosk.domain.model.PunchRecord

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
}
