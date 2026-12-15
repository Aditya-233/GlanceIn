package app.glancein.data.sync

import com.glancein.kiosk.domain.model.HeartbeatPayload
import com.glancein.kiosk.domain.model.PunchRecord
import com.glancein.kiosk.domain.model.PunchType
import com.glancein.kiosk.domain.sync.PunchUploader
import com.glancein.kiosk.domain.sync.UploadResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

@Serializable
private data class AppsScriptPunchDto(
    val action: String = "punch",
    val secret: String,
    val logId: String,
    val employeeId: String,
    val employeeName: String,
    val type: PunchType,
    val deviceTimestampUtcMs: Long,
    val elapsedRealtimeMs: Long,
    val confidence: Float,
)

@Serializable
private data class AppsScriptHeartbeatDto(
    val action: String = "heartbeat",
    val secret: String,
    val payload: HeartbeatPayload,
)

@Serializable
private data class AppsScriptResponseDto(
    val status: String,
    val serverTimestampUtcMs: Long = 0L,
    val message: String? = null,
)

class AppsScriptPunchUploader(
    private val webhookUrlProvider: () -> String,
    private val secretProvider: () -> String,
    private val client: OkHttpClient = defaultClient(),
) : PunchUploader {
    private val json = Json { ignoreUnknownKeys = true }

    override suspend fun uploadPunch(punch: PunchRecord): UploadResult {
        val url = webhookUrlProvider().trim()
        if (url.isEmpty()) {
            return UploadResult.RetryableFailure("Webhook URL not configured")
        }
        val bodyJson = json.encodeToString(
            AppsScriptPunchDto(
                secret = secretProvider(),
                logId = punch.logId,
                employeeId = punch.employeeId,
                employeeName = punch.employeeName,
                type = punch.type,
                deviceTimestampUtcMs = punch.deviceTimestampUtcMs,
                elapsedRealtimeMs = punch.elapsedRealtimeMs,
                confidence = punch.confidence,
            ),
        )
        return postJson(url, bodyJson)
    }

    override suspend fun sendHeartbeat(payload: HeartbeatPayload): UploadResult {
        val url = webhookUrlProvider().trim()
        if (url.isEmpty()) {
            return UploadResult.RetryableFailure("Webhook URL not configured")
        }
        val bodyJson = json.encodeToString(
            AppsScriptHeartbeatDto(
                secret = secretProvider(),
                payload = payload,
            ),
        )
        return postJson(url, bodyJson)
    }

    private suspend fun postJson(
        url: String,
        bodyJson: String,
    ): UploadResult = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(url)
            .post(bodyJson.toRequestBody(JSON_MEDIA_TYPE))
            .build()
        try {
            client.newCall(request).execute().use { response ->
                when (response.code) {
                    in 200..299 -> {
                        val text = response.body.string()
                        val parsed = runCatching {
                            json.decodeFromString<AppsScriptResponseDto>(text)
                        }.getOrNull()
                        if (parsed?.status == "unauthorized") {
                            UploadResult.AuthFailure(parsed.message ?: "Unauthorized")
                        } else {
                            UploadResult.Success(parsed?.serverTimestampUtcMs ?: 0L)
                        }
                    }
                    401, 403 -> UploadResult.AuthFailure("HTTP ${response.code}")
                    else -> UploadResult.RetryableFailure("HTTP ${response.code}")
                }
            }
        } catch (ex: IOException) {
            UploadResult.RetryableFailure(ex.message ?: "Network error")
        }
    }

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        fun defaultClient(): OkHttpClient =
            OkHttpClient.Builder()
                .followRedirects(true)
                .followSslRedirects(true)
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(20, TimeUnit.SECONDS)
                .build()
    }
}
