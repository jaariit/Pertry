package com.example.engine

import com.example.model.ActivityEvent
import com.example.model.ActivityType
import com.example.model.BreakProgress
import com.example.model.CompensationDebt
import com.example.model.FerrySession
import com.example.model.FerryStatus
import com.example.model.MonthlyReport
import com.example.model.ShiftMetrics
import com.example.model.ShiftRecord
import com.example.model.TachoCalculationState
import com.example.model.WeeklyRestStatus
import java.util.Calendar
import java.util.TimeZone
import kotlin.math.max
import kotlin.math.min

/**
 * Pure EU Regulation (EC) No 561/2006 Single Driver calculation engine.
 * All regulatory limits are computed strictly from UTC millisecond timestamps.
 */
object TachoRulesEngine {

    const val ONE_MINUTE_MS = 60_000L
    const val FIFTEEN_MINUTES_MS = 15 * ONE_MINUTE_MS
    const val THIRTY_MINUTES_MS = 30 * ONE_MINUTE_MS
    const val FORTY_FIVE_MINUTES_MS = 45 * ONE_MINUTE_MS
    const val ONE_HOUR_MS = 60 * ONE_MINUTE_MS

    const val CONTINUOUS_DRIVING_LIMIT_MS = 270 * ONE_MINUTE_MS // 4h 30m
    const val DAILY_DRIVING_STANDARD_MS = 9 * ONE_HOUR_MS       // 9h
    const val DAILY_DRIVING_EXTENDED_MS = 10 * ONE_HOUR_MS      // 10h
    const val MAX_EXTENDED_10H_DAYS_PER_WEEK = 2

    const val DAILY_WINDOW_REGULAR_MS = 13 * ONE_HOUR_MS        // 13h (leaves 11h rest in 24h)
    const val DAILY_WINDOW_EXTENDED_MS = 15 * ONE_HOUR_MS       // 15h (leaves 9h rest in 24h)

    const val SPLIT_DAILY_REST_PART1_MS = 3 * ONE_HOUR_MS       // 3h
    const val DAILY_REST_REDUCED_MS = 9 * ONE_HOUR_MS           // 9h
    const val DAILY_REST_REGULAR_MS = 11 * ONE_HOUR_MS          // 11h
    const val MAX_REDUCED_DAILY_RESTS_BETWEEN_WEEKLY = 3

    const val WEEKLY_DRIVING_LIMIT_MS = 56 * ONE_HOUR_MS        // 56h
    const val BIWEEKLY_DRIVING_LIMIT_MS = 90 * ONE_HOUR_MS      // 90h

    const val WEEKLY_REST_REDUCED_MS = 24 * ONE_HOUR_MS         // 24h
    const val WEEKLY_REST_REGULAR_MS = 45 * ONE_HOUR_MS         // 45h
    const val SIX_BY_24H_PERIOD_MS = 144 * ONE_HOUR_MS          // 6 x 24h

    const val FERRY_MAX_INTERRUPTIONS = 2
    const val FERRY_MAX_INTERRUPTION_TOTAL_MS = 60 * ONE_MINUTE_MS // 60 min

    data class DailyPeriod(
        val startMs: Long,
        val endMs: Long,
        val drivingMs: Long,
        val had3hSplitRest: Boolean,
        val endingRestMs: Long,
        val isReducedRest: Boolean,
        val isWeeklyRest: Boolean
    )

