package com.example.model

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.squareup.moshi.JsonClass

enum class ActivityType(val labelLv: String, val shortCode: String) {
    DRIVING("BRAUKŠANA", "BR"),
    WORK("CITS DARBS", "CD"),
    AVAILABLE("GATAVĪBA", "GT"),
    REST("PAUZE / GULTA", "PG")
}

@JsonClass(generateAdapter = true)
@Entity(
    tableName = "activity_events",
    indices = [Index(value = ["startTimeMs"])]
)
data class ActivityEvent(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val type: ActivityType,
    val startTimeMs: Long,
    val endTimeMs: Long? = null,
    val source: String = "MANUAL",
    val note: String = "",
    val countryCode: String? = null
) {
    fun durationAt(nowMs: Long): Long {
        val end = endTimeMs ?: nowMs
        return (end - startTimeMs).coerceAtLeast(0L)
    }
}

@JsonClass(generateAdapter = true)
@Entity(
    tableName = "shift_records",
    indices = [Index(value = ["startTimeMs"])]
)
data class ShiftRecord(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val startTimeMs: Long,
    val endTimeMs: Long? = null,
    val startOdometerKm: Double = 0.0,
    val endOdometerKm: Double? = null,
    val startCountryCode: String = "LV",
    val endCountryCode: String? = null,
    val notes: String = "",
    val isPerDiemDay: Boolean = true
) {
    val distanceKm: Double
        get() = if (endOdometerKm != null && endOdometerKm >= startOdometerKm) {
            endOdometerKm - startOdometerKm
        } else {
            0.0
        }
}

@JsonClass(generateAdapter = true)
@Entity(
    tableName = "gps_points",
    indices = [Index(value = ["timestampMs"])]
)
data class GpsPoint(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val lat: Double,
    val lng: Double,
    val speedKmh: Float,
    val accuracyMeters: Float = 0f,
    val timestampMs: Long,
    val activity: ActivityType,
    val isTunnelInterpolated: Boolean = false
)

@JsonClass(generateAdapter = true)
@Entity(tableName = "ferry_sessions")
data class FerrySession(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val restStartTimeMs: Long,
    val isActive: Boolean = true,
    val interruptionsCount: Int = 0,
    val totalInterruptionMs: Long = 0L,
    val currentInterruptionStartMs: Long? = null,
    val completedAtMs: Long? = null
)

@JsonClass(generateAdapter = true)
@Entity(tableName = "compensation_debts")
data class CompensationDebt(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val weekEndTimestampMs: Long,
    val actualRestMs: Long,
    val debtMs: Long,
    val deadlineUtcMs: Long,
    val isCompensated: Boolean = false,
    val compensatedAtMs: Long? = null
)

@JsonClass(generateAdapter = true)
data class TachoBackupPayload(
    val version: Int = 1,
    val exportedAtUtcMs: Long,
    val events: List<ActivityEvent>,
    val shifts: List<ShiftRecord>,
    val gpsPoints: List<GpsPoint>,
    val ferrySessions: List<FerrySession>,
    val compensationDebts: List<CompensationDebt>
)

data class BreakProgress(
    val continuousDrivingMs: Long = 0L,
    val remainingContinuousDrivingMs: Long = 270 * 60_000L,
    val hasFirstSplit15m: Boolean = false,
    val currentBreakAccumulatedMs: Long = 0L,
    val requiredRemainingBreakMs: Long = 45 * 60_000L,
    val isBreakSatisfied: Boolean = false
)

data class FerryStatus(
    val isActive: Boolean = false,
    val isInterrupted: Boolean = false,
    val interruptionsUsed: Int = 0,
    val maxInterruptions: Int = 2,
    val interruptionUsedMs: Long = 0L,
    val interruptionRemainingMs: Long = 60 * 60_000L,
    val cleanRestAccumulatedMs: Long = 0L,
    val clean11hReadyAtMs: Long? = null,
    val isRuleViolated: Boolean = false
)

data class WeeklyRestStatus(
    val lastWeeklyRestEndMs: Long? = null,
    val sixBy24DeadlineMs: Long? = null,
    val remainingBeforeWeeklyRestMs: Long = 144 * 3600_000L,
    val isWarningActive: Boolean = false,
    val activeDebts: List<CompensationDebt> = emptyList(),
    val totalDebtMs: Long = 0L
)

