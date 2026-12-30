package app.glancein.ui.admin

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.glancein.kiosk.domain.admin.EnrollmentAngle
import com.glancein.kiosk.domain.kiosk.HindiNameTransliterator
import com.glancein.kiosk.domain.model.Employee

private const val OVERLAY_ALPHA = 0.72f
private const val OVERLAY_CORNER_PERCENT = 50
private const val ARROW_BADGE_SIZE_DP = 96
private const val ARROW_CANVAS_SIZE_DP = 56
private const val STEP_DOT_SIZE_DP = 10

@Suppress("ComposableLambdaParameterNaming")
@Composable
fun AdminScreen(
    employees: List<Employee>,
    isPinVerified: Boolean,
    pinError: String?,
    enrollmentAngle: EnrollmentAngle?,
    enrollmentStatus: String?,
    onVerifyPin: (String) -> Unit,
    onStartEnrollment: (String) -> Unit,
    onDeleteEmployee: (String) -> Unit,
    onBackToKiosk: () -> Unit,
    modifier: Modifier = Modifier,
    pendingSyncCount: Int = 0,
    onSyncNow: () -> Unit = {},
    onCancelEnrollment: () -> Unit = {},
    onStartEnrollmentWithSpoken: ((String, String?) -> Unit)? = null,
    onPreviewVoice: ((String, String?) -> Unit)? = null,
    cameraPreview: @Composable () -> Unit = {},
) {
    if (isPinVerified && enrollmentAngle != null) {
        EnrollmentFullscreenSection(
            enrollmentAngle = enrollmentAngle,
            enrollmentStatus = enrollmentStatus,
            onCancelEnrollment = onCancelEnrollment,
            cameraPreview = cameraPreview,
            modifier = modifier,
        )
        return
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF050505))
            .statusBarsPadding()
            .padding(20.dp),
    ) {
        AdminHeader(onBackToKiosk = onBackToKiosk)

        if (!isPinVerified) {
            PinGateSection(pinError = pinError, onVerifyPin = onVerifyPin)
        } else {
            AdminDashboardList(
                pendingSyncCount = pendingSyncCount,
                onSyncNow = onSyncNow,
                enrollmentAngle = enrollmentAngle,
                enrollmentStatus = enrollmentStatus,
                employees = employees,
                onStartEnrollment = { name, spoken ->
                    if (onStartEnrollmentWithSpoken != null) {
                        onStartEnrollmentWithSpoken(name, spoken)
                    } else {
                        onStartEnrollment(name)
                    }
                },
                onPreviewVoice = onPreviewVoice,
                onDeleteEmployee = onDeleteEmployee,
            )
        }
    }
}

@Composable
private fun AdminDashboardList(
    pendingSyncCount: Int,
    onSyncNow: () -> Unit,
    enrollmentAngle: EnrollmentAngle?,
    enrollmentStatus: String?,
    employees: List<Employee>,
    onStartEnrollment: (String, String?) -> Unit,
    onPreviewVoice: ((String, String?) -> Unit)?,
    onDeleteEmployee: (String) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            SyncSection(
                pendingSyncCount = pendingSyncCount,
                onSyncNow = onSyncNow,
            )
        }
        item {
            Spacer(modifier = Modifier.height(8.dp))
            AddEmployeeSection(
                enrollmentAngle = enrollmentAngle,
                enrollmentStatus = enrollmentStatus,
                onStartEnrollment = onStartEnrollment,
                onPreviewVoice = onPreviewVoice,
            )
        }
        item {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Enrolled Employees (${employees.size})",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
        }
        items(employees, key = { it.id }) { emp ->
            EmployeeRowCard(
                emp = emp,
                onDeleteEmployee = onDeleteEmployee,
                onPreviewVoice = onPreviewVoice,
            )
        }
    }
}

@Composable
private fun EmployeeRowCard(
    emp: Employee,
    onDeleteEmployee: (String) -> Unit,
    onPreviewVoice: ((String, String?) -> Unit)? = null,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
        ),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.07f)),
        shape = RoundedCornerShape(12.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = emp.name,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "Voice: ${HindiNameTransliterator.resolveSpokenName(emp.name, emp.spokenName)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (onPreviewVoice != null) {
                    OutlinedButton(
                        onClick = { onPreviewVoice(emp.name, emp.spokenName) },
                    ) {
                        Text("Test")
                    }
                }
                OutlinedButton(
                    onClick = { onDeleteEmployee(emp.id) },
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = Color(0xFFF87171),
                    ),
                    border = BorderStroke(1.dp, Color(0xFFF87171).copy(alpha = 0.35f)),
                ) {
                    Text("Delete")
                }
            }
        }
    }
}

@Composable
private fun AdminHeader(onBackToKiosk: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "GlanceIn Admin",
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onBackground,
        )
        OutlinedButton(onClick = onBackToKiosk) {
            Text(text = "Back to Kiosk", maxLines = 1)
        }
    }
    Spacer(modifier = Modifier.height(16.dp))
}