    /**
     * Main calculation entry point. Deterministic for any supplied [nowMs].
     */
    fun calculate(
        events: List<ActivityEvent>,
        nowMs: Long = System.currentTimeMillis(),
        activeFerrySession: FerrySession? = null,
        storedDebts: List<CompensationDebt> = emptyList()
    ): TachoCalculationState {
        val sorted = normalizeEvents(events, nowMs)
        if (sorted.isEmpty()) {
            return TachoCalculationState(
                nowMs = nowMs,
                currentActivity = ActivityType.REST,
                currentActivityStartMs = nowMs,
                currentActivityElapsedMs = 0L
            )
        }

        val currentEvent = sorted.last()
        val currentActivity = currentEvent.type
        val currentActivityStartMs = currentEvent.startTimeMs
        val currentActivityElapsedMs = (nowMs - currentActivityStartMs).coerceAtLeast(0L)

        // 1. Segment history into daily periods separated by qualified daily/weekly rests
        val history = analyzePeriods(sorted, nowMs, activeFerrySession)

        // 2. Continuous driving (4h 30m) + 15m/30m split break tracking
        val breakProgress = calculateBreakProgress(sorted, nowMs)

        // 3. Weekly & Bi-Weekly driving (UTC Monday 00:00 -> Sunday 24:00)
        val currentWeekStartUtc = getUtcWeekStartMs(nowMs)
        val lastWeekStartUtc = currentWeekStartUtc - 7 * 24 * ONE_HOUR_MS
        val thisWeekDrivingMs = sumActivityInRange(
            sorted, ActivityType.DRIVING, currentWeekStartUtc, nowMs, nowMs
        )
        val lastWeekDrivingMs = sumActivityInRange(
            sorted, ActivityType.DRIVING, lastWeekStartUtc, currentWeekStartUtc, nowMs
        )
        val twoWeekDrivingMs = thisWeekDrivingMs + lastWeekDrivingMs
        val effectiveThisWeekLimitMs = min(
            WEEKLY_DRIVING_LIMIT_MS,
            (BIWEEKLY_DRIVING_LIMIT_MS - lastWeekDrivingMs).coerceAtLeast(0L)
        )
        val thisWeekRemainingMs = (effectiveThisWeekLimitMs - thisWeekDrivingMs).coerceAtLeast(0L)
        val twoWeekRemainingMs = (BIWEEKLY_DRIVING_LIMIT_MS - twoWeekDrivingMs).coerceAtLeast(0L)

        // 4. Count 10h extended driving days used in current UTC calendar week
        val extended10hFromCompleted = history.completedPeriods.count { period ->
            period.startMs >= currentWeekStartUtc && period.drivingMs > DAILY_DRIVING_STANDARD_MS
        }
        val currentDailyDrivingMs = history.currentShiftDrivingMs
        val currentShiftStartedThisWeek = (history.currentShiftStartMs ?: nowMs) >= currentWeekStartUtc
        val currentCountsAs10h = currentShiftStartedThisWeek && currentDailyDrivingMs > DAILY_DRIVING_STANDARD_MS
        val extended10hDaysUsed = extended10hFromCompleted + if (currentCountsAs10h) 1 else 0
        val extended10hDaysRemaining = (MAX_EXTENDED_10H_DAYS_PER_WEEK - extended10hDaysUsed).coerceAtLeast(0)

        val canUse10hToday = extended10hDaysRemaining > 0 || currentCountsAs10h
        val effectiveDailyDrivingLimitMs = if (canUse10hToday) DAILY_DRIVING_EXTENDED_MS else DAILY_DRIVING_STANDARD_MS
        val dailyDrivingLimit9hRemainingMs = (DAILY_DRIVING_STANDARD_MS - currentDailyDrivingMs).coerceAtLeast(0L)
        val dailyDrivingLimit10hRemainingMs = (DAILY_DRIVING_EXTENDED_MS - currentDailyDrivingMs).coerceAtLeast(0L)
        val effectiveDailyDrivingRemainingMs = (effectiveDailyDrivingLimitMs - currentDailyDrivingMs).coerceAtLeast(0L)

        // 5. Reduced daily rests (9h..10h59m) used since last weekly rest
        val reducedDailyRestsUsed = history.reducedRestsSinceLastWeekly
        val reducedDailyRestsRemaining = (MAX_REDUCED_DAILY_RESTS_BETWEEN_WEEKLY - reducedDailyRestsUsed).coerceAtLeast(0)

        // 6. Daily work window (13h / 15h)
        val shiftStart = history.currentShiftStartMs
        val shiftWindowElapsedMs = if (shiftStart != null) (nowMs - shiftStart).coerceAtLeast(0L) else 0L
        val regularWindow13hRemainingMs = (DAILY_WINDOW_REGULAR_MS - shiftWindowElapsedMs).coerceAtLeast(0L)
        val extendedWindow15hRemainingMs = (DAILY_WINDOW_EXTENDED_MS - shiftWindowElapsedMs).coerceAtLeast(0L)
        val canUse15hWindow = reducedDailyRestsRemaining > 0 || history.hasSplitRest3hInCurrentShift
        val effectiveWindowLimitMs = if (canUse15hWindow) DAILY_WINDOW_EXTENDED_MS else DAILY_WINDOW_REGULAR_MS
        val effectiveWindowRemainingMs = (effectiveWindowLimitMs - shiftWindowElapsedMs).coerceAtLeast(0L)

        // 7. Ferry / Train mode (Article 9)
        val ferryStatus = calculateFerryStatus(activeFerrySession, sorted, nowMs)

        // 8. Current rest target estimation (11h regular or 9h if 3h split rest done)
        val currentRestGoalMs = if (history.hasSplitRest3hInCurrentShift) {
            DAILY_REST_REDUCED_MS
        } else {
            DAILY_REST_REGULAR_MS
        }
        val currentRestReadyAtMs = if (ferryStatus.isActive && ferryStatus.clean11hReadyAtMs != null) {
            ferryStatus.clean11hReadyAtMs
        } else if (currentActivity == ActivityType.REST) {
            val remaining = (currentRestGoalMs - currentActivityElapsedMs).coerceAtLeast(0L)
            nowMs + remaining
        } else {
            null
        }

        // 9. Weekly rest 6 x 24h deadline & compensation debts
        val lastWeeklyRestEndMs = history.lastWeeklyRestEndMs
        val sixBy24DeadlineMs = lastWeeklyRestEndMs?.let { it + SIX_BY_24H_PERIOD_MS }
        val remainingBeforeWeeklyRestMs = if (sixBy24DeadlineMs != null) {
            (sixBy24DeadlineMs - nowMs).coerceAtLeast(0L)
        } else {
            SIX_BY_24H_PERIOD_MS
        }
        val activeDebts = storedDebts.filter { !it.isCompensated }
        val weeklyRestStatus = WeeklyRestStatus(
            lastWeeklyRestEndMs = lastWeeklyRestEndMs,
            sixBy24DeadlineMs = sixBy24DeadlineMs,
            remainingBeforeWeeklyRestMs = remainingBeforeWeeklyRestMs,
            isWarningActive = sixBy24DeadlineMs != null && remainingBeforeWeeklyRestMs <= 24 * ONE_HOUR_MS,
            activeDebts = activeDebts,
            totalDebtMs = activeDebts.sumOf { it.debtMs }
        )

        // 10. Determine most urgent binding limit while driving
        val candidates = listOf(
            breakProgress.remainingContinuousDrivingMs to "4h 30m nepārtrauktā braukšana",
            dailyDrivingLimit9hRemainingMs.let { rem9 ->
                if (canUse10hToday && rem9 == 0L) dailyDrivingLimit10hRemainingMs to "10h pagarinātā dienas braukšana"
                else rem9 to "9h dienas braukšana"
            },
            effectiveWindowRemainingMs to if (canUse15hWindow) "15h darba laika logs" else "13h darba laika logs",
            thisWeekRemainingMs to "Nedēļas / 2 nedēļu limits"
        )
        val binding = candidates.minByOrNull { it.first } ?: (breakProgress.remainingContinuousDrivingMs to "4h 30m pauze")

        return TachoCalculationState(
            nowMs = nowMs,
            currentActivity = currentActivity,
            currentActivityStartMs = currentActivityStartMs,
            currentActivityElapsedMs = currentActivityElapsedMs,
            breakProgress = breakProgress,
            dailyDrivingMs = currentDailyDrivingMs,
            dailyDrivingLimit9hRemainingMs = dailyDrivingLimit9hRemainingMs,
            dailyDrivingLimit10hRemainingMs = dailyDrivingLimit10hRemainingMs,
            effectiveDailyDrivingLimitMs = effectiveDailyDrivingLimitMs,
            effectiveDailyDrivingRemainingMs = effectiveDailyDrivingRemainingMs,
            extended10hDaysUsed = extended10hDaysUsed,
            extended10hDaysRemaining = extended10hDaysRemaining,
            shiftWindowStartMs = shiftStart,
            shiftWindowElapsedMs = shiftWindowElapsedMs,
            shiftPureWorkMs = history.currentShiftDrivingMs + history.currentShiftOtherWorkMs,
            regularWindow13hEndMs = shiftStart?.let { it + DAILY_WINDOW_REGULAR_MS },
            extendedWindow15hEndMs = shiftStart?.let { it + DAILY_WINDOW_EXTENDED_MS },
            regularWindow13hRemainingMs = regularWindow13hRemainingMs,
            extendedWindow15hRemainingMs = extendedWindow15hRemainingMs,
            effectiveWindowLimitMs = effectiveWindowLimitMs,
            effectiveWindowRemainingMs = effectiveWindowRemainingMs,
            hasSplitRest3hInShift = history.hasSplitRest3hInCurrentShift,
            reducedDailyRestsUsed = reducedDailyRestsUsed,
            reducedDailyRestsRemaining = reducedDailyRestsRemaining,
            currentRestGoalMs = currentRestGoalMs,
            currentRestReadyAtMs = currentRestReadyAtMs,
            thisWeekDrivingMs = thisWeekDrivingMs,
            lastWeekDrivingMs = lastWeekDrivingMs,
            twoWeekDrivingMs = twoWeekDrivingMs,
            effectiveThisWeekLimitMs = effectiveThisWeekLimitMs,
            thisWeekRemainingMs = thisWeekRemainingMs,
            twoWeekRemainingMs = twoWeekRemainingMs,
            weeklyRestStatus = weeklyRestStatus,
            ferryStatus = ferryStatus,
            nextBindingDrivingLimitMs = binding.first,
            nextBindingLimitReason = binding.second
        )
    }

