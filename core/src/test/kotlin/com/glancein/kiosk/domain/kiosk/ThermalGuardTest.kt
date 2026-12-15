package com.glancein.kiosk.domain.kiosk

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class ThermalGuardTest {
    @Test
    fun api29PlusMapsThermalStatusAndApplies60sStepUpHysteresis() {
        val guard = ThermalGuard()
        assertEquals(AnalysisProfile.NORMAL, guard.evaluate(ThermalReading(30, 0, 35f, 0L)))
        assertEquals(AnalysisProfile.REDUCED, guard.evaluate(ThermalReading(30, 2, 35f, 1_000L)))
        assertEquals(AnalysisProfile.MINIMAL, guard.evaluate(ThermalReading(30, 3, 35f, 2_000L)))
        assertEquals(AnalysisProfile.PAUSED, guard.evaluate(ThermalReading(30, 4, 35f, 3_000L)))

        // Drops to NONE immediately after -> stays PAUSED until 60s stable
        assertEquals(AnalysisProfile.PAUSED, guard.evaluate(ThermalReading(30, 0, 35f, 10_000L)))
        assertEquals(AnalysisProfile.MINIMAL, guard.evaluate(ThermalReading(30, 0, 35f, 70_000L)))
    }

    @Test
    fun api26To28UsesBatteryTempWith2CHysteresis() {
        val guard = ThermalGuard()
        assertEquals(AnalysisProfile.NORMAL, guard.evaluate(ThermalReading(26, null, 38f, 0L)))
        assertEquals(AnalysisProfile.REDUCED, guard.evaluate(ThermalReading(26, null, 41f, 1_000L)))
        // 39.5 is not 2C below 40 -> stays REDUCED
        assertEquals(AnalysisProfile.REDUCED, guard.evaluate(ThermalReading(26, null, 39.5f, 2_000L)))
        assertEquals(AnalysisProfile.NORMAL, guard.evaluate(ThermalReading(26, null, 37.9f, 3_000L)))
        assertEquals(AnalysisProfile.PAUSED, guard.evaluate(ThermalReading(26, null, 46.5f, 4_000L)))
    }

    @Test
    fun api29StatusNoneButHotBatteryTakesWorseOfBoth() {
        val guard = ThermalGuard()
        assertEquals(AnalysisProfile.PAUSED, guard.evaluate(ThermalReading(29, 0, 47f, 0L)))
    }
}
