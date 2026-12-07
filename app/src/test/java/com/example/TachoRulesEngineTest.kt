package com.example

import com.example.engine.TachoRulesEngine
import com.example.model.ActivityEvent
import com.example.model.ActivityType
import com.example.model.FerrySession
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.TimeZone

class TachoRulesEngineTest {

    private val min = TachoRulesEngine.ONE_MINUTE_MS
    private val hr = TachoRulesEngine.ONE_HOUR_MS

    // Fixed UTC Monday 2026-12-07 00:00:00 UTC for deterministic tests
    private val mondayUtc = TachoRulesEngine.getUtcWeekStartMs(1_796_601_600_000L)

    @Test
    fun splitBreak_15Then30Resets_20Then20DoesNotReset() {
        var t = mondayUtc + 6 * hr
        val eventsInvalid = mutableListOf<ActivityEvent>()
        // Drive 2h
        eventsInvalid.add(ActivityEvent(type = ActivityType.DRIVING, startTimeMs = t, endTimeMs = t + 2 * hr))
        t += 2 * hr
        // 20m rest (qualifies as >= 15m part 1)
        eventsInvalid.add(ActivityEvent(type = ActivityType.REST, startTimeMs = t, endTimeMs = t + 20 * min))
        t += 20 * min
        // Drive 2h
        eventsInvalid.add(ActivityEvent(type = ActivityType.DRIVING, startTimeMs = t, endTimeMs = t + 2 * hr))
        t += 2 * hr
        // 20m rest (NOT >= 30m -> must NOT reset!)
        eventsInvalid.add(ActivityEvent(type = ActivityType.REST, startTimeMs = t, endTimeMs = t + 20 * min))
        t += 20 * min

        val invalidState = TachoRulesEngine.calculate(eventsInvalid, nowMs = t)
        assertEquals(4 * hr, invalidState.breakProgress.continuousDrivingMs)
        assertEquals(30 * min, invalidState.breakProgress.remainingContinuousDrivingMs)
        assertTrue(invalidState.breakProgress.hasFirstSplit15m)

        // Now add a proper 30m rest -> MUST reset continuous driving to 0!
        val eventsValid = eventsInvalid + ActivityEvent(
            type = ActivityType.REST,
            startTimeMs = t,
            endTimeMs = t + 30 * min
        )
        val validState = TachoRulesEngine.calculate(eventsValid, nowMs = t + 30 * min)
        assertEquals(0L, validState.breakProgress.continuousDrivingMs)
        assertEquals(270 * min, validState.breakProgress.remainingContinuousDrivingMs)
        assertFalse(validState.breakProgress.hasFirstSplit15m)
    }

    @Test
    fun splitBreak_30Then15DoesNotReset() {
        var t = mondayUtc + 6 * hr
        val events = listOf(
            ActivityEvent(type = ActivityType.DRIVING, startTimeMs = t, endTimeMs = t + 2 * hr),
            ActivityEvent(type = ActivityType.REST, startTimeMs = t + 2 * hr, endTimeMs = t + 2 * hr + 30 * min),
            ActivityEvent(type = ActivityType.DRIVING, startTimeMs = t + 2 * hr + 30 * min, endTimeMs = t + 4 * hr + 30 * min),
            ActivityEvent(type = ActivityType.REST, startTimeMs = t + 4 * hr + 30 * min, endTimeMs = t + 4 * hr + 45 * min)
        )
        val state = TachoRulesEngine.calculate(events, nowMs = t + 4 * hr + 45 * min)
        assertEquals(4 * hr, state.breakProgress.continuousDrivingMs)
    }

    @Test
    fun biWeekly90hCapConstrainsCurrentWeek() {
        val lastWeekMon = mondayUtc - 7 * 24 * hr
        val events = listOf(
            // 50 hours driving last week
            ActivityEvent(type = ActivityType.DRIVING, startTimeMs = lastWeekMon + 8 * hr, endTimeMs = lastWeekMon + 58 * hr),
            // 45h weekly rest before this week
            ActivityEvent(type = ActivityType.REST, startTimeMs = lastWeekMon + 58 * hr, endTimeMs = mondayUtc + 6 * hr),
            // 5 hours driving this week
            ActivityEvent(type = ActivityType.DRIVING, startTimeMs = mondayUtc + 6 * hr, endTimeMs = mondayUtc + 11 * hr)
        )
        val state = TachoRulesEngine.calculate(events, nowMs = mondayUtc + 11 * hr)
        // 90h - 50h = 40h effective limit for this week (lower than 56h!)
        assertEquals(40 * hr, state.effectiveThisWeekLimitMs)
        assertEquals(35 * hr, state.thisWeekRemainingMs)
        assertEquals(35 * hr, state.twoWeekRemainingMs)
    }

