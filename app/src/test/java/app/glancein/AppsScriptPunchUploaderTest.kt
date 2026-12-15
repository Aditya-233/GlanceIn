package app.glancein

import app.glancein.data.sync.AppsScriptPunchUploader
import com.glancein.kiosk.domain.model.PunchRecord
import com.glancein.kiosk.domain.model.PunchType
import com.glancein.kiosk.domain.sync.UploadResult
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class AppsScriptPunchUploaderTest {
    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.close()
    }

    @Test
    fun followsAppsScript302RedirectAndParsesSuccess() = runTest {
        server.enqueue(
            MockResponse.Builder()
                .code(302)
                .addHeader("Location", server.url("/exec-redirect").toString())
                .build(),
        )
        server.enqueue(
            MockResponse.Builder()
                .code(200)
                .body("""{"status":"ok","serverTimestampUtcMs":1700000005000}""")
                .build(),
        )

        val uploader = AppsScriptPunchUploader(
            webhookUrlProvider = { server.url("/exec").toString() },
            secretProvider = { "secret-123" },
        )
        val result = uploader.uploadPunch(
            PunchRecord(
                logId = "log-1",
                employeeId = "e1",
                employeeName = "Rahul",
                type = PunchType.IN,
                deviceTimestampUtcMs = 1700000000000L,
                elapsedRealtimeMs = 5000L,
                confidence = 0.92f,
            ),
        )
        assertEquals(UploadResult.Success(1700000005000L), result)
    }

    @Test
    fun handlesUnauthorizedAndServerErrors() = runTest {
        server.enqueue(MockResponse.Builder().code(403).build())
        val uploader = AppsScriptPunchUploader(
            webhookUrlProvider = { server.url("/exec").toString() },
            secretProvider = { "wrong" },
        )
        val authRes = uploader.uploadPunch(
            PunchRecord("l2", "e1", "Rahul", PunchType.OUT, 100L, 10L, 0.9f),
        )
        assertTrue(authRes is UploadResult.AuthFailure)

        server.enqueue(MockResponse.Builder().code(500).build())
        val retryRes = uploader.uploadPunch(
            PunchRecord("l3", "e1", "Rahul", PunchType.OUT, 200L, 20L, 0.9f),
        )
        assertTrue(retryRes is UploadResult.RetryableFailure)
    }
}
