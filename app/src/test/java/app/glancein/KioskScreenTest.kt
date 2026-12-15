package app.glancein

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.glancein.ui.kiosk.KioskScreenContent
import app.glancein.ui.kiosk.KioskUiModel
import com.glancein.kiosk.domain.kiosk.KioskState
import com.glancein.kiosk.domain.model.PunchType
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class KioskScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun lockedStateShowsClockInAndClockOutButtons() {
        var clickedIn = false
        composeRule.setContent {
            KioskScreenContent(
                ui = KioskUiModel(
                    state = KioskState.Locked("e1", "Rahul", 0.91f, 1000L, 11000L),
                    statusHint = "Confirm Clock In or Clock Out",
                ),
                onClockIn = { clickedIn = true },
                onClockOut = {},
                onAdminLongPress = {},
            )
        }
        composeRule.onNodeWithText("Welcome, Rahul").assertIsDisplayed()
        composeRule.onNodeWithTag("btn_clock_in").performClick()
        assertTrue(clickedIn)
        composeRule.onNodeWithTag("btn_clock_out").assertDoesNotExist()
    }

    @Test
    fun lockedAfterClockInShowsOnlyClockOutButton() {
        var clickedOut = false
        composeRule.setContent {
            KioskScreenContent(
                ui = KioskUiModel(
                    state = KioskState.Locked("e1", "Rahul", 0.91f, 1000L, 11000L, lastPunchType = PunchType.IN),
                    statusHint = "Tap Clock Out",
                ),
                onClockIn = {},
                onClockOut = { clickedOut = true },
                onAdminLongPress = {},
            )
        }
        composeRule.onNodeWithText("Welcome, Rahul").assertIsDisplayed()
        composeRule.onNodeWithTag("btn_clock_out").performClick()
        assertTrue(clickedOut)
        composeRule.onNodeWithTag("btn_clock_in").assertDoesNotExist()
    }

    @Test
    fun cameraToggleShowsFacingAndInvokesCallback() {
        var toggled = false
        composeRule.setContent {
            KioskScreenContent(
                ui = KioskUiModel(),
                onClockIn = {},
                onClockOut = {},
                onAdminLongPress = {},
                isFrontCamera = true,
                onToggleCamera = { toggled = true },
            )
        }
        composeRule.onNodeWithText("Front").assertIsDisplayed()
        composeRule.onNodeWithTag("btn_toggle_camera").performClick()
        assertTrue(toggled)
    }

    @Test
    fun cooldownStateShowsBannerWithoutButtons() {
        composeRule.setContent {
            KioskScreenContent(
                ui = KioskUiModel(
                    state = KioskState.CooldownNotice("e1", "Rahul", 45_000L),
                    statusHint = "Cooldown active",
                ),
                onClockIn = {},
                onClockOut = {},
                onAdminLongPress = {},
            )
        }
        composeRule.onNodeWithTag("cooldown_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("btn_clock_in").assertDoesNotExist()
    }
}