    @Test
    fun splitDailyRest3hPlus9hDoesNotConsumeReducedRestQuota() {
        var t = mondayUtc
        val events = listOf(
            // Weekly rest ending Mon 06:00
            ActivityEvent(type = ActivityType.REST, startTimeMs = t - 45 * hr, endTimeMs = t + 6 * hr),
            // Drive 4h
            ActivityEvent(type = ActivityType.DRIVING, startTimeMs = t + 6 * hr, endTimeMs = t + 10 * hr),
            // 3h split rest in middle of shift
            ActivityEvent(type = ActivityType.REST, startTimeMs = t + 10 * hr, endTimeMs = t + 13 * hr),
            // Drive 4h
            ActivityEvent(type = ActivityType.DRIVING, startTimeMs = t + 13 * hr, endTimeMs = t + 17 * hr),
            // 9h rest (with earlier 3h = regular 3+9h daily rest!)
            ActivityEvent(type = ActivityType.REST, startTimeMs = t + 17 * hr, endTimeMs = t + 26 * hr),
            // Start next day driving
            ActivityEvent(type = ActivityType.DRIVING, startTimeMs = t + 26 * hr, endTimeMs = t + 27 * hr)
        )
        val state = TachoRulesEngine.calculate(events, nowMs = t + 27 * hr)
        assertEquals(0, state.reducedDailyRestsUsed)
        assertEquals(3, state.reducedDailyRestsRemaining)
    }

    @Test
    fun reducedWeeklyRestCalculatesExactDebtAnd3WeekDeadline() {
        val restStart = mondayUtc - 30 * hr
        val restEnd = mondayUtc // 30h reduced weekly rest -> 15h debt
        val events = listOf(
            ActivityEvent(type = ActivityType.REST, startTimeMs = restStart, endTimeMs = restEnd),
            ActivityEvent(type = ActivityType.DRIVING, startTimeMs = restEnd, endTimeMs = restEnd + 2 * hr)
        )
        val debts = TachoRulesEngine.detectReducedWeeklyRestDebts(events, emptyList(), restEnd + 2 * hr)
        assertEquals(1, debts.size)
        assertEquals(15 * hr, debts[0].debtMs)
        assertEquals(mondayUtc + 4L * 7L * 24L * hr, debts[0].deadlineUtcMs)
    }

    @Test
    fun ferryModeArticle9CalculatesClean11hCompletionAndLimits() {
        val start = mondayUtc + 20 * hr
        val ferry = FerrySession(id = 1L, restStartTimeMs = start, isActive = true)
        val events = listOf(
            ActivityEvent(type = ActivityType.REST, startTimeMs = start, endTimeMs = start + 2 * hr),
            ActivityEvent(type = ActivityType.DRIVING, startTimeMs = start + 2 * hr, endTimeMs = start + 2 * hr + 25 * min),
            ActivityEvent(type = ActivityType.REST, startTimeMs = start + 2 * hr + 25 * min, endTimeMs = start + 8 * hr + 25 * min),
            ActivityEvent(type = ActivityType.DRIVING, startTimeMs = start + 8 * hr + 25 * min, endTimeMs = start + 8 * hr + 45 * min),
            ActivityEvent(type = ActivityType.REST, startTimeMs = start + 8 * hr + 45 * min, endTimeMs = null)
        )
        val now = start + 9 * hr + 45 * min // 2h + 6h + 1h = 9h clean rest, 25m + 20m = 45m interruptions
        val status = TachoRulesEngine.calculateFerryStatus(ferry, events, now)
        assertTrue(status.isActive)
        assertFalse(status.isRuleViolated)
        assertEquals(2, status.interruptionsUsed)
        assertEquals(45 * min, status.interruptionUsedMs)
        assertEquals(15 * min, status.interruptionRemainingMs)
        assertEquals(9 * hr, status.cleanRestAccumulatedMs)
        assertEquals(now + 2 * hr, status.clean11hReadyAtMs)
    }

    @Test
    fun nightWorkOverlap22To06CrossingMidnight() {
        val utc = TimeZone.getTimeZone("UTC")
        // 21:00 -> 02:00 UTC next day (1h daytime + 4h night work)
        val start = mondayUtc + 21 * hr
        val end = mondayUtc + 26 * hr
        val overlap = TachoRulesEngine.overlapWithNightWindow(start, end, utc)
        assertEquals(4 * hr, overlap)
    }

    @Test
    fun shiftPureWorkAndWindowEndTimestamps() {
        val shiftStart = mondayUtc + 6 * hr
        val events = listOf(
            ActivityEvent(type = ActivityType.REST, startTimeMs = shiftStart - 11 * hr, endTimeMs = shiftStart),
            ActivityEvent(type = ActivityType.WORK, startTimeMs = shiftStart, endTimeMs = shiftStart + 45 * min),
            ActivityEvent(type = ActivityType.DRIVING, startTimeMs = shiftStart + 45 * min, endTimeMs = shiftStart + 3 * hr + 45 * min),
            ActivityEvent(type = ActivityType.AVAILABLE, startTimeMs = shiftStart + 3 * hr + 45 * min, endTimeMs = shiftStart + 4 * hr + 15 * min)
        )
        val state = TachoRulesEngine.calculate(events, nowMs = shiftStart + 4 * hr + 15 * min)
        // Pure work = 45m WORK + 3h DRIVING = 3h 45m (AVAILABLE excluded)
        assertEquals(3 * hr + 45 * min, state.shiftPureWorkMs)
        assertEquals(shiftStart + 13 * hr, state.regularWindow13hEndMs)
        assertEquals(shiftStart + 15 * hr, state.extendedWindow15hEndMs)
    }
}
