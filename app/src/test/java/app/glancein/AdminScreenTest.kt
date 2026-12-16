package app.glancein

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.glancein.ui.admin.AdminScreen
import com.glancein.kiosk.domain.admin.EnrollmentAngle
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class AdminScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun enrollmentShowsFullscreenWithoutDirectionText() {
        var currentAngle by mutableStateOf(EnrollmentAngle.FRONT)
        composeRule.setContent {
            AdminScreen(
                employees = emptyList(),
                isPinVerified = true,
                pinError = null,
                enrollmentAngle = currentAngle,
                enrollmentStatus = "Hold steady (1/3)",
                onVerifyPin = {},
                onStartEnrollment = {},
                onDeleteEmployee = {},
                onBackToKiosk = {},
            )
        }
        for (angle in EnrollmentAngle.entries) {
            currentAngle = angle
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("enrollment_fullscreen").assertIsDisplayed()
            composeRule.onNodeWithTag("enrollment_arrow_${angle.name}").assertIsDisplayed()
            composeRule.onNodeWithText("GlanceIn Admin").assertDoesNotExist()
            for (forbidden in EnrollmentAngle.entries) {
                composeRule.onNodeWithText(forbidden.name, substring = true).assertDoesNotExist()
            }
        }
    }

    @Test
    fun cancelEnrollmentInvokesCallback() {
        var cancelled = false
        composeRule.setContent {
            AdminScreen(
                employees = emptyList(),
                isPinVerified = true,
                pinError = null,
                enrollmentAngle = EnrollmentAngle.LEFT,
                enrollmentStatus = "Hold steady (1/3)",
                onVerifyPin = {},
                onStartEnrollment = {},
                onDeleteEmployee = {},
                onBackToKiosk = {},
                onCancelEnrollment = { cancelled = true },
            )
        }
        composeRule.onNodeWithTag("btn_cancel_enrollment").performClick()
        assertTrue(cancelled)
    }
}
