package app.glancein

import android.Manifest
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import app.glancein.data.local.EmployeeEntity
import app.glancein.data.local.OutboxPunchEntity
import app.glancein.data.ml.MlKitFaceAnalyzer
import app.glancein.data.sync.SyncWorker
import app.glancein.ui.admin.AdminScreen
import app.glancein.ui.kiosk.KioskScreenContent
import app.glancein.ui.kiosk.KioskUiModel
import com.glancein.kiosk.domain.admin.EnrollmentAngle
import com.glancein.kiosk.domain.admin.EnrollmentQualityGate
import com.glancein.kiosk.domain.admin.EnrollmentStepResult
import com.glancein.kiosk.domain.admin.QualityRejection
import com.glancein.kiosk.domain.kiosk.AnalysisProfile
import com.glancein.kiosk.domain.kiosk.CameraWatchdog
import com.glancein.kiosk.domain.kiosk.HindiNameTransliterator
import com.glancein.kiosk.domain.kiosk.KioskConfig
import com.glancein.kiosk.domain.kiosk.KioskEffect
import com.glancein.kiosk.domain.kiosk.KioskEvent
import com.glancein.kiosk.domain.kiosk.KioskState
import com.glancein.kiosk.domain.kiosk.KioskStateMachine
import com.glancein.kiosk.domain.kiosk.ThermalGuard
import com.glancein.kiosk.domain.kiosk.ThermalReading
import com.glancein.kiosk.domain.kiosk.WatchdogAction
import com.glancein.kiosk.domain.ml.LivenessStatus
import com.glancein.kiosk.domain.ml.PassiveLivenessChecker
import com.glancein.kiosk.domain.model.Employee
import com.glancein.kiosk.domain.model.FrameObservation
import com.glancein.kiosk.domain.model.PunchType
import com.glancein.kiosk.domain.security.FloatArrayCodec
import com.glancein.kiosk.domain.security.PinVerifyResult
import java.util.UUID
import java.util.concurrent.Executors
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

// Near-black developer-tool dark scheme (Vercel/Linear style): monochrome
// surfaces with a white primary, zinc text ramp, hairline outlines.
private val GlanceInDarkColors = darkColorScheme(
    primary = Color.White,
    onPrimary = Color.Black,
    primaryContainer = Color(0xFF27272A),
    onPrimaryContainer = Color(0xFFFAFAFA),
    secondary = Color(0xFFA1A1AA),
    onSecondary = Color.Black,
    background = Color(0xFF050505),
    onBackground = Color(0xFFF4F4F5),
    surface = Color(0xFF0A0A0B),
    onSurface = Color(0xFFF4F4F5),
    surfaceVariant = Color(0xFF131316),
    onSurfaceVariant = Color(0xFFA1A1AA),
    outline = Color(0xFF3F3F46),
    outlineVariant = Color(0xFF27272A),
    error = Color(0xFFF87171),
    onError = Color.Black,
    errorContainer = Color(0xFF450A0A),
    onErrorContainer = Color(0xFFFECACA),
)

class MainActivity : ComponentActivity() {
    private val container: AppContainer by lazy { (application as GlanceInApp).container }
    private val stateMachine: KioskStateMachine by lazy {
        KioskStateMachine(
            config = KioskConfig(punchCooldownMs = 15_000L),
            cooldownStore = container.prefs,
        )
    }
    private val livenessChecker = PassiveLivenessChecker()
    private val thermalGuard = ThermalGuard()
    private val cameraWatchdog = CameraWatchdog()
    private val enrollmentGate = EnrollmentQualityGate()
    private val analysisExecutor = Executors.newSingleThreadExecutor()

