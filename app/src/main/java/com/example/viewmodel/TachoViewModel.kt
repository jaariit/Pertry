package com.example.viewmodel

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.alerts.AlertManager
import com.example.data.TachoRepository
import com.example.engine.TachoRulesEngine
import com.example.model.ActivityEvent
import com.example.model.ActivityType
import com.example.model.AppSettings
import com.example.model.CompensationDebt
import com.example.model.GpsPoint
import com.example.model.MonthlyReport
import com.example.model.ShiftRecord
import com.example.model.TachoCalculationState
import com.example.service.LocationTrackingService
import com.example.service.TelemetrySnapshot
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Calendar

data class TachoUiState(
    val calc: TachoCalculationState = TachoCalculationState(),
    val events: List<ActivityEvent> = emptyList(),
    val shifts: List<ShiftRecord> = emptyList(),
    val activeShift: ShiftRecord? = null,
    val gpsPoints: List<GpsPoint> = emptyList(),
    val debts: List<CompensationDebt> = emptyList(),
    val settings: AppSettings = AppSettings(),
    val telemetry: TelemetrySnapshot = TelemetrySnapshot(),
    val selectedYear: Int = Calendar.getInstance().get(Calendar.YEAR),
    val selectedMonth: Int = Calendar.getInstance().get(Calendar.MONTH) + 1,
    val monthlyReport: MonthlyReport = MonthlyReport(
        year = Calendar.getInstance().get(Calendar.YEAR),
        month = Calendar.getInstance().get(Calendar.MONTH) + 1,
        totalDrivingMs = 0L,
        totalWorkMs = 0L,
        totalDutyMs = 0L,
        totalNightWorkMs = 0L,
        totalDistanceKm = 0.0,
        perDiemDays = 0,
        shiftMetrics = emptyList()
    ),
    val selectedTimelineDayStartMs: Long = startOfDayMs(System.currentTimeMillis())
)

fun startOfDayMs(timestampMs: Long): Long {
    val cal = Calendar.getInstance().apply {
        timeInMillis = timestampMs
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }
    return cal.timeInMillis
}

