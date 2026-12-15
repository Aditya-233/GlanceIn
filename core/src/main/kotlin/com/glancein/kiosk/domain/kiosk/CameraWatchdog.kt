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
    private var lastFrameMs: Long = 0L
    private var rebindAttempts: Int = 0
    private var nextActionAllowedMs: Long = 0L
    private val restartTimestamps = ArrayDeque<Long>()

    fun onFrame(
        nowMs: Long,
        expectedIntervalMs: Long = 100L,
    ) {
        if (nowMs < lastFrameMs) return
        lastFrameMs = nowMs
        if (rebindAttempts > 0 && nowMs - nextActionAllowedMs >= STABLE_RESET_MS) {
            rebindAttempts = 0
        }
        nextActionAllowedMs = nowMs + expectedIntervalMs.coerceAtLeast(baseStallMs)
    }

    fun onTick(
        nowMs: Long,
        isLocked: Boolean = false,
        isPaused: Boolean = false,
        isScreenOn: Boolean = true,
    ): WatchdogAction {
        if (isPaused || !isScreenOn) {
            return WatchdogAction.None
        }
        val stallThreshold = currentThresholdMs()
        if (nowMs - lastFrameMs < stallThreshold || nowMs < nextActionAllowedMs) {
            return WatchdogAction.None
        }
        return if (rebindAttempts < maxRebindAttempts) {
            rebindAttempts += 1
            val backoff = baseStallMs shl (rebindAttempts - 1)
            nextActionAllowedMs = nowMs + backoff
            WatchdogAction.Rebind(rebindAttempts)
        } else if (isLocked) {
            WatchdogAction.None
        } else {
            triggerRestart(nowMs)
        }
    }

    fun onCameraDisconnected(nowMs: Long): WatchdogAction {
        rebindAttempts += 1
        return if (rebindAttempts <= maxRebindAttempts) {
            val backoff = baseStallMs shl (rebindAttempts - 1)
            nextActionAllowedMs = nowMs + backoff
            WatchdogAction.Rebind(rebindAttempts)
        } else {
            triggerRestart(nowMs)
        }
    }

    fun onPermissionLost(): WatchdogAction = WatchdogAction.DegradedAlert

    private fun currentThresholdMs(): Long =
        if (rebindAttempts == 0) baseStallMs else baseStallMs shl (rebindAttempts - 1)

    private fun triggerRestart(nowMs: Long): WatchdogAction {
        while (restartTimestamps.isNotEmpty() && nowMs - restartTimestamps.first() > ONE_HOUR_MS) {
            restartTimestamps.removeFirst()
        }
        return if (restartTimestamps.size >= maxRestartsPerHour) {
            WatchdogAction.DegradedAlert
        } else {
            restartTimestamps.addLast(nowMs)
            rebindAttempts = 0
            WatchdogAction.RestartProcess
        }
    }

    private companion object {
        const val STABLE_RESET_MS = 30_000L
        const val ONE_HOUR_MS = 3_600_000L
    }
}
