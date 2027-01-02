package com.glancein.kiosk.domain.sync

import com.glancein.kiosk.domain.model.HeartbeatPayload
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class HeartbeatPayloadTest {
    @Test
    fun serializesDeterministicGoldenJson() {
        val payload = HeartbeatPayload(
            schemaVersion = 1,
            deviceId = "kiosk-01",
            appVersion = "1.0.0",
            lastSeenUtcMs = 1_700_000_000_000L,
            pendingCount = 2,
            batteryPct = 78,
            tempC = 36.5f,
            freeStorageMb = 1024L,
            lastInferenceMs = 110L,
            degradedReason = null,
        )
        val expected =
            """{"schemaVersion":1,"deviceId":"kiosk-01","appVersion":"1.0.0","lastSeenUtcMs":1700000000000,"pendingCount":2,"batteryPct":78,"tempC":36.5,"freeStorageMb":1024,"lastInferenceMs":110,"degradedReason":null}"""
        assertEquals(expected, HeartbeatSerializer.toJson(payload))
    }
}