    private var kioskUi by mutableStateOf(KioskUiModel())
    private var pendingSyncCount by mutableStateOf(0)
    private var isFrontCamera by mutableStateOf(true)
    private var showAdmin by mutableStateOf(false)
    private var pinVerified by mutableStateOf(false)
    private var pinError by mutableStateOf<String?>(null)
    private var employees by mutableStateOf<List<Employee>>(emptyList())
    private var enrollingName by mutableStateOf<String?>(null)
    private var enrollingSpokenName by mutableStateOf<String?>(null)
    private var enrollmentAngle by mutableStateOf<EnrollmentAngle?>(null)
    private var enrollmentStatus by mutableStateOf<String?>(null)
    private var analysisProfile by mutableStateOf(AnalysisProfile.NORMAL)
    private var suppressDetectionUntilMs: Long = 0L
    private var cameraProvider: ProcessCameraProvider? = null
    private var previewViewRef: PreviewView? = null

    private val cameraPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) bindCamera()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        kioskUi = kioskUi.copy(modelMissing = !container.embedder.isModelAvailable)
        ensureDefaultPinAndLoadEmployees()
        startLoops()

        setContent {
            MaterialTheme(colorScheme = GlanceInDarkColors) {
                // Back in Admin returns to the main screen; at the root the
                // system default applies (exits the app like any normal app).
                BackHandler(enabled = showAdmin) {
                    if (enrollingName != null) {
                        cancelEnrollment()
                    } else {
                        goBackToKiosk()
                    }
                }
                if (showAdmin) {
                    AdminScreen(
                        employees = employees,
                        isPinVerified = pinVerified,
                        pinError = pinError,
                        enrollmentAngle = enrollmentAngle,
                        enrollmentStatus = enrollmentStatus,
                        onVerifyPin = ::verifyAdminPin,
                        onStartEnrollment = { name -> startEnrollment(name, null) },
                        onDeleteEmployee = ::deleteEmployee,
                        onBackToKiosk = ::goBackToKiosk,
                        pendingSyncCount = pendingSyncCount,
                        onSyncNow = {
                            lifecycleScope.launch {
                                container.syncRunner.flushOnce()
                                SyncWorker.enqueueImmediateSync(applicationContext)
                                pendingSyncCount = container.database.outboxDao().getPendingCount()
                            }
                        },
                        onCancelEnrollment = ::cancelEnrollment,
                        onStartEnrollmentWithSpoken = ::startEnrollment,
                        onPreviewVoice = ::previewEmployeeVoice,
                        cameraPreview = {
                            AndroidView(
                                factory = ::createCameraPreviewView,
                                modifier = Modifier.fillMaxSize(),
                            )
                        },
                    )
                } else {
                    KioskScreenContent(
                        ui = kioskUi,
                        onClockIn = { onPunchButton(PunchType.IN) },
                        onClockOut = { onPunchButton(PunchType.OUT) },
                        onAdminLongPress = { showAdmin = true },
                        isFrontCamera = isFrontCamera,
                        onToggleCamera = {
                            isFrontCamera = !isFrontCamera
                            bindCamera()
                        },
                        content = {
                            AndroidView(factory = ::createCameraPreviewView)
                        },
                    )
                }
            }
        }
    }

    private fun createCameraPreviewView(ctx: android.content.Context): PreviewView =
        PreviewView(ctx).also { pv ->
            previewViewRef = pv
            requestCameraIfNeeded()
        }

    private fun ensureDefaultPinAndLoadEmployees() {
        lifecycleScope.launch {
            if (container.prefs.getAdminPinHash() == null) {
                container.prefs.setAdminPinHash(container.pinHasher.hash("0000"))
            }
            employees = container.loadActiveEmployees()
        }
    }

    private fun goBackToKiosk() {
        showAdmin = false
        pinVerified = false
        enrollingName = null
        enrollingSpokenName = null
        enrollmentAngle = null
        enrollmentGate.reset()
    }

    private fun startLoops() {
        lifecycleScope.launch {
            while (isActive) {
                delay(1_000L)
                val now = container.monotonicClock.nowMs()
                val wall = container.wallClock.nowMs()
                val transition = stateMachine.reduce(kioskUi.state, KioskEvent.Tick(now, wall))
                applyTransition(transition)

                val reading = readThermal(now)
                analysisProfile = thermalGuard.evaluate(reading)
                val action = cameraWatchdog.onTick(
                    nowMs = now,
                    isLocked = kioskUi.state is KioskState.Locked,
                    isPaused = analysisProfile == AnalysisProfile.PAUSED,
                )
                if (action is WatchdogAction.Rebind) {
                    bindCamera()
                }
            }
        }

        lifecycleScope.launch {
            while (isActive) {
                delay(60_000L)
                container.syncRunner.flushOnce()
            }
        }
    }

    private fun readThermal(nowMs: Long): ThermalReading {
        val batteryIntent = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val tenthsC = batteryIntent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 300) ?: 300
        val tempC = tenthsC / 10f
        val status = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            getSystemService(PowerManager::class.java)?.currentThermalStatus
        } else {
            null
        }
        return ThermalReading(Build.VERSION.SDK_INT, status, tempC, nowMs)
    }

    private fun requestCameraIfNeeded() {
        val granted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.CAMERA,
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            bindCamera()
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    private fun bindCamera() {
        val previewView = previewViewRef ?: return
        val hasCameraPermission = ContextCompat.checkSelfPermission(
            this,
            android.Manifest.permission.CAMERA,
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        if (!hasCameraPermission) return
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener(
            {
                runCatching {
                    val provider = future.get()
                    cameraProvider = provider
                    val preview = Preview.Builder().build().apply {
                        surfaceProvider = previewView.surfaceProvider
                    }
                    val analysis = ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build()
                        .apply {
                            setAnalyzer(
                                analysisExecutor,
                                MlKitFaceAnalyzer(
                                    embedder = container.embedder,
                                    shouldRunEmbedder = {
                                        container.embedder.isModelAvailable &&
                                            analysisProfile != AnalysisProfile.PAUSED &&
                                            container.monotonicClock.nowMs() >= suppressDetectionUntilMs &&
                                            (showAdmin && enrollingName != null || livenessChecker.progress >= 0.5f)
                                    },
                                    onObservation = ::handleCameraObservation,
                                ),
                            )
                        }
                    provider.unbindAll()
                    val preferred = if (isFrontCamera) {
                        CameraSelector.DEFAULT_FRONT_CAMERA
                    } else {
                        CameraSelector.DEFAULT_BACK_CAMERA
                    }
                    val fallback = if (isFrontCamera) {
                        CameraSelector.DEFAULT_BACK_CAMERA
                    } else {
                        CameraSelector.DEFAULT_FRONT_CAMERA
                    }
                    val selector = if (provider.hasCamera(preferred)) preferred else fallback
                    provider.bindToLifecycle(
                        this,
                        selector,
                        preview,
                        analysis,
                    )
                }.fold(
                    onSuccess = {},
                    onFailure = { /* Camera stall watchdog handles rebind */ },
                )
            },
            ContextCompat.getMainExecutor(this),
        )
    }

    private fun handleCameraObservation(faceCount: Int, observation: FrameObservation?, inferenceMs: Long) {
        val now = container.monotonicClock.nowMs()
        cameraWatchdog.onFrame(now)
        if (showAdmin && enrollingName != null) {
            handleEnrollmentFrame(faceCount, observation)
            return
        }
        if (now < suppressDetectionUntilMs) {
            livenessChecker.reset()
            container.faceMatcher.resetVotes()
            kioskUi = kioskUi.copy(livenessProgress = 0f, statusHint = "Look at the camera")
            return
        }
        if (faceCount == 0 || observation == null) {
            livenessChecker.reset()
            val t = stateMachine.reduce(kioskUi.state, KioskEvent.FaceLost(now))
            val suffix = if (inferenceMs > 0L) " ($inferenceMs ms)" else ""
            kioskUi = kioskUi.copy(livenessProgress = 0f)
            applyTransition(t, "Look at the camera$suffix")
            return
        }
        val liveness = livenessChecker.evaluate(observation)
        if (liveness !is LivenessStatus.LivePassed || observation.embedding == null) {
            val hint = if (liveness is LivenessStatus.Rejected) liveness.reason else "Hold steady..."
            kioskUi = kioskUi.copy(
                statusHint = hint,
                livenessProgress = livenessChecker.progress,
            )
            return
        }
        kioskUi = kioskUi.copy(livenessProgress = 1f)
        val match = container.faceMatcher.evaluate(
            trackingId = observation.trackingId,
            liveEmbedding = observation.embedding!!,
            employees = employees,
        )
        val t = stateMachine.reduce(
            kioskUi.state,
            KioskEvent.FrameObserved(observation.trackingId, match, now, observation.wallMs),
        )
        applyTransition(t)
    }

    private fun handleEnrollmentFrame(faceCount: Int, observation: FrameObservation?) {
        val result = enrollmentGate.processFrame(faceCount, observation, employees)
        when (result) {
            is EnrollmentStepResult.Rejected -> {
                if (result.reason == QualityRejection.NOT_SAME_PERSON ||
                    result.reason == QualityRejection.DUPLICATE_EMPLOYEE ||
                    result.reason == QualityRejection.TIMEOUT
                ) {
                    enrollmentAngle = EnrollmentAngle.FRONT
                }
                enrollmentStatus = "Adjust: ${result.reason.name}"
            }
            is EnrollmentStepResult.Qualifying -> {
                enrollmentAngle = result.angle
                enrollmentStatus = "Hold steady (${result.consecutiveHits}/3)"
            }
            is EnrollmentStepResult.AngleCaptured -> {
                enrollmentAngle = result.nextAngle
                enrollmentStatus = "Captured (${result.angle.ordinal + 1}/${EnrollmentAngle.entries.size})"
            }
            is EnrollmentStepResult.Completed -> {
                enrollingName?.let { saveNewEmployee(it, result.embeddings, enrollingSpokenName) }
            }
        }
    }

    private fun saveNewEmployee(
        name: String,
        embeddings: List<FloatArray>,
        spokenName: String?,
    ) {
        lifecycleScope.launch {
            val id = UUID.randomUUID().toString()
            val flat = FloatArray(embeddings.size * embeddings.first().size)
            var offset = 0
            for (vec in embeddings) {
                vec.copyInto(flat, offset)
                offset += vec.size
            }
            val encrypted = container.cipher.encrypt(FloatArrayCodec.toByteArray(flat), id.toByteArray())
            container.database.employeeDao().upsert(
                EmployeeEntity(
                    id = id,
                    employeeCode = id.take(8),
                    name = name,
                    encryptedEmbeddingsBlob = encrypted,
                    embeddingCount = embeddings.size,
                    modelVersion = container.embedder.modelVersion,
                    createdAtUtcMs = container.wallClock.nowMs(),
                    spokenName = spokenName,
                ),
            )
            employees = container.loadActiveEmployees()
            suppressDetectionUntilMs = container.monotonicClock.nowMs() + POST_ENROLL_DETECTION_COOLDOWN_MS
            livenessChecker.reset()
            container.faceMatcher.resetVotes()
            enrollingName = null
            enrollingSpokenName = null
            enrollmentAngle = null
            enrollmentStatus = "Enrolled $name"
        }
    }

    private fun onPunchButton(type: PunchType) {
        val t = stateMachine.reduce(
            kioskUi.state,
            KioskEvent.ButtonPressed(
                type = type,
                nowMs = container.monotonicClock.nowMs(),
                wallMs = container.wallClock.nowMs(),
            ),
        )
        applyTransition(t)
    }

    private fun applyTransition(transition: com.glancein.kiosk.domain.kiosk.Transition, overrideHint: String? = null) {
        kioskUi = kioskUi.copy(
            state = transition.state,
            statusHint = overrideHint ?: when (val nextState = transition.state) {
                is KioskState.Locked -> {
                    if (nextState.lastPunchType == PunchType.IN) {
                        "Tap Check Out"
                    } else {
                        "Tap Check In"
                    }
                }
                is KioskState.Confirmed -> "Recorded!"
                is KioskState.CooldownNotice -> "Cooldown active"
                else -> "Look at the camera"
            },
        )
        for (effect in transition.effects) {
            when (effect) {
                is KioskEffect.Speak -> {
                    container.audioFeedback.speakConfirmation(effect.text, effect.fallbackText)
                }
                is KioskEffect.EnqueuePunch -> {
                    lifecycleScope.launch {
                        container.database.outboxDao().enqueue(
                            OutboxPunchEntity(
                                logId = effect.punch.logId,
                                employeeId = effect.punch.employeeId,
                                employeeName = effect.punch.employeeName,
                                punchType = effect.punch.type.name,
                                deviceTimestampUtcMs = effect.punch.deviceTimestampUtcMs,
                                elapsedRealtimeMs = effect.punch.elapsedRealtimeMs,
                                confidence = effect.punch.confidence,
                                syncStatus = "PENDING",
                            ),
                        )
                        container.syncRunner.flushOnce()
                        // Backstop: if this process dies before the flush above
                        // lands (or the device is offline), WorkManager runs the
                        // queued punch as soon as connectivity returns.
                        SyncWorker.enqueueImmediateSync(applicationContext)
                        pendingSyncCount = container.database.outboxDao().getPendingCount()
                    }
                }
                is KioskEffect.PersistCooldown -> Unit
            }
        }
    }

    private fun verifyAdminPin(pin: String) {
        lifecycleScope.launch {
            val hash = container.prefs.getAdminPinHash()
            if (hash != null) {
                when (val res = container.pinHasher.verify(pin, hash)) {
                    PinVerifyResult.Success -> {
                        pinVerified = true
                        pinError = null
                    }
                    is PinVerifyResult.Invalid -> {
                        pinError = "Wrong PIN (${res.remainingAttempts} left)"
                    }
                    is PinVerifyResult.LockedOut -> {
                        pinError = "Locked out for ${res.retryAfterMs / 1000}s"
                    }
                }
            }
        }
    }

    private fun startEnrollment(name: String, spokenName: String? = null) {
        enrollingName = name
        enrollingSpokenName = spokenName?.trim()?.takeIf { it.isNotEmpty() }
        enrollmentAngle = EnrollmentAngle.FRONT
        enrollmentStatus = "Look straight at camera"
        enrollmentGate.reset()
    }

    private fun previewEmployeeVoice(name: String, spokenName: String?) {
        val spoken = HindiNameTransliterator.resolveSpokenName(name, spokenName)
        container.audioFeedback.speakConfirmation("$spoken, clocked in", "Clocked in, $name")
    }

    private fun cancelEnrollment() {
        enrollingName = null
        enrollingSpokenName = null
        enrollmentAngle = null
        enrollmentStatus = null
        enrollmentGate.reset()
    }

    private fun deleteEmployee(employeeId: String) {
        lifecycleScope.launch {
            container.database.employeeDao().softDelete(employeeId)
            employees = container.loadActiveEmployees()
        }
    }

    override fun onResume() {
        super.onResume()
        // Drain the offline queue promptly on every foreground return (covers
        // relaunch after force-stop/kill, when no background work could run),
        // and keep a CONNECTED-constraint job armed as the backstop.
        lifecycleScope.launch {
            container.syncRunner.flushOnce()
            SyncWorker.enqueueImmediateSync(applicationContext)
            pendingSyncCount = container.database.outboxDao().getPendingCount()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        cameraProvider?.unbindAll()
        analysisExecutor.shutdown()
    }

    private companion object {
        const val POST_ENROLL_DETECTION_COOLDOWN_MS = 3_000L
    }
}
