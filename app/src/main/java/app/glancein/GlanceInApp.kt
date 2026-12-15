package app.glancein

import android.app.Application
import app.glancein.data.crypto.AndroidKeystoreCipher
import app.glancein.data.local.DataStorePrefs
import app.glancein.data.local.EmployeeEntity
import app.glancein.data.local.GlanceInDatabase
import app.glancein.data.ml.LiteRtFaceEmbedder
import app.glancein.data.sync.AppsScriptPunchUploader
import app.glancein.data.sync.OutboxSyncRunner
import app.glancein.data.sync.SyncWorker
import app.glancein.kiosk.AudioFeedback
import com.glancein.kiosk.domain.ml.FaceMatcher
import com.glancein.kiosk.domain.model.Employee
import com.glancein.kiosk.domain.model.MonotonicClock
import com.glancein.kiosk.domain.model.WallClock
import com.glancein.kiosk.domain.security.FloatArrayCodec
import com.glancein.kiosk.domain.security.PinHasher
import kotlinx.coroutines.runBlocking

class AppContainer(application: Application) {
    val monotonicClock = MonotonicClock { android.os.SystemClock.elapsedRealtime() }
    val wallClock = WallClock { java.time.Instant.now().toEpochMilli() }
    val database = GlanceInDatabase.create(application)
    val prefs = DataStorePrefs(application)
    val cipher = AndroidKeystoreCipher()
    val pinHasher = PinHasher(monotonicClock)
    val embedder = LiteRtFaceEmbedder(application)
    val faceMatcher = FaceMatcher()
    val audioFeedback = AudioFeedback(application)

    val uploader = AppsScriptPunchUploader(
        webhookUrlProvider = { runBlocking { prefs.getWebhookUrl() }.ifBlank { DEFAULT_WEBHOOK_URL } },
        secretProvider = { runBlocking { prefs.getWebhookSecret() } },
    )
    val syncRunner = OutboxSyncRunner(database.outboxDao(), uploader)

    suspend fun loadActiveEmployees(): List<Employee> =
        database.employeeDao().getActiveEmployees().mapNotNull { entity ->
            decryptEmployee(entity)
        }

    private fun decryptEmployee(entity: EmployeeEntity): Employee? = runCatching {
        val plain = cipher.decrypt(entity.encryptedEmbeddingsBlob, entity.id.toByteArray())
        val allFloats = FloatArrayCodec.toFloatArray(plain)
        val dim = if (entity.embeddingCount > 0) allFloats.size / entity.embeddingCount else 192
        val vectors = List(entity.embeddingCount) { idx ->
            allFloats.copyOfRange(idx * dim, (idx + 1) * dim)
        }
        Employee(
            id = entity.id,
            employeeCode = entity.employeeCode,
            name = entity.name,
            embeddings = vectors,
            modelVersion = entity.modelVersion,
            isActive = entity.isActive,
        )
    }.getOrNull()
    private companion object {
        const val DEFAULT_WEBHOOK_URL =
            "https://script.google.com/macros/s/" +
                "AKfycbygTr32tsGQwKNJS5g-SEkiFarEkkn00ym75xolCGdROm8AnBFM98v3YXjcRMAOtkIOOw/exec"
    }
}

class GlanceInApp : Application() {
    val container: AppContainer by lazy { AppContainer(this) }

    override fun onCreate() {
        super.onCreate()
        container.let { /* Eagerly initialize AppContainer */ }
        SyncWorker.schedulePeriodic(this)
    }
}