@Composable
private fun SyncSection(
    pendingSyncCount: Int,
    onSyncNow: () -> Unit,
) {
    // Texts set colors explicitly: Compose's default LocalContentColor is black.
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "Sync",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Text(
            text = "Pending sync: $pendingSyncCount punch(es) queued on this device.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedButton(onClick = onSyncNow) {
            Text("Sync now")
        }
    }
}

@Composable
private fun PinGateSection(pinError: String?, onVerifyPin: (String) -> Unit) {
    val pinState = rememberTextFieldState()
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedSecureTextField(
            state = pinState,
            label = { Text("Enter Admin PIN") },
            textObfuscationMode = TextObfuscationMode.Hidden,
            modifier = Modifier.fillMaxWidth(),
        )
        if (pinError != null) {
            Text(pinError, color = Color(0xFFF87171))
        }
        Button(
            onClick = { onVerifyPin(pinState.text.toString()) },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("Unlock Admin Panel")
        }
    }
}

@Composable
private fun AddEmployeeSection(
    enrollmentAngle: EnrollmentAngle?,
    enrollmentStatus: String?,
    onStartEnrollment: (String, String?) -> Unit,
    onPreviewVoice: ((String, String?) -> Unit)? = null,
) {
    var name by remember { mutableStateOf("") }
    var spokenName by remember { mutableStateOf("") }
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val resolvedPreview = remember(name, spokenName) {
        if (name.isNotBlank()) HindiNameTransliterator.resolveSpokenName(name, spokenName) else ""
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text("New Employee Name") },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("input_employee_name"),
        )
        OutlinedTextField(
            value = spokenName,
            onValueChange = { spokenName = it },
            label = { Text("Spoken Name (Optional Devanagari)") },
            supportingText = if (resolvedPreview.isNotEmpty()) {
                { Text("Voice preview: $resolvedPreview") }
            } else {
                null
            },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("input_spoken_name"),
        )
        AddEmployeeActions(
            canEnroll = name.isNotBlank() && enrollmentAngle == null,
            canTest = name.isNotBlank(),
            isCapturing = enrollmentAngle != null,
            onEnroll = {
                focusManager.clearFocus()
                keyboardController?.hide()
                onStartEnrollment(name.trim(), spokenName.trim().takeIf { it.isNotEmpty() })
                name = ""
                spokenName = ""
            },
            onPreview = onPreviewVoice?.let { preview ->
                { preview(name.trim(), spokenName.trim().takeIf { it.isNotEmpty() }) }
            },
        )
        if (enrollmentStatus != null) {
            Text(
                text = enrollmentStatus,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
        }
    }
}

@Composable
private fun AddEmployeeActions(
    canEnroll: Boolean,
    canTest: Boolean,
    isCapturing: Boolean,
    onEnroll: () -> Unit,
    onPreview: (() -> Unit)?,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Button(
            onClick = onEnroll,
            enabled = canEnroll,
            modifier = Modifier
                .weight(1f)
                .testTag("btn_add_employee"),
        ) {
            Text(if (isCapturing) "Capturing..." else "Add Employee (5-Angle Scan)")
        }
        if (onPreview != null) {
            OutlinedButton(onClick = onPreview, enabled = canTest) {
                Text("Test")
            }
        }
    }
}

@Suppress("ComposableLambdaParameterNaming")
@Composable
private fun EnrollmentFullscreenSection(
    enrollmentAngle: EnrollmentAngle,
    enrollmentStatus: String?,
    onCancelEnrollment: () -> Unit,
    modifier: Modifier = Modifier,
    cameraPreview: @Composable () -> Unit = {},
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF050505))
            .testTag("enrollment_fullscreen"),
    ) {
        cameraPreview()
        EnrollmentFaceGuide(modifier = Modifier.fillMaxSize())
        EnrollmentTopBar(
            enrollmentAngle = enrollmentAngle,
            onCancelEnrollment = onCancelEnrollment,
            modifier = Modifier.align(Alignment.TopCenter),
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(top = 76.dp, bottom = 84.dp),
        ) {
            EnrollmentDirectionArrow(
                angle = enrollmentAngle,
                modifier = Modifier.align(arrowAlignmentFor(enrollmentAngle)),
            )
        }
        if (!enrollmentStatus.isNullOrBlank()) {
            Surface(
                shape = RoundedCornerShape(OVERLAY_CORNER_PERCENT),
                color = Color.Black.copy(alpha = OVERLAY_ALPHA),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f)),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 28.dp, start = 20.dp, end = 20.dp),
            ) {
                Text(
                    text = enrollmentStatus,
                    color = Color.White,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
                )
            }
        }
    }
}

