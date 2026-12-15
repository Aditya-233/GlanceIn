package app.glancein.ui.kiosk

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glancein.kiosk.domain.kiosk.KioskState
import com.glancein.kiosk.domain.model.PunchType

data class KioskUiModel(
    val state: KioskState = KioskState.Idle,
    val statusHint: String = "Look at the camera",
    val modelMissing: Boolean = false,
    val livenessProgress: Float = 0f,
)

@Composable
fun KioskScreenContent(
    ui: KioskUiModel,
    onClockIn: () -> Unit,
    onClockOut: () -> Unit,
    onAdminLongPress: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit = {},
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        content()

        FaceOvalOverlay(
            isMatch = ui.state is KioskState.Locked || ui.state is KioskState.Confirmed,
            progress = ui.livenessProgress,
            modifier = Modifier.fillMaxSize(),
        )

        // Hidden Admin entry: long-press top-right corner
        AdminHotspot(
            onAdminLongPress = onAdminLongPress,
            modifier = Modifier.align(Alignment.TopEnd),
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            StatusPill(
                text = if (ui.modelMissing) {
                    "Model missing: bundle mobilefacenet.tflite"
                } else {
                    ui.statusHint
                },
                isHighlight = ui.state is KioskState.Locked || ui.state is KioskState.Confirmed,
                modifier = Modifier.pointerInput(Unit) {
                    detectTapGestures(onLongPress = { onAdminLongPress() })
                },
            )

            when (val state = ui.state) {
                is KioskState.Locked -> {
                    LockedConfirmationCard(
                        name = state.name,
                        lastPunchType = state.lastPunchType,
                        onClockIn = onClockIn,
                        onClockOut = onClockOut,
                    )
                }
                is KioskState.Confirmed -> {
                    ConfirmedBanner(name = state.name, type = state.type)
                }
                is KioskState.CooldownNotice -> {
                    CooldownBanner(
                        name = state.name,
                        remainingSec = (state.remainingMs / 1000L).coerceAtLeast(1L),
                    )
                }
                else -> Unit
            }
        }
    }
}

@Composable
private fun FaceOvalOverlay(
    isMatch: Boolean,
    progress: Float,
    modifier: Modifier = Modifier,
) {
    val ringColor = if (isMatch) Color(0xFF22C55E) else Color.White.copy(alpha = 0.45f)
    Canvas(modifier = modifier) {
        val ovalWidth = size.width * 0.62f
        val ovalHeight = ovalWidth * 1.32f
        val left = (size.width - ovalWidth) / 2f
        val top = (size.height - ovalHeight) / 2.4f
        drawOval(
            color = ringColor,
            topLeft = Offset(left, top),
            size = Size(ovalWidth, ovalHeight),
            style = Stroke(width = 6f),
        )
        val clamped = progress.coerceIn(0f, 1f)
        if (!isMatch && clamped > 0f) {
            drawArc(
                color = Color(0xFF22C55E),
                startAngle = -90f,
                sweepAngle = 360f * clamped,
                useCenter = false,
                topLeft = Offset(left, top),
                size = Size(ovalWidth, ovalHeight),
                style = Stroke(width = 10f),
            )
        }
    }
}

@Composable
private fun AdminHotspot(
    onAdminLongPress: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .statusBarsPadding()
            .size(72.dp)
            .testTag("admin_hotspot")
            .pointerInput(Unit) {
                detectTapGestures(onLongPress = { onAdminLongPress() })
            },
    ) {
        Surface(
            shape = RoundedCornerShape(50),
            color = Color.Black.copy(alpha = 0.45f),
            modifier = Modifier.align(Alignment.Center),
        ) {
            Text(
                text = "•••",
                color = Color.White,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }
    }
}

@Composable
private fun StatusPill(
    text: String,
    isHighlight: Boolean,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(50),
        color = if (isHighlight) Color(0xFF16A34A) else Color.Black.copy(alpha = 0.65f),
    ) {
        Text(
            text = text,
            color = Color.White,
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
        )
    }
}

@Composable
private fun LockedConfirmationCard(
    name: String,
    lastPunchType: PunchType?,
    onClockIn: () -> Unit,
    onClockOut: () -> Unit,
) {
    val isClockedIn = lastPunchType == PunchType.IN
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF111827)),
        shape = RoundedCornerShape(20.dp),
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = "Welcome, $name",
                color = Color.White,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
            )
            Spacer(modifier = Modifier.height(16.dp))
            if (isClockedIn) {
                Button(
                    onClick = onClockOut,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(64.dp)
                        .testTag("btn_clock_out"),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFDC2626)),
                ) {
                    Text("CLOCK OUT", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                }
            } else {
                Button(
                    onClick = onClockIn,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(64.dp)
                        .testTag("btn_clock_in"),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF16A34A)),
                ) {
                    Text("CLOCK IN", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun ConfirmedBanner(name: String, type: PunchType) {
    val label = if (type == PunchType.IN) "Clocked In" else "Clocked Out"
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = Color(0xFF16A34A),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = "$label — $name",
            color = Color.White,
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(20.dp),
        )
    }
}

@Composable
private fun CooldownBanner(name: String, remainingSec: Long) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = Color(0xFF1E293B),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("cooldown_banner"),
    ) {
        Text(
            text = "$name already punched — wait ${remainingSec}s",
            color = Color.White,
            fontSize = 18.sp,
            modifier = Modifier.padding(20.dp),
        )
    }
}