data class TachoCalculationState(
    val nowMs: Long = 0L,
    val currentActivity: ActivityType = ActivityType.REST,
    val currentActivityStartMs: Long = 0L,
    val currentActivityElapsedMs: Long = 0L,

    // 4h 30m Continuous Driving
    val breakProgress: BreakProgress = BreakProgress(),

    // Daily Driving (9h / 10h)
    val dailyDrivingMs: Long = 0L,
    val dailyDrivingLimit9hRemainingMs: Long = 9 * 3600_000L,
    val dailyDrivingLimit10hRemainingMs: Long = 10 * 3600_000L,
    val effectiveDailyDrivingLimitMs: Long = 9 * 3600_000L,
    val effectiveDailyDrivingRemainingMs: Long = 9 * 3600_000L,
    val extended10hDaysUsed: Int = 0,
    val extended10hDaysRemaining: Int = 2,

    // Daily Work Window (13h / 15h) & Daily Rests (11h / 9h / 3+9h)
    val shiftWindowStartMs: Long? = null,
    val shiftWindowElapsedMs: Long = 0L,
    val shiftPureWorkMs: Long = 0L,
    val regularWindow13hEndMs: Long? = null,
    val extendedWindow15hEndMs: Long? = null,
    val regularWindow13hRemainingMs: Long = 13 * 3600_000L,
    val extendedWindow15hRemainingMs: Long = 15 * 3600_000L,
    val effectiveWindowLimitMs: Long = 13 * 3600_000L,
    val effectiveWindowRemainingMs: Long = 13 * 3600_000L,
    val hasSplitRest3hInShift: Boolean = false,
    val reducedDailyRestsUsed: Int = 0,
    val reducedDailyRestsRemaining: Int = 3,
    val currentRestGoalMs: Long = 11 * 3600_000L,
    val currentRestReadyAtMs: Long? = null,

    // Weekly (56h) & Bi-Weekly (90h)
    val thisWeekDrivingMs: Long = 0L,
    val lastWeekDrivingMs: Long = 0L,
    val twoWeekDrivingMs: Long = 0L,
    val effectiveThisWeekLimitMs: Long = 56 * 3600_000L,
    val thisWeekRemainingMs: Long = 56 * 3600_000L,
    val twoWeekRemainingMs: Long = 90 * 3600_000L,

    // Weekly rest & Ferry
    val weeklyRestStatus: WeeklyRestStatus = WeeklyRestStatus(),
    val ferryStatus: FerryStatus = FerryStatus(),

    // Next binding limit for quick display
    val nextBindingDrivingLimitMs: Long = 270 * 60_000L,
    val nextBindingLimitReason: String = "4h 30m nepārtrauktā braukšana"
)

data class ShiftMetrics(
    val shift: ShiftRecord,
    val drivingMs: Long,
    val workMs: Long,
    val availableMs: Long,
    val restMs: Long,
    val nightWorkMs: Long,
    val totalDutyMs: Long,
    val distanceKm: Double
)

data class MonthlyReport(
    val year: Int,
    val month: Int, // 1..12
    val totalDrivingMs: Long,
    val totalWorkMs: Long,
    val totalDutyMs: Long,
    val totalNightWorkMs: Long,
    val totalDistanceKm: Double,
    val perDiemDays: Int,
    val shiftMetrics: List<ShiftMetrics>
)

data class AppSettings(
    val oledNightMode: Boolean = false,
    val autoTachoEnabled: Boolean = true,
    val tunnelGuardEnabled: Boolean = true,
    val keepScreenOnDuringShift: Boolean = true,
    val alert30MinEnabled: Boolean = true,
    val alert15MinEnabled: Boolean = true,
    val voiceAlertsEnabled: Boolean = true,
    val soundAlertsEnabled: Boolean = true,
    val customAlertSoundUri: String? = null,
    val customAlertSoundName: String? = null,
    val defaultCountryCode: String = "LV"
)

data class CountryOption(val code: String, val nameLv: String)

val EUROPEAN_COUNTRIES: List<CountryOption> = listOf(
    CountryOption("LV", "Latvija"),
    CountryOption("LT", "Lietuva"),
    CountryOption("EE", "Igaunija"),
    CountryOption("PL", "Polija"),
    CountryOption("DE", "Vācija"),
    CountryOption("FR", "Francija"),
    CountryOption("ES", "Spānija"),
    CountryOption("PT", "Portugāle"),
    CountryOption("IE", "Īrija"),
    CountryOption("GB", "Apvienotā Karaliste"),
    CountryOption("NL", "Nīderlande"),
    CountryOption("BE", "Beļģija"),
    CountryOption("IT", "Itālija"),
    CountryOption("AT", "Austrija"),
    CountryOption("CZ", "Čehija"),
    CountryOption("SE", "Zviedrija"),
    CountryOption("NO", "Norvēģija"),
    CountryOption("DK", "Dānija"),
    CountryOption("FI", "Somija"),
    CountryOption("CH", "Šveice")
)
