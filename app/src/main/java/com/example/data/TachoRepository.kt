package com.example.data

import android.content.Context
import android.net.Uri
import com.example.engine.TachoRulesEngine
import com.example.model.ActivityEvent
import com.example.model.ActivityType
import com.example.model.CompensationDebt
import com.example.model.FerrySession
import com.example.model.GpsPoint
import com.example.model.ShiftRecord
import com.example.model.TachoBackupPayload
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

class TachoRepository(
    private val database: TachoDatabase,
    private val settingsStore: SettingsDataStore
) {
    private val eventDao = database.activityEventDao()
    private val shiftDao = database.shiftRecordDao()
    private val gpsDao = database.gpsPointDao()
    private val ferryDao = database.ferrySessionDao()
    private val debtDao = database.compensationDebtDao()

    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    val eventsFlow: Flow<List<ActivityEvent>> = eventDao.observeAll()
    val shiftsFlow: Flow<List<ShiftRecord>> = shiftDao.observeAll()
    val activeShiftFlow: Flow<ShiftRecord?> = shiftDao.observeActiveShift()
    val gpsPointsFlow: Flow<List<GpsPoint>> = gpsDao.observeAll()
    val activeFerryFlow: Flow<FerrySession?> = ferryDao.observeActiveSession()
    val debtsFlow: Flow<List<CompensationDebt>> = debtDao.observeAll()
    val settingsFlow = settingsStore.settingsFlow

    suspend fun ensureInitialEventIfEmpty(nowMs: Long = System.currentTimeMillis()) {
        val existing = eventDao.getAllSnapshot()
        if (existing.isEmpty()) {
            eventDao.insert(
                ActivityEvent(
                    type = ActivityType.REST,
                    startTimeMs = nowMs - 11 * TachoRulesEngine.ONE_HOUR_MS,
                    endTimeMs = null,
                    source = "INIT",
                    note = "Sākotnējā atpūta"
                )
            )
        }
    }

    /**
     * Switches the active tachograph activity cleanly, closing the prior open event and
     * automatically syncing any active Ferry/Train session or reduced weekly rest debt detection.
     */
    suspend fun switchActivity(
        newType: ActivityType,
        nowMs: Long = System.currentTimeMillis(),
        source: String = "MANUAL",
        note: String = "",
        countryCode: String? = null
    ) {
        val current = eventDao.getActiveEvent()
        if (current != null && current.type == newType) return

        if (current != null) {
            val closedEnd = maxOf(nowMs, current.startTimeMs + 1000L)
            eventDao.update(current.copy(endTimeMs = closedEnd))
        }

        eventDao.insert(
            ActivityEvent(
                type = newType,
                startTimeMs = nowMs,
                endTimeMs = null,
                source = source,
                note = note,
                countryCode = countryCode
            )
        )

        // Update active ferry session interruption counters if ferry mode is ON
        val ferry = ferryDao.getActiveSession()
        if (ferry != null && ferry.isActive) {
            if (newType != ActivityType.REST && ferry.currentInterruptionStartMs == null) {
                ferryDao.update(
                    ferry.copy(
                        interruptionsCount = ferry.interruptionsCount + 1,
                        currentInterruptionStartMs = nowMs
                    )
                )
            } else if (newType == ActivityType.REST && ferry.currentInterruptionStartMs != null) {
                val added = (nowMs - ferry.currentInterruptionStartMs).coerceAtLeast(0L)
                ferryDao.update(
                    ferry.copy(
                        totalInterruptionMs = ferry.totalInterruptionMs + added,
                        currentInterruptionStartMs = null
                    )
                )
            }
        }

        // Detect newly completed reduced weekly rests
        val allEvents = eventDao.getAllSnapshot()
        val existingDebts = debtDao.getAllSnapshot()
        val newlyDetected = TachoRulesEngine.detectReducedWeeklyRestDebts(allEvents, existingDebts, nowMs)
        if (newlyDetected.isNotEmpty()) {
            debtDao.insertAll(newlyDetected)
        }
    }

    /**
     * Shifts the start timestamp of the currently active activity backward by [minutesBack]
     * (e.g. -5m, -15m, -30m quick cockpit adjustments) and trims/adjusts the preceding event cleanly.
     */
    suspend fun adjustCurrentActivityStartBack(minutesBack: Int, nowMs: Long = System.currentTimeMillis()) {
        val deltaMs = minutesBack * TachoRulesEngine.ONE_MINUTE_MS
        val all = eventDao.getAllSnapshot().sortedBy { it.startTimeMs }
        val active = all.lastOrNull() ?: return
        val newStart = (active.startTimeMs - deltaMs).coerceAtLeast(0L)

        // Trim or remove overlapping earlier events
        for (i in 0 until all.size - 1) {
            val prev = all[i]
            val prevEnd = prev.endTimeMs ?: active.startTimeMs
            if (prev.startTimeMs >= newStart) {
                eventDao.delete(prev)
            } else if (prevEnd > newStart) {
                eventDao.update(prev.copy(endTimeMs = newStart))
            }
        }
        eventDao.update(active.copy(startTimeMs = newStart, source = "ADJUSTED"))
    }

    /**
     * "Ievadīt gultu līdz tagadējam brīdim" — inserts or extends a REST block from [restStartMs] up to now.
     */
    suspend fun insertRestUntilNow(restStartMs: Long, nowMs: Long = System.currentTimeMillis()) {
        val safeStart = minOf(restStartMs, nowMs - TachoRulesEngine.ONE_MINUTE_MS)
        val all = eventDao.getAllSnapshot().sortedBy { it.startTimeMs }
        for (ev in all) {
            val evEnd = ev.endTimeMs ?: nowMs
            if (ev.startTimeMs >= safeStart) {
                eventDao.delete(ev)
            } else if (evEnd > safeStart) {
                eventDao.update(ev.copy(endTimeMs = safeStart))
            }
        }
        eventDao.insert(
            ActivityEvent(
                type = ActivityType.REST,
                startTimeMs = safeStart,
                endTimeMs = null,
                source = "MANUAL_REST_ENTRY",
                note = "Manuāli ievadīta atpūta līdz šim brīdim"
            )
        )
    }

    /**
     * Edits an existing timeline segment's type, start, end, or note, keeping adjacent segments consistent.
     */
    suspend fun updateEvent(updated: ActivityEvent) {
        val safeEnd = updated.endTimeMs?.let { maxOf(it, updated.startTimeMs + 60_000L) }
        eventDao.update(updated.copy(endTimeMs = safeEnd, source = "EDIT"))
    }

    suspend fun deleteEvent(event: ActivityEvent) {
        eventDao.delete(event)
    }

    // --- Shift Management ---
    suspend fun startShift(
        odometerKm: Double,
        countryCode: String,
        notes: String = "",
        isPerDiem: Boolean = true,
        nowMs: Long = System.currentTimeMillis()
    ) {
        val open = shiftDao.getActiveShift()
        if (open != null) {
            shiftDao.update(
                open.copy(
                    endTimeMs = nowMs,
                    endOdometerKm = maxOf(open.startOdometerKm, odometerKm),
                    endCountryCode = countryCode
                )
            )
        }
        shiftDao.insert(
            ShiftRecord(
                startTimeMs = nowMs,
                startOdometerKm = odometerKm,
                startCountryCode = countryCode,
                notes = notes,
                isPerDiemDay = isPerDiem
            )
        )
        settingsStore.setDefaultCountryCode(countryCode)
        // Starting shift typically transitions driver into WORK if currently in REST
        val activeEvent = eventDao.getActiveEvent()
        if (activeEvent == null || activeEvent.type == ActivityType.REST) {
            switchActivity(ActivityType.WORK, nowMs, source = "SHIFT_START", countryCode = countryCode)
        }
    }

    suspend fun endActiveShift(
        endOdometerKm: Double,
        endCountryCode: String,
        notes: String = "",
        nowMs: Long = System.currentTimeMillis()
    ) {
        val open = shiftDao.getActiveShift() ?: return
        val mergedNote = listOf(open.notes, notes).filter { it.isNotBlank() }.joinToString(" • ")
        shiftDao.update(
            open.copy(
                endTimeMs = nowMs,
                endOdometerKm = maxOf(open.startOdometerKm, endOdometerKm),
                endCountryCode = endCountryCode,
                notes = mergedNote
            )
        )
        settingsStore.setDefaultCountryCode(endCountryCode)
        switchActivity(ActivityType.REST, nowMs, source = "SHIFT_END", countryCode = endCountryCode)
    }

    suspend fun toggleShiftPerDiem(shift: ShiftRecord) {
        shiftDao.update(shift.copy(isPerDiemDay = !shift.isPerDiemDay))
    }

    suspend fun deleteShift(shift: ShiftRecord) {
        shiftDao.delete(shift)
    }

    // --- Ferry / Train Mode (Article 9) ---
    suspend fun toggleFerryMode(enable: Boolean, nowMs: Long = System.currentTimeMillis()) {
        val existing = ferryDao.getActiveSession()
        if (enable) {
            if (existing != null && existing.isActive) return
            val activeEvent = eventDao.getActiveEvent()
            val restStart = if (activeEvent?.type == ActivityType.REST) activeEvent.startTimeMs else nowMs
            if (activeEvent?.type != ActivityType.REST) {
                switchActivity(ActivityType.REST, nowMs, source = "FERRY")
            }
            ferryDao.insert(
                FerrySession(
                    restStartTimeMs = restStart,
                    isActive = true,
                    interruptionsCount = 0,
                    totalInterruptionMs = 0L
                )
            )
        } else {
            if (existing != null) {
                ferryDao.update(existing.copy(isActive = false, completedAtMs = nowMs))
            }
        }
    }

    // --- Compensation Debts ---
    suspend fun markDebtCompensated(debt: CompensationDebt, nowMs: Long = System.currentTimeMillis()) {
        debtDao.update(debt.copy(isCompensated = true, compensatedAtMs = nowMs))
    }

    // --- GPS Points ---
    suspend fun insertGpsPoint(point: GpsPoint) {
        gpsDao.insert(point)
    }

    suspend fun getLastGpsPoint(): GpsPoint? = gpsDao.getLastPoint()

    // --- Settings Proxies ---
    suspend fun setOledNightMode(enabled: Boolean) = settingsStore.setOledNightMode(enabled)
    suspend fun setAutoTachoEnabled(enabled: Boolean) = settingsStore.setAutoTachoEnabled(enabled)
    suspend fun setTunnelGuardEnabled(enabled: Boolean) = settingsStore.setTunnelGuardEnabled(enabled)
    suspend fun setKeepScreenOn(enabled: Boolean) = settingsStore.setKeepScreenOn(enabled)
    suspend fun setAlert30MinEnabled(enabled: Boolean) = settingsStore.setAlert30MinEnabled(enabled)
    suspend fun setAlert15MinEnabled(enabled: Boolean) = settingsStore.setAlert15MinEnabled(enabled)
    suspend fun setVoiceAlertsEnabled(enabled: Boolean) = settingsStore.setVoiceAlertsEnabled(enabled)
    suspend fun setSoundAlertsEnabled(enabled: Boolean) = settingsStore.setSoundAlertsEnabled(enabled)
    suspend fun setCustomAlertSound(uri: String?, name: String?) = settingsStore.setCustomAlertSound(uri, name)

    // --- Full Database Export / Import (JSON & CSV via Android SAF) ---
    suspend fun exportJsonToUri(context: Context, uri: Uri): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = TachoBackupPayload(
                version = 1,
                exportedAtUtcMs = System.currentTimeMillis(),
                events = eventDao.getAllSnapshot(),
                shifts = shiftDao.getAllSnapshot(),
                gpsPoints = gpsDao.getAllSnapshot(),
                ferrySessions = ferryDao.getAllSnapshot(),
                compensationDebts = debtDao.getAllSnapshot()
            )
            val adapter = moshi.adapter(TachoBackupPayload::class.java).indent("  ")
            val json = adapter.toJson(payload)
            context.contentResolver.openOutputStream(uri)?.use { stream ->
                OutputStreamWriter(stream, Charsets.UTF_8).use { writer ->
                    writer.write(json)
                }
            } ?: error("Neizdevās atvērt failu rakstīšanai")
            payload.events.size + payload.shifts.size + payload.gpsPoints.size
        }
    }

    suspend fun importJsonFromUri(context: Context, uri: Uri): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val text = context.contentResolver.openInputStream(uri)?.use { stream ->
                BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).readText()
            } ?: error("Neizdevās nolasīt failu")
            val adapter = moshi.adapter(TachoBackupPayload::class.java)
            val payload = adapter.fromJson(text) ?: error("Nederīgs JSON rezerves kopijas formāts")

            eventDao.clearAll()
            shiftDao.clearAll()
            gpsDao.clearAll()
            ferryDao.clearAll()
            debtDao.clearAll()

            if (payload.events.isNotEmpty()) eventDao.insertAll(payload.events)
            if (payload.shifts.isNotEmpty()) shiftDao.insertAll(payload.shifts)
            if (payload.gpsPoints.isNotEmpty()) gpsDao.insertAll(payload.gpsPoints)
            if (payload.ferrySessions.isNotEmpty()) ferryDao.insertAll(payload.ferrySessions)
            if (payload.compensationDebts.isNotEmpty()) debtDao.insertAll(payload.compensationDebts)

            payload.events.size + payload.shifts.size + payload.gpsPoints.size
        }
    }

    suspend fun exportCsvToUri(context: Context, uri: Uri): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val events = eventDao.getAllSnapshot()
            val shifts = shiftDao.getAllSnapshot()
            val gpsPoints = gpsDao.getAllSnapshot()
            val iso = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }

            val sb = StringBuilder()
            sb.appendLine("# TAHOBORTS CSV EXPORT v1")
            sb.appendLine("RECORD_TYPE,ID,COL1,COL2,COL3,COL4,COL5,COL6,COL7")

            for (e in events) {
                val startIso = iso.format(Date(e.startTimeMs))
                val endIso = e.endTimeMs?.let { iso.format(Date(it)) } ?: ""
                sb.appendLine(
                    listOf(
                        "EVENT",
                        e.id.toString(),
                        e.type.name,
                        e.startTimeMs.toString(),
                        e.endTimeMs?.toString() ?: "",
                        e.source,
                        csvEscape(e.note),
                        e.countryCode ?: "",
                        "$startIso..$endIso"
                    ).joinToString(",")
                )
            }
            for (s in shifts) {
                sb.appendLine(
                    listOf(
                        "SHIFT",
                        s.id.toString(),
                        s.startTimeMs.toString(),
                        s.endTimeMs?.toString() ?: "",
                        s.startOdometerKm.toString(),
                        s.endOdometerKm?.toString() ?: "",
                        s.startCountryCode,
                        s.endCountryCode ?: "",
                        "${s.isPerDiemDay}|${csvEscape(s.notes)}"
                    ).joinToString(",")
                )
            }
            for (g in gpsPoints) {
                sb.appendLine(
                    listOf(
                        "GPS",
                        g.id.toString(),
                        g.lat.toString(),
                        g.lng.toString(),
                        g.speedKmh.toString(),
                        g.accuracyMeters.toString(),
                        g.timestampMs.toString(),
                        g.activity.name,
                        g.isTunnelInterpolated.toString()
                    ).joinToString(",")
                )
            }

            context.contentResolver.openOutputStream(uri)?.use { stream ->
                OutputStreamWriter(stream, Charsets.UTF_8).use { writer ->
                    writer.write(sb.toString())
                }
            } ?: error("Neizdevās atvērt CSV failu rakstīšanai")

            events.size + shifts.size + gpsPoints.size
        }
    }

    suspend fun importCsvFromUri(context: Context, uri: Uri): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val lines = context.contentResolver.openInputStream(uri)?.use { stream ->
                BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).readLines()
            } ?: error("Neizdevās nolasīt CSV failu")

            val events = mutableListOf<ActivityEvent>()
            val shifts = mutableListOf<ShiftRecord>()
            val gpsPoints = mutableListOf<GpsPoint>()

            for (raw in lines) {
                val line = raw.trim()
                if (line.isEmpty() || line.startsWith("#") || line.startsWith("RECORD_TYPE")) continue
                val parts = parseCsvLine(line)
                if (parts.size < 8) continue
                when (parts[0]) {
                    "EVENT" -> {
                        val type = runCatching { ActivityType.valueOf(parts[2]) }.getOrDefault(ActivityType.REST)
                        val startMs = parts[3].toLongOrNull() ?: continue
                        val endMs = parts[4].toLongOrNull()
                        events.add(
                            ActivityEvent(
                                type = type,
                                startTimeMs = startMs,
                                endTimeMs = endMs,
                                source = parts[5].ifBlank { "IMPORT" },
                                note = parts[6],
                                countryCode = parts[7].ifBlank { null }
                            )
                        )
                    }
                    "SHIFT" -> {
                        val startMs = parts[2].toLongOrNull() ?: continue
                        val endMs = parts[3].toLongOrNull()
                        val startOdo = parts[4].toDoubleOrNull() ?: 0.0
                        val endOdo = parts[5].toDoubleOrNull()
                        val meta = parts.getOrNull(8) ?: "true|"
                        val isPerDiem = meta.substringBefore("|", "true").toBooleanStrictOrNull() ?: true
                        val notes = meta.substringAfter("|", "")
                        shifts.add(
                            ShiftRecord(
                                startTimeMs = startMs,
                                endTimeMs = endMs,
                                startOdometerKm = startOdo,
                                endOdometerKm = endOdo,
                                startCountryCode = parts[6].ifBlank { "LV" },
                                endCountryCode = parts[7].ifBlank { null },
                                notes = notes,
                                isPerDiemDay = isPerDiem
                            )
                        )
                    }
                    "GPS" -> {
                        val lat = parts[2].toDoubleOrNull() ?: continue
                        val lng = parts[3].toDoubleOrNull() ?: continue
                        val speed = parts[4].toFloatOrNull() ?: 0f
                        val acc = parts[5].toFloatOrNull() ?: 0f
                        val ts = parts[6].toLongOrNull() ?: continue
                        val act = runCatching { ActivityType.valueOf(parts[7]) }.getOrDefault(ActivityType.DRIVING)
                        val tunnel = parts.getOrNull(8)?.toBooleanStrictOrNull() ?: false
                        gpsPoints.add(
                            GpsPoint(
                                lat = lat,
                                lng = lng,
                                speedKmh = speed,
                                accuracyMeters = acc,
                                timestampMs = ts,
                                activity = act,
                                isTunnelInterpolated = tunnel
                            )
                        )
                    }
                }
            }

            if (events.isEmpty() && shifts.isEmpty() && gpsPoints.isEmpty()) {
                error("CSV failā netika atrasti derīgi TahoBorts ieraksti")
            }

            if (events.isNotEmpty()) {
                eventDao.clearAll()
                eventDao.insertAll(events)
            }
            if (shifts.isNotEmpty()) {
                shiftDao.clearAll()
                shiftDao.insertAll(shifts)
            }
            if (gpsPoints.isNotEmpty()) {
                gpsDao.clearAll()
                gpsDao.insertAll(gpsPoints)
            }
            events.size + shifts.size + gpsPoints.size
        }
    }

    private fun csvEscape(raw: String): String {
        val clean = raw.replace("\n", " ").replace("\r", " ")
        return if (clean.contains(",") || clean.contains("\"")) {
            "\"${clean.replace("\"", "\"\"")}\""
        } else {
            clean
        }
    }

    private fun parseCsvLine(line: String): List<String> {
        val result = mutableListOf<String>()
        val cur = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val c = line[i]
            when {
                c == '"' -> {
                    if (inQuotes && i + 1 < line.length && line[i + 1] == '"') {
                        cur.append('"')
                        i++
                    } else {
                        inQuotes = !inQuotes
                    }
                }
                c == ',' && !inQuotes -> {
                    result.add(cur.toString())
                    cur.clear()
                }
                else -> cur.append(c)
            }
            i++
        }
        result.add(cur.toString())
        return result
    }
}
