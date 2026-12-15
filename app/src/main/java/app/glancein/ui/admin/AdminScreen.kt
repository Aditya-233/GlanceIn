package app.glancein.ui.admin

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.unit.dp
import app.glancein.kiosk.KioskLockState
import com.glancein.kiosk.domain.admin.EnrollmentAngle
import com.glancein.kiosk.domain.model.Employee

private const val ENROLLMENT_PREVIEW_HEIGHT_DP = 220
private const val ENROLLMENT_PREVIEW_CORNER_DP = 16
private const val ENROLLMENT_PREVIEW_SPACING_DP = 12
private const val OVERLAY_ALPHA = 0.72f
private const val OVERLAY_CORNER_PERCENT = 50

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
    kioskLockState: KioskLockState = KioskLockState.NOT_LOCKED,
    onPinKioskNow: () -> Unit = {},
    onExitKiosk: () -> Unit = {},
    pendingSyncCount: Int = 0,
    onSyncNow: () -> Unit = {},
    cameraPreview: @Composable () -> Unit = {},
) {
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
            KioskLockSection(
                state = kioskLockState,
                pendingSyncCount = pendingSyncCount,
                onPinKioskNow = onPinKioskNow,
                onExitKiosk = onExitKiosk,
                onSyncNow = onSyncNow,
            )
            Spacer(modifier = Modifier.height(20.dp))
            if (enrollmentAngle != null) {
                EnrollmentPreviewSection(
                    enrollmentAngle = enrollmentAngle,
                    enrollmentStatus = enrollmentStatus,
                    cameraPreview = cameraPreview,
                )
            }
            AddEmployeeSection(
                enrollmentAngle = enrollmentAngle,
                enrollmentStatus = enrollmentStatus,
                onStartEnrollment = onStartEnrollment,
            )
            Spacer(modifier = Modifier.height(20.dp))
            EmployeeListSection(
                employees = employees,
                onDeleteEmployee = onDeleteEmployee,
            )
        }
    }
}

@Composable
private fun EmployeeListSection(
    employees: List<Employee>,
    onDeleteEmployee: (String) -> Unit,
) {
    Text(
        text = "Enrolled Employees (${employees.size})",
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onBackground,
    )
    Spacer(modifier = Modifier.height(8.dp))
    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(employees, key = { it.id }) { emp ->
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
                    Text(
                        text = emp.name,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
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

@Suppress("ComposableLambdaParameterNaming")
@Composable
private fun KioskLockSection(
    state: KioskLockState,
    pendingSyncCount: Int,
    onPinKioskNow: () -> Unit,
    onExitKiosk: () -> Unit,
    onSyncNow: () -> Unit,
) {
    // Texts set colors explicitly: Compose's default LocalContentColor is black.
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "Kiosk Lock",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Text(
            text = state.label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Text(
            text = "Pending sync: $pendingSyncCount punch(es) queued on this device.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onPinKioskNow) {
                Text("Lock Now")
            }
            OutlinedButton(
                onClick = onExitKiosk,
                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFF87171)),
                border = BorderStroke(1.dp, Color(0xFFF87171).copy(alpha = 0.35f)),
            ) {
                Text("Exit Kiosk")
            }
        }
        OutlinedButton(onClick = onSyncNow) {
            Text("Sync now")
        }
        Text(
            text = "Exit Kiosk leaves the app for maintenance (PIN already verified). " +
                "Relaunching GlanceIn re-locks it.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun PinGateSection(pinError: String?, onVerifyPin: (String) -> Unit) {
    val pinState = rememberTextFieldState()
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedSecureTextField(
            state = pinState,
            label = { Text("Enter Admin PIN (default: 0000)") },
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
    onStartEnrollment: (String) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text("New Employee Name") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Button(
            onClick = {
                if (name.isNotBlank()) {
                    focusManager.clearFocus()
                    keyboardController?.hide()
                    onStartEnrollment(name.trim())
                    name = ""
                }
            },
            enabled = name.isNotBlank() && enrollmentAngle == null,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                if (enrollmentAngle != null) {
                    "Capturing ${enrollmentAngle.name}..."
                } else {
                    "Add Employee (5-Angle Scan)"
                },
            )
        }
        if (enrollmentStatus != null) {
            Text(
                text = enrollmentStatus,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
        }
    }
}

@Suppress("ComposableLambdaParameterNaming")
@Composable
private fun EnrollmentPreviewSection(
    enrollmentAngle: EnrollmentAngle,
    enrollmentStatus: String?,
    cameraPreview: @Composable () -> Unit,
) {
    val totalSteps = EnrollmentAngle.entries.size
    val stepText = "Step ${enrollmentAngle.ordinal + 1}/$totalSteps: ${enrollmentAngle.name}"
    val label = if (enrollmentStatus.isNullOrBlank()) stepText else "$stepText • $enrollmentStatus"
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(ENROLLMENT_PREVIEW_HEIGHT_DP.dp)
            .clip(RoundedCornerShape(ENROLLMENT_PREVIEW_CORNER_DP.dp)),
    ) {
        cameraPreview()
        Surface(
            shape = RoundedCornerShape(OVERLAY_CORNER_PERCENT),
            color = Color.Black.copy(alpha = OVERLAY_ALPHA),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(8.dp),
        ) {
            Text(
                text = label,
                color = Color.White,
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier
                    .background(Color.Transparent)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }
    }
    Spacer(modifier = Modifier.height(ENROLLMENT_PREVIEW_SPACING_DP.dp))
}
