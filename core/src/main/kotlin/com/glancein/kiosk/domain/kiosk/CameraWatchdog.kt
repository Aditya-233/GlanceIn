package com.glancein.kiosk.domain.kiosk

sealed interface WatchdogAction {
    data object None : WatchdogAction

    data class Rebind(
        val attempt: Int,
    ) : WatchdogAction

    data object RestartProcess : WatchdogAction

    data object DegradedAlert : WatchdogAction
}

class CameraWatchdog(
    private val baseStallMs: Long = 5_000L,
    private val maxRebindAttempts: Int = 5,
    private val maxRestartsPerHour: Int = 2,
) {
    fun onFrame(
        nowMs: Long,
        expectedIntervalMs: Long = 100L,
    ) {
        TODO("Red phase stub for CameraWatchdog.onFrame: $nowMs, $expectedIntervalMs")
    }

    fun onTick(
        nowMs: Long,
        isLocked: Boolean = false,
        isPaused: Boolean = false,
        isScreenOn: Boolean = true,
    ): WatchdogAction {
        TODO("Red phase stub for CameraWatchdog.onTick: $nowMs, $isLocked, $isPaused, $isScreenOn, $baseStallMs, $maxRebindAttempts, $maxRestartsPerHour")
    }

    fun onCameraDisconnected(nowMs: Long): WatchdogAction {
        TODO("Red phase stub for CameraWatchdog.onCameraDisconnected: $nowMs")
    }

    fun onPermissionLost(): WatchdogAction {
        TODO("Red phase stub for CameraWatchdog.onPermissionLost")
    }
}
