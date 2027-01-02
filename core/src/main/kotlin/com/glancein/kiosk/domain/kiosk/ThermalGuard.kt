package com.glancein.kiosk.domain.kiosk

enum class AnalysisProfile {
    NORMAL,
    REDUCED,
    MINIMAL,
    PAUSED,
}

data class ThermalReading(
    val apiLevel: Int,
    val thermalStatus: Int?,
    val batteryTempC: Float,
    val nowMs: Long,
)

class ThermalGuard(
    private val stepUpDelayMs: Long = 60_000L,
) {
    private var currentProfile: AnalysisProfile = AnalysisProfile.NORMAL
    private var coolSinceMs: Long? = null

    fun evaluate(reading: ThermalReading): AnalysisProfile {
        val target = computeTargetProfile(reading)
        if (target.ordinal > currentProfile.ordinal) {
            // Step down immediately (higher ordinal = more throttled)
            currentProfile = target
            coolSinceMs = null
            return currentProfile
        }
        if (target == currentProfile) {
            coolSinceMs = null
            return currentProfile
        }

        // Stepping up (recovering to a cooler profile)
        return if (reading.apiLevel >= API_ANDROID_10 && reading.thermalStatus != null) {
            handleApi29StepUp(reading.nowMs)
        } else {
            handleLegacyTempStepUp(reading.batteryTempC)
        }
    }

    private fun handleApi29StepUp(nowMs: Long): AnalysisProfile {
        val start = coolSinceMs
        if (start == null) {
            coolSinceMs = nowMs
            return currentProfile
        }
        if (nowMs - start >= stepUpDelayMs && currentProfile.ordinal > 0) {
            currentProfile = AnalysisProfile.entries[currentProfile.ordinal - 1]
            coolSinceMs = null
        }
        return currentProfile
    }

    private fun handleLegacyTempStepUp(tempC: Float): AnalysisProfile {
        val canStepUp = when (currentProfile) {
            AnalysisProfile.PAUSED -> tempC <= TEMP_PAUSED - HYSTERESIS_C
            AnalysisProfile.MINIMAL -> tempC <= TEMP_MINIMAL - HYSTERESIS_C
            AnalysisProfile.REDUCED -> tempC <= TEMP_REDUCED - HYSTERESIS_C
            AnalysisProfile.NORMAL -> false
        }
        if (canStepUp) {
            currentProfile = AnalysisProfile.entries[currentProfile.ordinal - 1]
        }
        return currentProfile
    }

    private fun computeTargetProfile(reading: ThermalReading): AnalysisProfile {
        val tempProfile = when {
            reading.batteryTempC >= TEMP_PAUSED -> AnalysisProfile.PAUSED
            reading.batteryTempC >= TEMP_MINIMAL -> AnalysisProfile.MINIMAL
            reading.batteryTempC >= TEMP_REDUCED -> AnalysisProfile.REDUCED
            else -> AnalysisProfile.NORMAL
        }
        val statusProfile = if (reading.apiLevel >= API_ANDROID_10 && reading.thermalStatus != null) {
            when (reading.thermalStatus) {
                0, 1 -> AnalysisProfile.NORMAL
                2 -> AnalysisProfile.REDUCED
                3 -> AnalysisProfile.MINIMAL
                else -> AnalysisProfile.PAUSED
            }
        } else {
            AnalysisProfile.NORMAL
        }
        return if (tempProfile.ordinal > statusProfile.ordinal) tempProfile else statusProfile
    }

    private companion object {
        const val API_ANDROID_10 = 29
        const val TEMP_REDUCED = 40.0f
        const val TEMP_MINIMAL = 43.0f
        const val TEMP_PAUSED = 46.0f
        const val HYSTERESIS_C = 2.0f
    }
}
