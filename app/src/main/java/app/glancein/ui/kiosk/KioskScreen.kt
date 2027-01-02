package app.glancein.ui.kiosk

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.glancein.kiosk.domain.kiosk.KioskState
import com.glancein.kiosk.domain.model.PunchType

data class KioskUiModel(
    val state: KioskState = KioskState.Idle,
    val statusHint: String = "Look at the camera",
    val modelMissing: Boolean = false,
    val livenessProgress: Float = 0f,
    val debugScoreText: String? = null,
    val debugCropBitmap: Bitmap? = null,
)

@Composable
fun KioskScreenContent(
    ui: KioskUiModel,
    onCheckIn: () -> Unit,
    onCheckOut: () -> Unit,
    onAdminLongPress: () -> Unit,
    modifier: Modifier = Modifier,
    isFrontCamera: Boolean = true,
    onToggleCamera: () -> Unit = {},
    content: @Composable () -> Unit = {},
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF050505)),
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

        // Camera facing toggle + aligned crop thumbnail: top-left mirror of the admin hotspot
        TopLeftCameraControls(
            isFrontCamera = isFrontCamera,
            debugCropBitmap = ui.debugCropBitmap,
            onToggleCamera = onToggleCamera,
            modifier = Modifier.align(Alignment.TopStart),
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            TopCenterStatusHeader(
                ui = ui,
                onAdminLongPress = onAdminLongPress,
            )

            when (val state = ui.state) {
                is KioskState.Locked -> {
                    LockedConfirmationCard(
                        name = state.name,
                        lastPunchType = state.lastPunchType,
                        onCheckIn = onCheckIn,
                        onCheckOut = onCheckOut,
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
    val ringColor = if (isMatch) Color(0xFF10B981) else Color.White.copy(alpha = 0.35f)
    Canvas(modifier = modifier) {
        val ovalWidth = size.width * 0.62f
        val ovalHeight = ovalWidth * 1.32f
        val left = (size.width - ovalWidth) / 2f
        val top = (size.height - ovalHeight) / 2.4f
        drawOval(
            color = ringColor.copy(alpha = 0.05f),
            topLeft = Offset(left, top),
            size = Size(ovalWidth, ovalHeight),
        )
        drawOval(
            color = ringColor,
            topLeft = Offset(left, top),
            size = Size(ovalWidth, ovalHeight),
            style = Stroke(width = 5f),
        )
        val clamped = progress.coerceIn(0f, 1f)
        if (!isMatch && clamped > 0f) {
            drawArc(
                color = Color.White.copy(alpha = 0.9f),
                startAngle = -90f,
                sweepAngle = 360f * clamped,
                useCenter = false,
                topLeft = Offset(left, top),
                size = Size(ovalWidth, ovalHeight),
                style = Stroke(width = 8f),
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
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
            color = Color(0xFF0A0A0B).copy(alpha = 0.7f),
            modifier = Modifier.align(Alignment.Center),
        ) {
            Text(
                text = "•••",
                color = Color(0xFFA1A1AA),
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }
    }
}

@Composable
private fun TopLeftCameraControls(
    isFrontCamera: Boolean,
    debugCropBitmap: Bitmap?,
    onToggleCamera: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .statusBarsPadding()
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        CameraToggleButton(
            isFrontCamera = isFrontCamera,
            onToggleCamera = onToggleCamera,
        )
        debugCropBitmap?.let { crop ->
            Image(
                bitmap = crop.asImageBitmap(),
                contentDescription = "Aligned face crop",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(80.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .border(1.dp, Color.White.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                    .testTag("debug_crop_preview"),
            )
        }
    }
}

@Composable
private fun CameraToggleButton(
    isFrontCamera: Boolean,
    onToggleCamera: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onToggleCamera,
        shape = RoundedCornerShape(50),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
        color = Color(0xFF0A0A0B).copy(alpha = 0.7f),
        modifier = modifier.testTag("btn_toggle_camera"),
    ) {
        Text(
            text = if (isFrontCamera) "Front" else "Back",
            color = Color(0xFFE4E4E7),
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
        )
    }
}

@Composable
private fun TopCenterStatusHeader(
    ui: KioskUiModel,
    onAdminLongPress: () -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        StatusPill(
            text = if (ui.modelMissing) {
                "Model missing: bundle intel0095_float32.tflite"
            } else {
                ui.statusHint
            },
            isHighlight = ui.state is KioskState.Locked || ui.state is KioskState.Confirmed,
            modifier = Modifier.pointerInput(Unit) {
                detectTapGestures(onLongPress = { onAdminLongPress() })
            },
        )
        ui.debugScoreText?.let { scoreText ->
            DebugScoreBanner(text = scoreText)
        }
    }
}

@Composable
private fun DebugScoreBanner(text: String) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
        color = Color(0xFF0A0A0B).copy(alpha = 0.78f),
        modifier = Modifier.testTag("debug_score_banner"),
    ) {
        Text(
            text = text,
            color = Color(0xFFE4E4E7),
            fontSize = 11.sp,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
        )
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
        border = BorderStroke(
            1.dp,
            if (isHighlight) {
                Color(0xFF10B981).copy(alpha = 0.35f)
            } else {
                Color.White.copy(alpha = 0.08f)
            },
        ),
        color = if (isHighlight) Color(0xFF022C22) else Color(0xFF0A0A0B).copy(alpha = 0.72f),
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
    onCheckIn: () -> Unit,
    onCheckOut: () -> Unit,
) {
    val isCheckedIn = lastPunchType == PunchType.IN
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF0A0A0B)),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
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
                letterSpacing = (-0.02).em,
            )
            Spacer(modifier = Modifier.height(16.dp))
            if (isCheckedIn) {
                Button(
                    onClick = onCheckOut,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(64.dp)
                        .testTag("btn_check_out"),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFFDC2626),
                        contentColor = Color.White,
                    ),
                ) {
                    Text(
                        text = "CHECK OUT",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.06.em,
                    )
                }
            } else {
                Button(
                    onClick = onCheckIn,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(64.dp)
                        .testTag("btn_check_in"),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF10B981),
                        contentColor = Color.Black,
                    ),
                ) {
                    Text(
                        text = "CHECK IN",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.06.em,
                    )
                }
            }
        }
    }
}

@Composable
private fun ConfirmedBanner(name: String, type: PunchType) {
    val label = if (type == PunchType.IN) "Checked In" else "Checked Out"
    Surface(
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, Color(0xFF10B981).copy(alpha = 0.35f)),
        color = Color(0xFF022C22),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = "$label — $name",
            color = Color(0xFF6EE7B7),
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
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
        color = Color(0xFF0A0A0B),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("cooldown_banner"),
    ) {
        Text(
            text = "$name already punched — wait ${remainingSec}s",
            color = Color(0xFFD4D4D8),
            fontSize = 18.sp,
            modifier = Modifier.padding(20.dp),
        )
    }
}