    /**
     * Strict 4h30m continuous driving + 45m OR (15m followed by 30m) split break logic.
     * Note: 20m + 20m will NOT reset because Part 2 MUST be >= 30m!
     */
    fun calculateBreakProgress(events: List<ActivityEvent>, nowMs: Long): BreakProgress {
        var continuousDrivingMs = 0L
        var hasFirstSplit15m = false
        var currentRestStreakMs = 0L

        fun finalizeRestStreak() {
            if (currentRestStreakMs <= 0L) return
            when {
                currentRestStreakMs >= FORTY_FIVE_MINUTES_MS -> {
                    continuousDrivingMs = 0L
                    hasFirstSplit15m = false
                }
                hasFirstSplit15m && currentRestStreakMs >= THIRTY_MINUTES_MS -> {
                    continuousDrivingMs = 0L
                    hasFirstSplit15m = false
                }
                !hasFirstSplit15m && continuousDrivingMs > 0L && currentRestStreakMs >= FIFTEEN_MINUTES_MS -> {
                    hasFirstSplit15m = true
                }
            }
            currentRestStreakMs = 0L
        }

        for (event in events) {
            val dur = event.durationAt(nowMs)
            when (event.type) {
                ActivityType.DRIVING -> {
                    finalizeRestStreak()
                    continuousDrivingMs += dur
                }
                ActivityType.REST -> {
                    currentRestStreakMs += dur
                }
                ActivityType.WORK, ActivityType.AVAILABLE -> {
                    finalizeRestStreak()
                }
            }
        }

        // Evaluate active/tail REST streak live without erroneously double-counting it
        val ongoingRestMs = currentRestStreakMs
        if (ongoingRestMs >= FORTY_FIVE_MINUTES_MS || (hasFirstSplit15m && ongoingRestMs >= THIRTY_MINUTES_MS)) {
            continuousDrivingMs = 0L
            hasFirstSplit15m = false
        }

        val targetBreakMs = if (hasFirstSplit15m) THIRTY_MINUTES_MS else FORTY_FIVE_MINUTES_MS
        val remainingBreakMs = if (continuousDrivingMs == 0L) {
            0L
        } else {
            (targetBreakMs - ongoingRestMs).coerceAtLeast(0L)
        }
        val effectiveHasFirstSplit = hasFirstSplit15m ||
            (continuousDrivingMs > 0L && ongoingRestMs >= FIFTEEN_MINUTES_MS && ongoingRestMs < FORTY_FIVE_MINUTES_MS)

        return BreakProgress(
            continuousDrivingMs = continuousDrivingMs,
            remainingContinuousDrivingMs = (CONTINUOUS_DRIVING_LIMIT_MS - continuousDrivingMs).coerceAtLeast(0L),
            hasFirstSplit15m = effectiveHasFirstSplit,
            currentBreakAccumulatedMs = ongoingRestMs,
            requiredRemainingBreakMs = remainingBreakMs,
            isBreakSatisfied = continuousDrivingMs == 0L
        )
    }

