package com.glancein.kiosk.domain.kiosk

import com.glancein.kiosk.domain.model.IdGenerator
import com.glancein.kiosk.domain.model.MatchResult
import com.glancein.kiosk.domain.model.PunchType
import java.time.LocalDate
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class KioskStateMachineTest {
    private class InMemoryCooldownStore : CooldownStore {
        private val map = mutableMapOf<String, Long>()

        override fun getCooldownUntilWallMs(employeeId: String): Long? = map[employeeId]

        override fun setCooldownUntilWallMs(employeeId: String, untilWallMs: Long) {
            map[employeeId] = untilWallMs
        }
    }

    private fun newMachine(
        cooldownMs: Long = 90_000L,
        store: CooldownStore = InMemoryCooldownStore(),
    ): KioskStateMachine {
        var seq = 0
        return KioskStateMachine(
            config = KioskConfig(cooldownMs = cooldownMs),
            idGenerator = IdGenerator { "uuid-${++seq}" },
            cooldownStore = store,
        )
    }

    @Test
    fun configCoercesCooldownBetween60And120Seconds() {
        assertEquals(60_000L, KioskConfig(cooldownMs = 10_000L).effectiveCooldownMs)
        assertEquals(120_000L, KioskConfig(cooldownMs = 300_000L).effectiveCooldownMs)
        assertEquals(90_000L, KioskConfig(cooldownMs = 90_000L).effectiveCooldownMs)
    }

    @Test
    fun matchLocksFor10SecondsAndAcceptsCheckInBeforeDeadline() {
        val sm = newMachine()
        val match = MatchResult.Match("e1", "Rahul", 0.91f, marginOk = true)
        val t1 = sm.reduce(KioskState.Idle, KioskEvent.FrameObserved(1, match, nowMs = 1_000L, wallMs = 10_000L))
        assertTrue(t1.state is KioskState.Locked)
        val locked = t1.state as KioskState.Locked
        assertEquals(11_000L, locked.deadlineMs)

        val t2 = sm.reduce(locked, KioskEvent.ButtonPressed(PunchType.IN, nowMs = 10_999L, wallMs = 19_999L))
        assertTrue(t2.state is KioskState.Confirmed)
        assertTrue(t2.effects.any { it is KioskEffect.EnqueuePunch })
        val speak = t2.effects.filterIsInstance<KioskEffect.Speak>().single()
        assertEquals("Welcome to Office, राहुल", speak.text)
        assertEquals("Welcome to Office, Rahul", speak.fallbackText)
        assertTrue(t2.effects.any { it is KioskEffect.PersistCooldown })
    }

    @Test
    fun usesExplicitSpokenNameOverrideForSpeechEffect() {
        val sm = newMachine()
        val match = MatchResult.Match("e1", "Aditya", 0.92f, marginOk = true, spokenName = "आदित्य जी")
        val locked = sm.reduce(
            KioskState.Idle,
            KioskEvent.FrameObserved(1, match, nowMs = 1_000L, wallMs = 10_000L),
        ).state as KioskState.Locked

        val t2 = sm.reduce(locked, KioskEvent.ButtonPressed(PunchType.IN, nowMs = 2_000L, wallMs = 11_000L))
        val speak = t2.effects.filterIsInstance<KioskEffect.Speak>().single()
        assertEquals("Welcome to Office, आदित्य जी", speak.text)
        assertEquals("Welcome to Office, Aditya", speak.fallbackText)
    }

    @Test
    fun buttonPressAtExact10sDeadlineIsRejectedAndReturnsToIdle() {
        val sm = newMachine()
        val match = MatchResult.Match("e1", "Rahul", 0.91f, marginOk = true)
        val locked = sm.reduce(
            KioskState.Idle,
            KioskEvent.FrameObserved(1, match, nowMs = 1_000L, wallMs = 10_000L),
        ).state as KioskState.Locked

        val t2 = sm.reduce(locked, KioskEvent.ButtonPressed(PunchType.IN, nowMs = 11_000L, wallMs = 20_000L))
        assertEquals(KioskState.Idle, t2.state)
        assertTrue(t2.effects.isEmpty())
    }

    @Test
    fun walkAwayLongerThanGraceCancelsLockWithoutCooldown() {
        val sm = newMachine()
        val match = MatchResult.Match("e1", "Rahul", 0.91f, marginOk = true)
        val locked = sm.reduce(
            KioskState.Idle,
            KioskEvent.FrameObserved(1, match, nowMs = 1_000L, wallMs = 10_000L),
        ).state

        val tShort = sm.reduce(locked, KioskEvent.FaceLost(nowMs = 2_000L))
        assertTrue(tShort.state is KioskState.Locked)

        val tLong = sm.reduce(tShort.state, KioskEvent.FaceLost(nowMs = 2_600L))
        assertEquals(KioskState.Idle, tLong.state)
        assertTrue(tLong.effects.isEmpty())
    }

    @Test
    fun differentEmployeeCancelsLockAndLowMarginNeverLocks() {
        val sm = newMachine()
        val lowMargin = MatchResult.Match("e1", "Rahul", 0.80f, marginOk = false)
        assertEquals(
            KioskState.Idle,
            sm.reduce(KioskState.Idle, KioskEvent.FrameObserved(1, lowMargin, 100L, 100L)).state,
        )

        val locked = sm.reduce(
            KioskState.Idle,
            KioskEvent.FrameObserved(1, MatchResult.Match("e1", "Rahul", 0.91f), 1_000L, 1_000L),
        ).state
        val swapped = sm.reduce(
            locked,
            KioskEvent.FrameObserved(2, MatchResult.Match("e2", "Priya", 0.92f), 1_200L, 1_200L),
        )
        assertEquals(KioskState.Idle, swapped.state)
    }

    @Test
    fun cooldownBlocksRePunchAndPersistsAcrossReboot() {
        val store = InMemoryCooldownStore()
        val sm1 = newMachine(cooldownMs = 90_000L, store = store)
        val match = MatchResult.Match("e1", "Rahul", 0.91f)

        val locked = sm1.reduce(KioskState.Idle, KioskEvent.FrameObserved(1, match, 1_000L, 10_000L)).state
        val confirmed = sm1.reduce(locked, KioskEvent.ButtonPressed(PunchType.IN, 2_000L, 11_000L))
        assertTrue(confirmed.state is KioskState.Confirmed)

        // Simulate reboot: new KioskStateMachine reading same CooldownStore
        val sm2 = newMachine(cooldownMs = 90_000L, store = store)
        val blocked = sm2.reduce(KioskState.Idle, KioskEvent.FrameObserved(2, match, 500L, 50_000L))
        assertTrue(blocked.state is KioskState.CooldownNotice)

        // Exactly at expiry (11_000 + 90_000 = 101_000): allowed again
        val allowed = sm2.reduce(KioskState.Idle, KioskEvent.FrameObserved(3, match, 1_000L, 101_000L))
        assertTrue(allowed.state is KioskState.Locked)
    }

    @Test
    fun verifyingConfirmedAndCooldownTransitionsCovered() {
        val sm = newMachine()
        val pending = MatchResult.Pending(1, 1)
        val tVerifying = sm.reduce(KioskState.Idle, KioskEvent.FrameObserved(1, pending, 100L, 100L))
        assertTrue(tVerifying.state is KioskState.Verifying)
        assertEquals(KioskState.Idle, sm.reduce(tVerifying.state, KioskEvent.FaceLost(200L)).state)
        assertEquals(KioskState.Idle, sm.reduce(tVerifying.state, KioskEvent.Tick(300L, 300L)).state)

        // Confirmed returns to Idle after 3s
        val confirmed = KioskState.Confirmed("e1", "Rahul", PunchType.OUT, atMs = 1_000L)
        assertTrue(sm.reduce(confirmed, KioskEvent.Tick(2_000L, 2_000L)).state is KioskState.Confirmed)
        assertEquals(KioskState.Idle, sm.reduce(confirmed, KioskEvent.Tick(4_000L, 4_000L)).state)

        // Tick in Locked expires at deadline
        val locked = KioskState.Locked("e1", "Rahul", 0.9f, 1_000L, 11_000L)
        assertTrue(sm.reduce(locked, KioskEvent.Tick(10_999L, 10_999L)).state is KioskState.Locked)
        assertEquals(KioskState.Idle, sm.reduce(locked, KioskEvent.Tick(11_000L, 11_000L)).state)

        // CooldownNotice -> FaceLost returns Idle; CooldownNotice -> NoMatch returns Idle
        val cooldown = KioskState.CooldownNotice("e1", "Rahul", 30_000L)
        assertEquals(KioskState.Idle, sm.reduce(cooldown, KioskEvent.FaceLost(500L)).state)
        assertEquals(
            KioskState.Idle,
            sm.reduce(cooldown, KioskEvent.FrameObserved(1, MatchResult.NoMatch, 600L, 600L)).state,
        )
    }

    @Test
    fun enforcesAlternatingInOutAndResetsAtLocalMidnight() {
        val lastPunches = mutableMapOf<String, LastPunchInfo>()
        val cooldowns = mutableMapOf<String, Long>()
        val store = object : CooldownStore {
            override fun getCooldownUntilWallMs(employeeId: String): Long? = cooldowns[employeeId]
            override fun setCooldownUntilWallMs(employeeId: String, untilWallMs: Long) {
                cooldowns[employeeId] = untilWallMs
            }

            override fun getLastPunch(employeeId: String): LastPunchInfo? = lastPunches[employeeId]
            override fun setLastPunch(employeeId: String, info: LastPunchInfo) {
                lastPunches[employeeId] = info
            }
        }
        val dayMs = 86_400_000L
        val sm = KioskStateMachine(
            config = KioskConfig(punchCooldownMs = 15_000L),
            idGenerator = IdGenerator { "u1" },
            cooldownStore = store,
            localDateProvider = { wallMs -> LocalDate.ofEpochDay(wallMs / dayMs) },
        )
        val match = MatchResult.Match("e1", "Adi", 0.92f, marginOk = true)
        val locked1 = sm.reduce(
            KioskState.Idle,
            KioskEvent.FrameObserved(1, match, 1_000L, 1_000L),
        ).state as KioskState.Locked
        assertEquals(null, locked1.lastPunchType)
        // Duplicate OUT while not checked in is ignored
        assertEquals(locked1, sm.reduce(locked1, KioskEvent.ButtonPressed(PunchType.OUT, 2_000L, 2_000L)).state)
        val confirmedIn = sm.reduce(locked1, KioskEvent.ButtonPressed(PunchType.IN, 3_000L, 3_000L)).state
        assertTrue(confirmedIn is KioskState.Confirmed)

        // After 15s cooldown on same day, next lock sees lastPunchType = IN and rejects duplicate IN
        val locked2 = sm.reduce(
            KioskState.Idle,
            KioskEvent.FrameObserved(2, match, 1_000L, 20_000L),
        ).state as KioskState.Locked
        assertEquals(PunchType.IN, locked2.lastPunchType)
        assertEquals(locked2, sm.reduce(locked2, KioskEvent.ButtonPressed(PunchType.IN, 2_000L, 21_000L)).state)
        val outTransition = sm.reduce(locked2, KioskEvent.ButtonPressed(PunchType.OUT, 3_000L, 22_000L))
        assertTrue(outTransition.state is KioskState.Confirmed)
        val outSpeak = outTransition.effects.filterIsInstance<KioskEffect.Speak>().single()
        assertEquals("Check out, ${HindiNameTransliterator.resolveSpokenName("Adi")}", outSpeak.text)
        assertEquals("Check out, Adi", outSpeak.fallbackText)

        // Next calendar day (midnight reset) clears lastPunchType back to null (CHECK IN)
        val smNextDay = KioskStateMachine(
            config = KioskConfig(punchCooldownMs = 15_000L),
            idGenerator = IdGenerator { "u2" },
            cooldownStore = store,
            localDateProvider = { wallMs -> LocalDate.ofEpochDay(wallMs / dayMs) },
        )
        val lockedNextDay = smNextDay.reduce(
            KioskState.Idle,
            KioskEvent.FrameObserved(3, match, 1_000L, dayMs + 1_000L),
        ).state as KioskState.Locked
        assertEquals(null, lockedNextDay.lastPunchType)
    }
}