@Composable
private fun EnrollmentTopBar(
    enrollmentAngle: EnrollmentAngle,
    onCancelEnrollment: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(
            shape = RoundedCornerShape(OVERLAY_CORNER_PERCENT),
            color = Color.Black.copy(alpha = OVERLAY_ALPHA),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f)),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                EnrollmentAngle.entries.forEachIndexed { index, _ ->
                    val isDone = index < enrollmentAngle.ordinal
                    val isCurrent = index == enrollmentAngle.ordinal
                    Box(
                        modifier = Modifier
                            .size(STEP_DOT_SIZE_DP.dp)
                            .background(
                                color = when {
                                    isCurrent -> Color(0xFF10B981)
                                    isDone -> Color(0xFF34D399).copy(alpha = 0.65f)
                                    else -> Color.White.copy(alpha = 0.25f)
                                },
                                shape = CircleShape,
                            ),
                    )
                }
            }
        }
        Surface(
            onClick = onCancelEnrollment,
            shape = RoundedCornerShape(OVERLAY_CORNER_PERCENT),
            color = Color.Black.copy(alpha = OVERLAY_ALPHA),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f)),
            modifier = Modifier.testTag("btn_cancel_enrollment"),
        ) {
            Text(
                text = "Cancel",
                color = Color.White,
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
    }
}

@Composable
private fun EnrollmentFaceGuide(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val ovalWidth = size.minDimension * 0.68f
        val ovalHeight = ovalWidth * 1.28f
        val topLeft = Offset(
            x = (size.width - ovalWidth) / 2f,
            y = (size.height - ovalHeight) / 2f,
        )
        drawOval(
            color = Color.White.copy(alpha = 0.35f),
            topLeft = topLeft,
            size = Size(ovalWidth, ovalHeight),
            style = Stroke(width = 3.dp.toPx()),
        )
    }
}

@Composable
private fun EnrollmentDirectionArrow(
    angle: EnrollmentAngle,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = CircleShape,
        color = Color.Black.copy(alpha = OVERLAY_ALPHA),
        border = BorderStroke(2.dp, Color(0xFF10B981)),
        modifier = modifier
            .padding(24.dp)
            .size(ARROW_BADGE_SIZE_DP.dp)
            .testTag("enrollment_arrow_${angle.name}"),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Canvas(modifier = Modifier.size(ARROW_CANVAS_SIZE_DP.dp)) {
                val stroke = Stroke(
                    width = 5.dp.toPx(),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                )
                val arrowColor = Color(0xFF10B981)
                if (angle == EnrollmentAngle.FRONT) {
                    drawCircle(
                        color = arrowColor,
                        radius = size.minDimension * 0.34f,
                        style = stroke,
                    )
                    drawCircle(
                        color = arrowColor,
                        radius = size.minDimension * 0.12f,
                    )
                } else {
                    val path = buildArrowPath(angle, size.width, size.height)
                    drawPath(path = path, color = arrowColor, style = stroke)
                }
            }
        }
    }
}

private fun arrowAlignmentFor(angle: EnrollmentAngle): Alignment =
    when (angle) {
        EnrollmentAngle.FRONT -> Alignment.Center
        // Front camera preview is mirrored, so LEFT/RIGHT head turns map to opposite screen sides.
        EnrollmentAngle.LEFT -> Alignment.CenterEnd
        EnrollmentAngle.RIGHT -> Alignment.CenterStart
        EnrollmentAngle.UP -> Alignment.TopCenter
        EnrollmentAngle.DOWN -> Alignment.BottomCenter
    }

private fun buildArrowPath(angle: EnrollmentAngle, width: Float, height: Float): Path {
    val cx = width / 2f
    val cy = height / 2f
    val pad = width * 0.15f
    val head = width * 0.26f
    return Path().apply {
        when (angle) {
            EnrollmentAngle.LEFT -> {
                moveTo(pad, cy)
                lineTo(width - pad, cy)
                moveTo(width - pad - head, cy - head)
                lineTo(width - pad, cy)
                lineTo(width - pad - head, cy + head)
            }
            EnrollmentAngle.RIGHT -> {
                moveTo(width - pad, cy)
                lineTo(pad, cy)
                moveTo(pad + head, cy - head)
                lineTo(pad, cy)
                lineTo(pad + head, cy + head)
            }
            EnrollmentAngle.UP -> {
                moveTo(cx, height - pad)
                lineTo(cx, pad)
                moveTo(cx - head, pad + head)
                lineTo(cx, pad)
                lineTo(cx + head, pad + head)
            }
            EnrollmentAngle.DOWN -> {
                moveTo(cx, pad)
                lineTo(cx, height - pad)
                moveTo(cx - head, height - pad - head)
                lineTo(cx, height - pad)
                lineTo(cx + head, height - pad - head)
            }
            EnrollmentAngle.FRONT -> Unit
        }
    }
}