    /**
     * Article 9 Ferry/Train rule:
     * Regular 11h daily rest may be interrupted max 2 times for a combined max of 60 minutes.
     */
    fun calculateFerryStatus(
        session: FerrySession?,
        events: List<ActivityEvent>,
        nowMs: Long
    ): FerryStatus {
        if (session == null || !session.isActive) {
            return FerryStatus(isActive = false)
        }

        // Accumulate clean REST vs interruption time since session.restStartTimeMs
        var cleanRestMs = 0L
        var interruptionsCount = 0
        var totalInterruptionMs = 0L
        var inInterruption = false

        for (event in events) {
            val start = max(event.startTimeMs, session.restStartTimeMs)
            val end = min(event.endTimeMs ?: nowMs, nowMs)
            if (end <= start) continue
            val dur = end - start

            if (event.type == ActivityType.REST) {
                cleanRestMs += dur
                inInterruption = false
            } else {
                if (!inInterruption) {
                    interruptionsCount++
                    inInterruption = true
                }
                totalInterruptionMs += dur
            }
        }

        val usedCount = max(interruptionsCount, session.interruptionsCount)
        val usedInterruptionMs = max(totalInterruptionMs, session.totalInterruptionMs)
        val remainingInterruptionMs = (FERRY_MAX_INTERRUPTION_TOTAL_MS - usedInterruptionMs).coerceAtLeast(0L)
        val violated = usedCount > FERRY_MAX_INTERRUPTIONS || usedInterruptionMs > FERRY_MAX_INTERRUPTION_TOTAL_MS
        val remainingCleanRestMs = (DAILY_REST_REGULAR_MS - cleanRestMs).coerceAtLeast(0L)
        val readyAtMs = nowMs + remainingCleanRestMs

        return FerryStatus(
            isActive = true,
            isInterrupted = inInterruption,
            interruptionsUsed = usedCount,
            maxInterruptions = FERRY_MAX_INTERRUPTIONS,
            interruptionUsedMs = usedInterruptionMs,
            interruptionRemainingMs = remainingInterruptionMs,
            cleanRestAccumulatedMs = cleanRestMs,
            clean11hReadyAtMs = readyAtMs,
            isRuleViolated = violated
        )
    }

