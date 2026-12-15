package com.glancein.kiosk.domain.kiosk

import com.glancein.kiosk.domain.model.IdGenerator
import com.glancein.kiosk.domain.model.MatchResult
import com.glancein.kiosk.domain.model.PunchRecord
import com.glancein.kiosk.domain.model.PunchType

data class KioskConfig(
    val lockWindowMs: Long = 10_000L,
    val walkAwayGraceMs: Long = 1_500L,
    val cooldownMs: Long = 90_000L,
    val confirmedDisplayMs: Long = 3_000L,
    val hitsRequired: Int = 3,
    val hitWindow: Int = 5,
) {
    val effectiveCooldownMs: Long
        get() = cooldownMs.coerceIn(MIN_COOLDOWN_MS, MAX_COOLDOWN_MS)

    companion object {
        const val MIN_COOLDOWN_MS = 60_000L
        const val MAX_COOLDOWN_MS = 120_000L
    }
}

sealed interface KioskState {
    data object Idle : KioskState

    data class Verifying(
        val trackingId: Int,
        val hits: Int,
    ) : KioskState

    data class Locked(
        val employeeId: String,
        val name: String,
        val confidence: Float,
        val lockedAtMs: Long,
        val deadlineMs: Long,
        val lastPunchType: PunchType? = null,
        val lastFaceSeenMs: Long = lockedAtMs,
    ) : KioskState

    data class Confirmed(
        val employeeId: String,
        val name: String,
        val type: PunchType,
        val atMs: Long,
    ) : KioskState

    data class CooldownNotice(
        val employeeId: String,
        val name: String,
        val remainingMs: Long,
    ) : KioskState
}

sealed interface KioskEvent {
    data class FrameObserved(
        val trackingId: Int,
        val match: MatchResult?,
        val nowMs: Long,
        val wallMs: Long,
    ) : KioskEvent

    data class FaceLost(
        val nowMs: Long,
    ) : KioskEvent

    data class ButtonPressed(
        val type: PunchType,
        val nowMs: Long,
        val wallMs: Long,
    ) : KioskEvent

    data class Tick(
        val nowMs: Long,
        val wallMs: Long,
    ) : KioskEvent
}

sealed interface KioskEffect {
    data class Speak(
        val text: String,
    ) : KioskEffect

    data class EnqueuePunch(
        val punch: PunchRecord,
    ) : KioskEffect

    data class PersistCooldown(
        val employeeId: String,
        val untilWallMs: Long,
    ) : KioskEffect
}

data class Transition(
    val state: KioskState,
    val effects: List<KioskEffect> = emptyList(),
)

interface CooldownStore {
    fun getCooldownUntilWallMs(employeeId: String): Long?

    fun setCooldownUntilWallMs(
        employeeId: String,
        untilWallMs: Long,
    )
}

class KioskStateMachine(
    private val config: KioskConfig = KioskConfig(),
    private val idGenerator: IdGenerator = IdGenerator { java.util.UUID.randomUUID().toString() },
    private val cooldownStore: CooldownStore? = null,
) {
    fun reduce(
        state: KioskState,
        event: KioskEvent,
    ): Transition {
        TODO("Red phase stub for KioskStateMachine.reduce: $config, $idGenerator, $cooldownStore, $state, $event")
    }
}