class TachoViewModel(
    private val repository: TachoRepository,
    private val alertManager: AlertManager
) : ViewModel() {

    private val nowFlow = MutableStateFlow(System.currentTimeMillis())
    private val selectedMonthFlow = MutableStateFlow(
        Calendar.getInstance().let { it.get(Calendar.YEAR) to (it.get(Calendar.MONTH) + 1) }
    )
    private val selectedTimelineDayFlow = MutableStateFlow(startOfDayMs(System.currentTimeMillis()))

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private val coreDataFlow = combine(
        repository.eventsFlow,
        repository.shiftsFlow,
        repository.activeShiftFlow,
        repository.activeFerryFlow,
        repository.debtsFlow
    ) { events, shifts, activeShift, ferry, debts ->
        CoreDataBundle(events, shifts, activeShift, ferry, debts)
    }

    private val auxFlow = combine(
        repository.gpsPointsFlow,
        repository.settingsFlow,
        LocationTrackingService.telemetry,
        selectedMonthFlow,
        selectedTimelineDayFlow
    ) { gps, settings, telemetry, yearMonth, timelineDay ->
        AuxBundle(gps, settings, telemetry, yearMonth.first, yearMonth.second, timelineDay)
    }

    val uiState: StateFlow<TachoUiState> = combine(
        nowFlow,
        coreDataFlow,
        auxFlow
    ) { nowMs, core, aux ->
        val calc = TachoRulesEngine.calculate(
            events = core.events,
            nowMs = nowMs,
            activeFerrySession = core.ferry,
            storedDebts = core.debts
        )
        val report = TachoRulesEngine.calculateMonthlyReport(
            year = aux.year,
            month = aux.month,
            shifts = core.shifts,
            events = core.events,
            nowMs = nowMs
        )
        TachoUiState(
            calc = calc,
            events = core.events,
            shifts = core.shifts,
            activeShift = core.activeShift,
            gpsPoints = aux.gps,
            debts = core.debts,
            settings = aux.settings,
            telemetry = aux.telemetry,
            selectedYear = aux.year,
            selectedMonth = aux.month,
            monthlyReport = report,
            selectedTimelineDayStartMs = aux.timelineDayStartMs
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = TachoUiState()
    )

    init {
        viewModelScope.launch {
            repository.ensureInitialEventIfEmpty()
        }
        viewModelScope.launch {
            while (true) {
                nowFlow.value = System.currentTimeMillis()
                delay(1_000L)
            }
        }
    }

    fun switchActivity(type: ActivityType) {
        viewModelScope.launch {
            LocationTrackingService.dismissQuickRestPrompt()
            repository.switchActivity(type, System.currentTimeMillis(), source = "MANUAL")
        }
    }

    fun adjustCurrentStartBack(minutes: Int) {
        viewModelScope.launch {
            repository.adjustCurrentActivityStartBack(minutes, System.currentTimeMillis())
            _statusMessage.value = "Aktīvā statusa sākums pabīdīts atpakaļ par -$minutes min"
        }
    }

    fun toggleFerryMode(enabled: Boolean) {
        viewModelScope.launch {
            repository.toggleFerryMode(enabled, System.currentTimeMillis())
            _statusMessage.value = if (enabled) {
                "Prāmja / vilciena režīms (9. pants) IESLĒGTS"
            } else {
                "Prāmja / vilciena režīms izslēgts"
            }
        }
    }

    fun dismissQuickRestPrompt() {
        LocationTrackingService.dismissQuickRestPrompt()
    }

    fun startShift(odometerKm: Double, countryCode: String, notes: String, isPerDiem: Boolean) {
        viewModelScope.launch {
            repository.startShift(odometerKm, countryCode, notes, isPerDiem)
            _statusMessage.value = "Maiņa uzsākta ($countryCode • ${odometerKm.toInt()} km)"
        }
    }

    fun endShift(endOdometerKm: Double, endCountryCode: String, notes: String) {
        viewModelScope.launch {
            repository.endActiveShift(endOdometerKm, endCountryCode, notes)
            _statusMessage.value = "Maiņa noslēgta ($endCountryCode • ${endOdometerKm.toInt()} km)"
        }
    }

    fun toggleShiftPerDiem(shift: ShiftRecord) {
        viewModelScope.launch { repository.toggleShiftPerDiem(shift) }
    }

    fun deleteShift(shift: ShiftRecord) {
        viewModelScope.launch { repository.deleteShift(shift) }
    }

    fun markDebtCompensated(debt: CompensationDebt) {
        viewModelScope.launch {
            repository.markDebtCompensated(debt)
            _statusMessage.value = "Kompensācija atzīmēta kā izpildīta"
        }
    }

    fun changeReportMonth(deltaMonths: Int) {
        val (y, m) = selectedMonthFlow.value
        val cal = Calendar.getInstance().apply {
            set(Calendar.YEAR, y)
            set(Calendar.MONTH, m - 1)
            set(Calendar.DAY_OF_MONTH, 1)
            add(Calendar.MONTH, deltaMonths)
        }
        selectedMonthFlow.value = cal.get(Calendar.YEAR) to (cal.get(Calendar.MONTH) + 1)
    }

    fun changeTimelineDay(deltaDays: Int) {
        selectedTimelineDayFlow.value = selectedTimelineDayFlow.value + deltaDays * 24 * TachoRulesEngine.ONE_HOUR_MS
    }

    fun resetTimelineToToday() {
        selectedTimelineDayFlow.value = startOfDayMs(System.currentTimeMillis())
    }

    fun updateActivityEvent(event: ActivityEvent) {
        viewModelScope.launch {
            repository.updateEvent(event)
            _statusMessage.value = "Laika nogrieznis atjaunināts"
        }
    }

    fun deleteActivityEvent(event: ActivityEvent) {
        viewModelScope.launch {
            repository.deleteEvent(event)
            _statusMessage.value = "Ieraksts dzēsts"
        }
    }

    fun insertRestUntilNow(restStartMs: Long) {
        viewModelScope.launch {
            repository.insertRestUntilNow(restStartMs, System.currentTimeMillis())
            _statusMessage.value = "Gultas / atpūtas periods ievadīts līdz tagadējam brīdim"
        }
    }

    // Settings
    fun toggleOledNightMode() {
        viewModelScope.launch {
            repository.setOledNightMode(!uiState.value.settings.oledNightMode)
        }
    }

    fun setAutoTacho(enabled: Boolean) {
        viewModelScope.launch { repository.setAutoTachoEnabled(enabled) }
    }

    fun setTunnelGuard(enabled: Boolean) {
        viewModelScope.launch { repository.setTunnelGuardEnabled(enabled) }
    }

    fun setKeepScreenOn(enabled: Boolean) {
        viewModelScope.launch { repository.setKeepScreenOn(enabled) }
    }

    fun setAlert30Min(enabled: Boolean) {
        viewModelScope.launch { repository.setAlert30MinEnabled(enabled) }
    }

    fun setAlert15Min(enabled: Boolean) {
        viewModelScope.launch { repository.setAlert15MinEnabled(enabled) }
    }

    fun setVoiceAlerts(enabled: Boolean) {
        viewModelScope.launch { repository.setVoiceAlertsEnabled(enabled) }
    }

    fun setSoundAlerts(enabled: Boolean) {
        viewModelScope.launch { repository.setSoundAlertsEnabled(enabled) }
    }

    fun setCustomAlertSound(context: Context, uri: Uri?) {
        viewModelScope.launch {
            if (uri == null) {
                repository.setCustomAlertSound(null, null)
                _statusMessage.value = "Atjaunots noklusējuma skaņas signāls"
            } else {
                val name = resolveDisplayName(context, uri) ?: "Audio fails"
                repository.setCustomAlertSound(uri.toString(), name)
                _statusMessage.value = "Izvēlēts skaņas fails: $name"
            }
        }
    }

    fun testAlert() {
        alertManager.testAlert(uiState.value.settings)
        _statusMessage.value = "Brīdinājuma signāls palaists"
    }

    fun exportJson(context: Context, uri: Uri) {
        viewModelScope.launch {
            repository.exportJsonToUri(context, uri)
                .onSuccess { count -> _statusMessage.value = "JSON eksportēts ($count ieraksti)" }
                .onFailure { err -> _statusMessage.value = "Eksporta kļūda: ${err.message}" }
        }
    }

    fun importJson(context: Context, uri: Uri) {
        viewModelScope.launch {
            repository.importJsonFromUri(context, uri)
                .onSuccess { count -> _statusMessage.value = "JSON importēts ($count ieraksti)" }
                .onFailure { err -> _statusMessage.value = "Importa kļūda: ${err.message}" }
        }
    }

    fun exportCsv(context: Context, uri: Uri) {
        viewModelScope.launch {
            repository.exportCsvToUri(context, uri)
                .onSuccess { count -> _statusMessage.value = "CSV eksportēts ($count ieraksti)" }
                .onFailure { err -> _statusMessage.value = "CSV eksporta kļūda: ${err.message}" }
        }
    }

    fun importCsv(context: Context, uri: Uri) {
        viewModelScope.launch {
            repository.importCsvFromUri(context, uri)
                .onSuccess { count -> _statusMessage.value = "CSV importēts ($count ieraksti)" }
                .onFailure { err -> _statusMessage.value = "CSV importa kļūda: ${err.message}" }
        }
    }

    fun clearStatusMessage() {
        _statusMessage.value = null
    }

    private fun resolveDisplayName(context: Context, uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull()
    }

    override fun onCleared() {
        super.onCleared()
        alertManager.release()
    }

    private data class CoreDataBundle(
        val events: List<ActivityEvent>,
        val shifts: List<ShiftRecord>,
        val activeShift: ShiftRecord?,
        val ferry: com.example.model.FerrySession?,
        val debts: List<CompensationDebt>
    )

    private data class AuxBundle(
        val gps: List<GpsPoint>,
        val settings: AppSettings,
        val telemetry: TelemetrySnapshot,
        val year: Int,
        val month: Int,
        val timelineDayStartMs: Long
    )

    class Factory(
        private val repository: TachoRepository,
        private val alertManager: AlertManager
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return TachoViewModel(repository, alertManager) as T
        }
    }
}