    /**
     * Detects any newly completed reduced weekly rest (24h <= duration < 45h) and generates
     * a CompensationDebt with deadline at the end of the 3rd following calendar week (Sunday 24:00 UTC).
     */
    fun detectReducedWeeklyRestDebts(
        events: List<ActivityEvent>,
        existingDebts: List<CompensationDebt>,
        nowMs: Long
    ): List<CompensationDebt> {
        val sorted = normalizeEvents(events, nowMs)
        val newDebts = mutableListOf<CompensationDebt>()
        var restStreakStart: Long? = null
        var restStreakEnd: Long? = null

        fun flushRestStreak(isClosed: Boolean) {
            val start = restStreakStart ?: return
            val end = restStreakEnd ?: return
            val dur = end - start
            if (isClosed && dur >= WEEKLY_REST_REDUCED_MS && dur < WEEKLY_REST_REGULAR_MS) {
                val alreadyTracked = existingDebts.any {
                    kotlin.math.abs(it.weekEndTimestampMs - end) < ONE_HOUR_MS
                }
                if (!alreadyTracked) {
                    val debtMs = WEEKLY_REST_REGULAR_MS - dur
                    val deadlineUtcMs = calculateCompensationDeadlineUtcMs(end)
                    newDebts.add(
                        CompensationDebt(
                            weekEndTimestampMs = end,
                            actualRestMs = dur,
                            debtMs = debtMs,
                            deadlineUtcMs = deadlineUtcMs,
                            isCompensated = false
                        )
                    )
                }
            }
            restStreakStart = null
            restStreakEnd = null
        }

        for (event in sorted) {
            if (event.type == ActivityType.REST) {
                if (restStreakStart == null) restStreakStart = event.startTimeMs
                restStreakEnd = event.endTimeMs ?: nowMs
            } else {
                flushRestStreak(isClosed = true)
            }
        }
        // Only closed streaks generate finalized debt
        return newDebts
    }

