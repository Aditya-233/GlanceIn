package com.glancein.kiosk.domain.kiosk

import com.glancein.kiosk.domain.model.IdGenerator
import com.glancein.kiosk.domain.model.MatchResult
import com.glancein.kiosk.domain.model.PunchRecord
import com.glancein.kiosk.domain.model.PunchType
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

data class KioskConfig(
    val lockWindowMs: Long = 10_000L,
    val walkAwayGraceMs: Long = 1_500L,
    val cooldownMs: Long = 90_000L,
    val confirmedDisplayMs: Long = 3_000L,
    val hitsRequired: Int = 3,
    val hitWindow: Int = 5,
    val punchCooldownMs: Long? = null,
) {
    val effectiveCooldownMs: Long
        get() = cooldownMs.coerceIn(MIN_COOLDOWN_MS, MAX_COOLDOWN_MS)

    val effectivePunchCooldownMs: Long
        get() = (punchCooldownMs ?: effectiveCooldownMs).coerceAtLeast(0L)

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
        val spokenName: String? = null,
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
        val fallbackText: String = text,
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

data class LastPunchInfo(
    val type: PunchType,
    val wallMs: Long,
)

interface CooldownStore {
    fun getCooldownUntilWallMs(employeeId: String): Long?

    fun setCooldownUntilWallMs(
        employeeId: String,
        untilWallMs: Long,
    )

    fun getLastPunch(employeeId: String): LastPunchInfo? = null

    fun setLastPunch(
        employeeId: String,
        info: LastPunchInfo,
    ) {
        // Optional persistence for alternating IN/OUT enforcement.
    }
}

class KioskStateMachine(
    private val config: KioskConfig = KioskConfig(),
    private val idGenerator: IdGenerator = IdGenerator { java.util.UUID.randomUUID().toString() },
    private val cooldownStore: CooldownStore? = null,
    private val localDateProvider: (Long) -> LocalDate = { wallMs ->
        Instant.ofEpochMilli(wallMs).atZone(ZoneId.systemDefault()).toLocalDate()
    },
) {
    private val memoryCooldowns = mutableMapOf<String, Long>()
    private val memoryLastPunches = mutableMapOf<String, LastPunchInfo>()

    fun reduce(
        state: KioskState,
        event: KioskEvent,
    ): Transition = when (state) {
        is KioskState.Idle -> handleIdle(event)
        is KioskState.Verifying -> handleVerifying(event)
        is KioskState.Locked -> handleLocked(state, event)
        is KioskState.Confirmed -> handleConfirmed(state, event)
        is KioskState.CooldownNotice -> handleCooldownNotice(state, event)
    }

    private fun handleIdle(event: KioskEvent): Transition =
        if (event is KioskEvent.FrameObserved) {
            handleFrameWhenUnlocked(event)
        } else {
            Transition(KioskState.Idle)
        }

    private fun handleVerifying(event: KioskEvent): Transition = when (event) {
        is KioskEvent.FrameObserved -> handleFrameWhenUnlocked(event)
        is KioskEvent.FaceLost -> Transition(KioskState.Idle)
        else -> Transition(KioskState.Idle)
    }

    private fun handleFrameWhenUnlocked(event: KioskEvent.FrameObserved): Transition =
        when (val match = event.match) {
            is MatchResult.Pending -> Transition(KioskState.Verifying(match.trackingId, match.hits))
            is MatchResult.Match -> tryLockEmployee(match, event.nowMs, event.wallMs)
            else -> Transition(KioskState.Idle)
        }

    private fun tryLockEmployee(
        match: MatchResult.Match,
        nowMs: Long,
        wallMs: Long,
    ): Transition {
        if (!match.marginOk) {
            return Transition(KioskState.Idle)
        }
        val remaining = remainingCooldownMs(match.employeeId, wallMs)
        return if (remaining > 0L) {
            Transition(
                KioskState.CooldownNotice(
                    employeeId = match.employeeId,
                    name = match.name,
                    remainingMs = remaining,
                ),
            )
        } else {
            val lastPunch = effectiveLastPunchType(match.employeeId, wallMs)
            Transition(
                KioskState.Locked(
                    employeeId = match.employeeId,
                    name = match.name,
                    confidence = match.score,
                    lockedAtMs = nowMs,
                    deadlineMs = nowMs + config.lockWindowMs,
                    lastPunchType = lastPunch,
                    lastFaceSeenMs = nowMs,
                    spokenName = match.spokenName,
                ),
            )
        }
    }

    private fun handleLocked(
        state: KioskState.Locked,
        event: KioskEvent,
    ): Transition = when (event) {
        is KioskEvent.ButtonPressed -> handleButtonInLocked(state, event)
        is KioskEvent.FaceLost -> {
            val awayMs = event.nowMs - state.lastFaceSeenMs
            if (awayMs > config.walkAwayGraceMs) Transition(KioskState.Idle) else Transition(state)
        }
        is KioskEvent.Tick -> {
            if (event.nowMs >= state.deadlineMs) Transition(KioskState.Idle) else Transition(state)
        }
        is KioskEvent.FrameObserved -> handleFrameInLocked(state, event)
    }

    private fun handleButtonInLocked(
        state: KioskState.Locked,
        event: KioskEvent.ButtonPressed,
    ): Transition {
        if (event.nowMs >= state.deadlineMs) {
            return Transition(KioskState.Idle)
        }
        val expectedType = if (state.lastPunchType == PunchType.IN) PunchType.OUT else PunchType.IN
        if (event.type != expectedType) {
            return Transition(state)
        }
        val punch = PunchRecord(
            logId = idGenerator.nextUuid(),
            employeeId = state.employeeId,
            employeeName = state.name,
            type = event.type,
            deviceTimestampUtcMs = event.wallMs,
            elapsedRealtimeMs = event.nowMs,
            confidence = state.confidence,
        )
        val cooldownUntil = event.wallMs + config.effectivePunchCooldownMs
        memoryCooldowns[state.employeeId] = cooldownUntil
        val lastInfo = LastPunchInfo(event.type, event.wallMs)
        memoryLastPunches[state.employeeId] = lastInfo
        try {
            cooldownStore?.setCooldownUntilWallMs(state.employeeId, cooldownUntil)
            cooldownStore?.setLastPunch(state.employeeId, lastInfo)
        } catch (_: RuntimeException) {
            // Best-effort persistence; in-memory state still applies.
        }
        val verb = if (event.type == PunchType.IN) "clocked in" else "clocked out"
        val spokenTarget = HindiNameTransliterator.resolveSpokenName(state.name, state.spokenName)
        val fallbackVerb = if (event.type == PunchType.IN) "Clocked in" else "Clocked out"
        return Transition(
            state = KioskState.Confirmed(state.employeeId, state.name, event.type, event.nowMs),
            effects = listOf(
                KioskEffect.EnqueuePunch(punch),
                KioskEffect.Speak(
                    text = "$spokenTarget, $verb",
                    fallbackText = "$fallbackVerb, ${state.name}",
                ),
                KioskEffect.PersistCooldown(state.employeeId, cooldownUntil),
            ),
        )
    }

    private fun handleFrameInLocked(
        state: KioskState.Locked,
        event: KioskEvent.FrameObserved,
    ): Transition {
        if (event.nowMs >= state.deadlineMs) {
            return Transition(KioskState.Idle)
        }
        return when (val match = event.match) {
            is MatchResult.Match -> {
                if (match.employeeId == state.employeeId) {
                    Transition(state.copy(lastFaceSeenMs = event.nowMs))
                } else {
                    Transition(KioskState.Idle)
                }
            }
            is MatchResult.NoMatch, is MatchResult.Ambiguous -> Transition(KioskState.Idle)
            else -> Transition(state.copy(lastFaceSeenMs = event.nowMs))
        }
    }

    private fun handleConfirmed(
        state: KioskState.Confirmed,
        event: KioskEvent,
    ): Transition =
        if (event is KioskEvent.Tick && event.nowMs - state.atMs >= config.confirmedDisplayMs) {
            Transition(KioskState.Idle)
        } else {
            Transition(state)
        }

    private fun handleCooldownNotice(
        state: KioskState.CooldownNotice,
        event: KioskEvent,
    ): Transition = when (event) {
        is KioskEvent.FrameObserved -> {
            val match = event.match as? MatchResult.Match ?: return Transition(KioskState.Idle)
            val remaining = remainingCooldownMs(match.employeeId, event.wallMs)
            if (remaining > 0L) {
                Transition(KioskState.CooldownNotice(match.employeeId, match.name, remaining))
            } else {
                tryLockEmployee(match, event.nowMs, event.wallMs)
            }
        }
        is KioskEvent.FaceLost -> Transition(KioskState.Idle)
        else -> Transition(state)
    }

    private fun remainingCooldownMs(
        employeeId: String,
        wallMs: Long,
    ): Long {
        val persisted = runCatching { cooldownStore?.getCooldownUntilWallMs(employeeId) }.getOrNull()
        val mem = memoryCooldowns[employeeId]
        val until = listOfNotNull(persisted, mem).maxOrNull() ?: return 0L
        val rawRemaining = until - wallMs
        return rawRemaining.coerceAtMost(config.effectivePunchCooldownMs).coerceAtLeast(0L)
    }

    private fun effectiveLastPunchType(
        employeeId: String,
        wallMs: Long,
    ): PunchType? {
        val mem = memoryLastPunches[employeeId]
        val persisted = runCatching { cooldownStore?.getLastPunch(employeeId) }.getOrNull()
        val latest = listOfNotNull(mem, persisted).maxByOrNull { it.wallMs } ?: return null
        return if (localDateProvider(latest.wallMs) == localDateProvider(wallMs)) {
            latest.type
        } else {
            null
        }
    }
}
