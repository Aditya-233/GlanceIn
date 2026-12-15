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

class ThermalGuard {
    fun evaluate(reading: ThermalReading): AnalysisProfile {
        TODO("Red phase stub for ThermalGuard.evaluate: $reading")
    }
}