    /**
     * Deadline is the end of the 3rd week following the week in which the reduced weekly rest was taken.
     * In UTC calendar weeks (Monday 00:00 -> Sunday 24:00), this is currentWeekStart + 4 weeks.
     */
    fun calculateCompensationDeadlineUtcMs(reducedRestEndUtcMs: Long): Long {
        val weekStart = getUtcWeekStartMs(reducedRestEndUtcMs)
        return weekStart + 4L * 7L * 24L * ONE_HOUR_MS
    }

    /**
     * Returns Monday 00:00:00.000 UTC of the calendar week containing [timestampMs].
     */
    fun getUtcWeekStartMs(timestampMs: Long): Long {
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            firstDayOfWeek = Calendar.MONDAY
            timeInMillis = timestampMs
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            val dayOfWeek = get(Calendar.DAY_OF_WEEK)
            val daysFromMonday = when (dayOfWeek) {
                Calendar.MONDAY -> 0
                Calendar.TUESDAY -> 1
                Calendar.WEDNESDAY -> 2
                Calendar.THURSDAY -> 3
                Calendar.FRIDAY -> 4
                Calendar.SATURDAY -> 5
                Calendar.SUNDAY -> 6
                else -> 0
            }
            add(Calendar.DAY_OF_MONTH, -daysFromMonday)
        }
        return cal.timeInMillis
    }

    /**
     * Computes exact overlap of work/driving events with local night hours [22:00, 06:00].
     */
    fun calculateNightWorkMs(
        events: List<ActivityEvent>,
        rangeStartMs: Long,
        rangeEndMs: Long,
        timeZone: TimeZone = TimeZone.getDefault()
    ): Long {
        var nightMs = 0L
        for (event in events) {
            if (event.type != ActivityType.DRIVING && event.type != ActivityType.WORK) continue
            val segStart = max(event.startTimeMs, rangeStartMs)
            val segEnd = min(event.endTimeMs ?: rangeEndMs, rangeEndMs)
            if (segEnd <= segStart) continue
            nightMs += overlapWithNightWindow(segStart, segEnd, timeZone)
        }
        return nightMs
    }

    fun overlapWithNightWindow(startMs: Long, endMs: Long, timeZone: TimeZone): Long {
        if (endMs <= startMs) return 0L
        val cal = Calendar.getInstance(timeZone).apply {
            timeInMillis = startMs
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            add(Calendar.DAY_OF_MONTH, -1) // Start one day prior to catch 22:00->06:00 crossing midnight
        }

        var totalOverlap = 0L
        while (cal.timeInMillis < endMs) {
            val dayStart = cal.timeInMillis
            val nightStart = dayStart + 22 * ONE_HOUR_MS
            val nightEnd = dayStart + 30 * ONE_HOUR_MS // next day 06:00

            val overlapStart = max(startMs, nightStart)
            val overlapEnd = min(endMs, nightEnd)
            if (overlapEnd > overlapStart) {
                totalOverlap += (overlapEnd - overlapStart)
            }
            cal.add(Calendar.DAY_OF_MONTH, 1)
        }
        return totalOverlap
    }

    /**
     * Calculates detailed metrics for a list of shifts and produces a monthly payroll/duty report.
     */
    fun calculateMonthlyReport(
        year: Int,
        month: Int, // 1..12
        shifts: List<ShiftRecord>,
        events: List<ActivityEvent>,
        nowMs: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault()
    ): MonthlyReport {
        val cal = Calendar.getInstance(timeZone).apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, month - 1)
            set(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val monthStart = cal.timeInMillis
        cal.add(Calendar.MONTH, 1)
        val monthEnd = cal.timeInMillis

        val monthShifts = shifts.filter { shift ->
            val end = shift.endTimeMs ?: nowMs
            end > monthStart && shift.startTimeMs < monthEnd
        }.sortedByDescending { it.startTimeMs }

        val metricsList = monthShifts.map { shift ->
            val sStart = max(shift.startTimeMs, monthStart)
            val sEnd = min(shift.endTimeMs ?: nowMs, monthEnd)
            val driving = sumActivityInRange(events, ActivityType.DRIVING, sStart, sEnd, nowMs)
            val work = sumActivityInRange(events, ActivityType.WORK, sStart, sEnd, nowMs)
            val available = sumActivityInRange(events, ActivityType.AVAILABLE, sStart, sEnd, nowMs)
            val rest = sumActivityInRange(events, ActivityType.REST, sStart, sEnd, nowMs)
            val night = calculateNightWorkMs(events, sStart, sEnd, timeZone)
            ShiftMetrics(
                shift = shift,
                drivingMs = driving,
                workMs = work,
                availableMs = available,
                restMs = rest,
                nightWorkMs = night,
                totalDutyMs = driving + work + available,
                distanceKm = shift.distanceKm
            )
        }

        // Count unique calendar days marked as per diem
        val perDiemDayKeys = mutableSetOf<Int>()
        val dayCal = Calendar.getInstance(timeZone)
        for (m in metricsList) {
            if (m.shift.isPerDiemDay) {
                dayCal.timeInMillis = m.shift.startTimeMs
                perDiemDayKeys.add(dayCal.get(Calendar.DAY_OF_YEAR))
            }
        }

        return MonthlyReport(
            year = year,
            month = month,
            totalDrivingMs = metricsList.sumOf { it.drivingMs },
            totalWorkMs = metricsList.sumOf { it.workMs },
            totalDutyMs = metricsList.sumOf { it.totalDutyMs },
            totalNightWorkMs = metricsList.sumOf { it.nightWorkMs },
            totalDistanceKm = metricsList.sumOf { it.distanceKm },
            perDiemDays = perDiemDayKeys.size,
            shiftMetrics = metricsList
        )
    }

    private data class PeriodAnalysisResult(
        val completedPeriods: List<DailyPeriod>,
        val currentShiftStartMs: Long?,
        val currentShiftDrivingMs: Long,
        val currentShiftOtherWorkMs: Long,
        val hasSplitRest3hInCurrentShift: Boolean,
        val reducedRestsSinceLastWeekly: Int,
        val lastWeeklyRestEndMs: Long?
    )

    private fun analyzePeriods(
        sorted: List<ActivityEvent>,
        nowMs: Long,
        activeFerrySession: FerrySession?
    ): PeriodAnalysisResult {
        val completedPeriods = mutableListOf<DailyPeriod>()
        var shiftStartMs: Long? = null
        var shiftDrivingMs = 0L
        var shiftOtherWorkMs = 0L
        var had3hSplitRest = false
        var restStreakStartMs: Long? = null
        var restStreakDurationMs = 0L
        var reducedRestsSinceLastWeekly = 0
        var lastWeeklyRestEndMs: Long? = null

        fun handleQualifiedRest(restEndMs: Long, restDurationMs: Long) {
            val isWeekly = restDurationMs >= WEEKLY_REST_REDUCED_MS
            val isRegularDaily = restDurationMs >= DAILY_REST_REGULAR_MS ||
                (had3hSplitRest && restDurationMs >= DAILY_REST_REDUCED_MS)
            val isReducedDaily = !isWeekly && !isRegularDaily && restDurationMs >= DAILY_REST_REDUCED_MS

            if (shiftStartMs != null) {
                completedPeriods.add(
                    DailyPeriod(
                        startMs = shiftStartMs!!,
                        endMs = restStreakStartMs ?: restEndMs,
                        drivingMs = shiftDrivingMs,
                        had3hSplitRest = had3hSplitRest,
                        endingRestMs = restDurationMs,
                        isReducedRest = isReducedDaily,
                        isWeeklyRest = isWeekly
                    )
                )
            }

            if (isWeekly) {
                reducedRestsSinceLastWeekly = 0
                lastWeeklyRestEndMs = restEndMs
            } else if (isReducedDaily) {
                reducedRestsSinceLastWeekly++
            }

            shiftStartMs = null
            shiftDrivingMs = 0L
            shiftOtherWorkMs = 0L
            had3hSplitRest = false
        }

        for (event in sorted) {
            val dur = event.durationAt(nowMs)

            if (event.type == ActivityType.REST) {
                if (restStreakStartMs == null) {
                    restStreakStartMs = event.startTimeMs
                }
                restStreakDurationMs += dur
            } else {
                // Non-rest activity started -> evaluate preceding rest streak
                if (restStreakDurationMs >= DAILY_REST_REDUCED_MS) {
                    handleQualifiedRest(event.startTimeMs, restStreakDurationMs)
                } else if (restStreakDurationMs >= SPLIT_DAILY_REST_PART1_MS && shiftStartMs != null) {
                    had3hSplitRest = true
                }
                restStreakStartMs = null
                restStreakDurationMs = 0L

                if (shiftStartMs == null) {
                    shiftStartMs = event.startTimeMs
                }
                when (event.type) {
                    ActivityType.DRIVING -> shiftDrivingMs += dur
                    ActivityType.WORK -> shiftOtherWorkMs += dur
                    else -> Unit
                }
            }
        }

        // Check if an ongoing REST at the tail of the list has already completed a qualified daily/weekly rest
        if (restStreakDurationMs >= DAILY_REST_REDUCED_MS) {
            val lastEnd = sorted.last().endTimeMs ?: nowMs
            handleQualifiedRest(lastEnd, restStreakDurationMs)
        } else if (restStreakDurationMs >= SPLIT_DAILY_REST_PART1_MS && shiftStartMs != null) {
            had3hSplitRest = true
        }

        // Handle completed Ferry Art. 9 regular rest (11h pure rest across interruptions)
        if (activeFerrySession != null && activeFerrySession.isActive) {
            val ferry = calculateFerryStatus(activeFerrySession, sorted, nowMs)
            if (!ferry.isRuleViolated && ferry.cleanRestAccumulatedMs >= DAILY_REST_REGULAR_MS) {
                shiftStartMs = null
                shiftDrivingMs = 0L
                shiftOtherWorkMs = 0L
                had3hSplitRest = false
            }
        }

        return PeriodAnalysisResult(
            completedPeriods = completedPeriods,
            currentShiftStartMs = shiftStartMs,
            currentShiftDrivingMs = shiftDrivingMs,
            currentShiftOtherWorkMs = shiftOtherWorkMs,
            hasSplitRest3hInCurrentShift = had3hSplitRest,
            reducedRestsSinceLastWeekly = reducedRestsSinceLastWeekly,
            lastWeeklyRestEndMs = lastWeeklyRestEndMs
        )
    }

    private fun normalizeEvents(events: List<ActivityEvent>, nowMs: Long): List<ActivityEvent> {
        return events
            .filter { it.startTimeMs <= nowMs }
            .sortedBy { it.startTimeMs }
    }

    fun sumActivityInRange(
        events: List<ActivityEvent>,
        type: ActivityType,
        rangeStartMs: Long,
        rangeEndMs: Long,
        nowMs: Long
    ): Long {
        var total = 0L
        for (event in events) {
            if (event.type != type) continue
            val start = max(event.startTimeMs, rangeStartMs)
            val end = min(event.endTimeMs ?: nowMs, rangeEndMs)
            if (end > start) {
                total += (end - start)
            }
        }
        return total
    }

    fun formatDurationHm(ms: Long): String {
        val totalMinutes = (ms.coerceAtLeast(0L) / ONE_MINUTE_MS)
        val hours = totalMinutes / 60
        val minutes = totalMinutes % 60
        return String.format("%dh %02dm", hours, minutes)
    }

    fun formatDurationHms(ms: Long): String {
        val totalSeconds = (ms.coerceAtLeast(0L) / 1000L)
        val hours = totalSeconds / 3600
        val minutes = (totalSeconds % 3600) / 60
        val seconds = totalSeconds % 60
        return String.format("%02d:%02d:%02d", hours, minutes, seconds)
    }
}
