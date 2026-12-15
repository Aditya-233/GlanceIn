package app.glancein

import android.Manifest
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import app.glancein.data.local.EmployeeEntity
import app.glancein.data.local.OutboxPunchEntity
import app.glancein.data.ml.MlKitFaceAnalyzer
import app.glancein.data.sync.SyncWorker
import app.glancein.kiosk.KioskLockController
import app.glancein.kiosk.KioskLockPolicies
import app.glancein.kiosk.KioskLockState
import app.glancein.ui.admin.AdminScreen
import app.glancein.ui.kiosk.KioskScreenContent
import app.glancein.ui.kiosk.KioskUiModel
import com.glancein.kiosk.domain.admin.EnrollmentAngle
import com.glancein.kiosk.domain.admin.EnrollmentQualityGate
import com.glancein.kiosk.domain.admin.EnrollmentStepResult
import com.glancein.kiosk.domain.admin.QualityRejection
import com.glancein.kiosk.domain.kiosk.AnalysisProfile
import com.glancein.kiosk.domain.kiosk.CameraWatchdog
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

    private val kioskLockController = KioskLockController()
    private var allowLeaveKiosk = false
    private var cameraPermissionRequested = false

    private var kioskUi by mutableStateOf(KioskUiModel())
    private var kioskLockState by mutableStateOf(KioskLockState.NOT_LOCKED)
    private var pendingSyncCount by mutableStateOf(0)
    private var showAdmin by mutableStateOf(false)
    private var pinVerified by mutableStateOf(false)
    private var pinError by mutableStateOf<String?>(null)
    private var employees by mutableStateOf<List<Employee>>(emptyList())
    private var enrollingName by mutableStateOf<String?>(null)
    private var enrollmentAngle by mutableStateOf<EnrollmentAngle?>(null)
    private var enrollmentStatus by mutableStateOf<String?>(null)
    private var analysisProfile by mutableStateOf(AnalysisProfile.NORMAL)
    private var cameraProvider: ProcessCameraProvider? = null
    private var previewViewRef: PreviewView? = null

    private val cameraPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        cameraPermissionRequested = false
        if (granted) bindCamera()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        // Note: hideSystemBars is applied in onResume/onWindowFocusChanged, not
        // here: window.insetsController NPEs in onCreate on API 30 before the
        // DecorView exists (verified on device; see KioskLockController).
        kioskUi = kioskUi.copy(modelMissing = !container.embedder.isModelAvailable)
        ensureDefaultPinAndLoadEmployees()
        startLoops()

        setContent {
            MaterialTheme(colorScheme = GlanceInDarkColors) {
                // Back never leaves the kiosk: in Admin it returns to the kiosk
                // screen (re-locking); at the kiosk root it is swallowed instead
                // of finishing the activity back to the home screen.
                BackHandler {
                    if (showAdmin) goBackToKiosk()
                }
                if (showAdmin) {
                    AdminScreen(
                        employees = employees,
                        isPinVerified = pinVerified,
                        pinError = pinError,
                        enrollmentAngle = enrollmentAngle,
                        enrollmentStatus = enrollmentStatus,
                        onVerifyPin = ::verifyAdminPin,
                        onStartEnrollment = ::startEnrollment,
                        onDeleteEmployee = ::deleteEmployee,
                        onBackToKiosk = ::goBackToKiosk,
                        kioskLockState = kioskLockState,
                        onPinKioskNow = { kioskLockState = kioskLockController.tryEnter(this, forcePrompt = true) },
                        onExitKiosk = {
                            // PIN-gated escape hatch (Admin is PIN-verified):
                            // release lock task and finish for maintenance.
                            // Relaunching the app re-enters the kiosk lock.
                            allowLeaveKiosk = true
                            kioskLockController.exit(this)
                            kioskLockState = kioskLockController.state(this)
                            finish()
                        },
                        pendingSyncCount = pendingSyncCount,
                        onSyncNow = {
                            lifecycleScope.launch {
                                container.syncRunner.flushOnce()
                                SyncWorker.enqueueImmediateSync(applicationContext)
                                pendingSyncCount = container.database.outboxDao().getPendingCount()
                            }
                        },
                        cameraPreview = {
                            AndroidView(factory = ::createCameraPreviewView)
                        },
                    )
                } else {
                    KioskScreenContent(
                        ui = kioskUi,
                        onClockIn = { onPunchButton(PunchType.IN) },
                        onClockOut = { onPunchButton(PunchType.OUT) },
                        onAdminLongPress = { showAdmin = true },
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
        enrollmentAngle = null
        enrollmentGate.reset()
        if (!allowLeaveKiosk) {
            kioskLockState = kioskLockController.tryEnter(this, forcePrompt = true)
        }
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
            cameraPermissionRequested = true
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
                                            (showAdmin && enrollingName != null || livenessChecker.progress >= 0.5f)
                                    },
                                    onObservation = ::handleCameraObservation,
                                ),
                            )
                        }
                    provider.unbindAll()
                    provider.bindToLifecycle(
                        this,
                        CameraSelector.DEFAULT_FRONT_CAMERA,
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
                enrollmentStatus = "Hold ${result.angle.name} (${result.consecutiveHits}/3)"
            }
            is EnrollmentStepResult.AngleCaptured -> {
                enrollmentAngle = result.nextAngle
                enrollmentStatus = "Captured ${result.angle.name}"
            }
            is EnrollmentStepResult.Completed -> {
                enrollingName?.let { saveNewEmployee(it, result.embeddings) }
            }
        }
    }

    private fun saveNewEmployee(name: String, embeddings: List<FloatArray>) {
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
                ),
            )
            employees = container.loadActiveEmployees()
            enrollingName = null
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
                        "Tap Clock Out"
                    } else {
                        "Tap Clock In"
                    }
                }
                is KioskState.Confirmed -> "Recorded!"
                is KioskState.CooldownNotice -> "Cooldown active"
                else -> "Look at the camera"
            },
        )
        for (effect in transition.effects) {
            when (effect) {
                is KioskEffect.Speak -> container.audioFeedback.speakConfirmation(effect.text)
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

    private fun startEnrollment(name: String) {
        enrollingName = name
        enrollmentAngle = EnrollmentAngle.FRONT
        enrollmentStatus = "Look straight at camera"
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
        kioskLockController.hideSystemBars(this)
        // Drain the offline queue promptly on every foreground return (covers
        // relaunch after force-stop/kill, when no background work could run),
        // and keep a CONNECTED-constraint job armed as the backstop.
        lifecycleScope.launch {
            container.syncRunner.flushOnce()
            SyncWorker.enqueueImmediateSync(applicationContext)
            pendingSyncCount = container.database.outboxDao().getPendingCount()
        }
        if (!allowLeaveKiosk) {
            // Device Owner re-locks silently on every resume; the screen-pinning
            // prompt is guarded inside the controller so it only shows once.
            kioskLockState = kioskLockController.tryEnter(
                this,
                forcePrompt = KioskLockPolicies.isDeviceOwner(this),
            )
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) kioskLockController.hideSystemBars(this)
    }

    /**
     * Soft deterrent for the not-yet-pinned path: Home / Recents pressed while
     * GlanceIn is not in lock task mode immediately brings GlanceIn back to the
     * front. Once pinned / Device-Owned the system blocks leaving, so this is
     * a no-op; the PIN-gated Exit Kiosk in Admin remains the way out.
     */
    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (allowLeaveKiosk || cameraPermissionRequested) return
        if (kioskLockController.isLocked(this)) return
        runCatching {
            startActivity(
                Intent(this, MainActivity::class.java).addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT,
                ),
            )
        }.fold(
            onSuccess = {},
            onFailure = { /* Relaunch failed; the system move already took effect */ },
        )
    }

    override fun onDestroy() {
        super.onDestroy()
        cameraProvider?.unbindAll()
        analysisExecutor.shutdown()
    }
}
