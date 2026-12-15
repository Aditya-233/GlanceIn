package com.glancein.kiosk.domain.kiosk

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class CameraWatchdogTest {
    @Test
    fun stallTriggersExponentialRebindsThenProcessRestart() {
        val wd = CameraWatchdog(baseStallMs = 5_000L, maxRebindAttempts = 5, maxRestartsPerHour = 2)
        wd.onFrame(0L)
        assertEquals(WatchdogAction.None, wd.onTick(4_999L))
        assertEquals(WatchdogAction.Rebind(1), wd.onTick(5_000L))
        assertEquals(WatchdogAction.Rebind(2), wd.onTick(15_000L))
        assertEquals(WatchdogAction.Rebind(3), wd.onTick(35_000L))
        assertEquals(WatchdogAction.Rebind(4), wd.onTick(75_000L))
        assertEquals(WatchdogAction.Rebind(5), wd.onTick(155_000L))
        assertEquals(WatchdogAction.RestartProcess, wd.onTick(235_000L))
    }

    @Test
    fun suspendedWhenPausedOrScreenOffAndPermissionLostAlerts() {
        val wd = CameraWatchdog(baseStallMs = 5_000L)
        wd.onFrame(0L)
        assertEquals(WatchdogAction.None, wd.onTick(20_000L, isPaused = true))
        assertEquals(WatchdogAction.None, wd.onTick(20_000L, isScreenOn = false))
        assertTrue(wd.onPermissionLost() is WatchdogAction.DegradedAlert)
    }

    @Test
    fun disconnectAndRestartLimitAndStableReset() {
        val wd = CameraWatchdog(baseStallMs = 5_000L, maxRebindAttempts = 2, maxRestartsPerHour = 1)
        assertEquals(WatchdogAction.Rebind(1), wd.onCameraDisconnected(1_000L))
        // Stable frames for > 30s reset attempts
        wd.onFrame(50_000L)
        assertEquals(WatchdogAction.Rebind(1), wd.onCameraDisconnected(51_000L))
        assertEquals(WatchdogAction.Rebind(2), wd.onCameraDisconnected(52_000L))
        assertEquals(WatchdogAction.RestartProcess, wd.onCameraDisconnected(53_000L))
        // 2nd restart within 1h hits DegradedAlert
        assertEquals(WatchdogAction.Rebind(1), wd.onCameraDisconnected(60_000L))
        assertEquals(WatchdogAction.Rebind(2), wd.onCameraDisconnected(61_000L))
        assertEquals(WatchdogAction.DegradedAlert, wd.onCameraDisconnected(62_000L))
    }
}
