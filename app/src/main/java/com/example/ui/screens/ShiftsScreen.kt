package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.NightlightRound
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.engine.TachoRulesEngine
import com.example.model.CompensationDebt
import com.example.model.EUROPEAN_COUNTRIES
import com.example.model.ShiftMetrics
import com.example.model.ShiftRecord
import com.example.ui.theme.LocalTachoColors
import com.example.ui.theme.MonoFontFamily
import com.example.viewmodel.TachoUiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val LATVIAN_MONTHS = listOf(
    "Janvāris", "Februāris", "Marts", "Aprīlis", "Maijs", "Jūnijs",
    "Jūlijs", "Augusts", "Septembris", "Oktobris", "Novembris", "Decembris"
)

@Composable
fun ShiftsScreen(
    uiState: TachoUiState,
    onStartShift: (Double, String, String, Boolean) -> Unit,
    onEndShift: (Double, String, String) -> Unit,
    onTogglePerDiem: (ShiftRecord) -> Unit,
    onDeleteShift: (ShiftRecord) -> Unit,
    onMarkDebtCompensated: (CompensationDebt) -> Unit,
    onChangeMonth: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val tachoColors = LocalTachoColors.current
    val report = uiState.monthlyReport
    val activeShift = uiState.activeShift

    var showStartDialog by remember { mutableStateOf(false) }
    var showEndDialog by remember { mutableStateOf(false) }

    val monthTitle = "${LATVIAN_MONTHS.getOrElse(uiState.selectedMonth - 1) { "" }} ${uiState.selectedYear}"

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Maiņas un Algas Pārskats",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground
            )
        }

        // Active Shift Action Card
        item {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(
                    1.5.dp,
                    if (activeShift != null) tachoColors.driving else tachoColors.cardBorder
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (activeShift != null) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    text = "AKTĪVA MAIŅA • ${activeShift.startCountryCode}",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = tachoColors.driving
                                )
                                Text(
                                    text = "Sākta: ${formatDateTime(activeShift.startTimeMs)} • Odo: ${activeShift.startOdometerKm.toInt()} km",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Button(
                                onClick = { showEndDialog = true },
                                colors = ButtonDefaults.buttonColors(containerColor = tachoColors.danger),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("btn_end_shift")
                            ) {
                                Icon(Icons.Filled.Stop, contentDescription = "Beigt maiņu", tint = Color.White)
                                Spacer(Modifier.width(6.dp))
                                Text("BEIGT", color = Color.White, fontWeight = FontWeight.Bold)
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Nav aktīvas maiņas",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Ievadiet sākuma odometru (km) un valsts kodu",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Button(
                                onClick = { showStartDialog = true },
                                colors = ButtonDefaults.buttonColors(containerColor = tachoColors.driving),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("btn_start_shift")
                            ) {
                                Icon(Icons.Filled.PlayArrow, contentDescription = "Sākt maiņu", tint = Color.Black)
                                Spacer(Modifier.width(4.dp))
                                Text("SĀKT MAIŅU", color = Color.Black, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }

        // Month selector & Summary Metrics
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                IconButton(
                    onClick = { onChangeMonth(-1) },
                    modifier = Modifier.testTag("btn_prev_month")
                ) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Iepriekšējais mēnesis")
                }
                Text(
                    text = monthTitle,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground
                )
                IconButton(
                    onClick = { onChangeMonth(1) },
                    modifier = Modifier.testTag("btn_next_month")
                ) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Nākamais mēnesis")
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            // Row 1: Total duty, Driving, Night hours (22:00-06:00)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ReportStatTile(
                    label = "Darba stundas",
                    value = TachoRulesEngine.formatDurationHm(report.totalDutyMs),
                    accent = tachoColors.work,
                    modifier = Modifier.weight(1f)
                )
                ReportStatTile(
                    label = "Braukšana",
                    value = TachoRulesEngine.formatDurationHm(report.totalDrivingMs),
                    accent = tachoColors.driving,
                    modifier = Modifier.weight(1f)
                )
                ReportStatTile(
                    label = "Nakts (22-06)",
                    value = TachoRulesEngine.formatDurationHm(report.totalNightWorkMs),
                    accent = tachoColors.rest,
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Row 2: Total km & Per-diem days
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ReportStatTile(
                    label = "Nobrauktie km",
                    value = "${report.totalDistanceKm.toInt()} km",
                    accent = tachoColors.available,
                    modifier = Modifier.weight(1f)
                )
                ReportStatTile(
                    label = "Komandējuma dienas",
                    value = "${report.perDiemDays} d.",
                    accent = tachoColors.driving,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Compensation Debts (Reduced Weekly Rest 45h - actual)
        val openDebts = uiState.debts.filter { !it.isCompensated }
        if (openDebts.isNotEmpty()) {
            item {
                Text(
                    text = "Iknedēļas atpūtas kompensāciju parādi",
                    style = MaterialTheme.typography.titleMedium,
                    color = tachoColors.danger
                )
            }
            items(openDebts, key = { "debt_${it.id}" }) { debt ->
                CompensationDebtCard(
                    debt = debt,
                    onMarkCompensated = { onMarkDebtCompensated(debt) }
                )
            }
        }

        // Shifts List
        item {
            Text(
                text = "Maiņu žurnāls (${report.shiftMetrics.size})",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground
            )
        }

        if (report.shiftMetrics.isEmpty()) {
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, tachoColors.cardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Route,
                            contentDescription = "Nav maiņu",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(36.dp)
                        )
                        Text(
                            text = "Šajā mēnesī nav reģistrētu maiņu",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Nospiediet 'SĀKT MAIŅU', lai reģistrētu odometru, valsts kodu un algas stundas.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(report.shiftMetrics, key = { it.shift.id }) { metrics ->
                ShiftItemCard(
                    metrics = metrics,
                    onTogglePerDiem = { onTogglePerDiem(metrics.shift) },
                    onDelete = { onDeleteShift(metrics.shift) }
                )
            }
        }

        item { Spacer(modifier = Modifier.height(16.dp)) }
    }

    if (showStartDialog) {
        val lastOdo = uiState.shifts.firstOrNull()?.endOdometerKm
            ?: uiState.shifts.firstOrNull()?.startOdometerKm
            ?: 0.0
        ShiftInputDialog(
            title = "Uzsākt jaunu maiņu",
            confirmLabel = "Sākt maiņu",
            initialOdometer = if (lastOdo > 0) lastOdo.toInt().toString() else "",
            initialCountry = uiState.settings.defaultCountryCode,
            showPerDiemOption = true,
            onDismiss = { showStartDialog = false },
            onConfirm = { odo, country, notes, isPerDiem ->
                onStartShift(odo, country, notes, isPerDiem)
                showStartDialog = false
            }
        )
    }

    if (showEndDialog && activeShift != null) {
        ShiftInputDialog(
            title = "Noslēgt aktīvo maiņu",
            confirmLabel = "Beigt maiņu",
            initialOdometer = activeShift.startOdometerKm.toInt().toString(),
            initialCountry = activeShift.startCountryCode,
            showPerDiemOption = false,
            onDismiss = { showEndDialog = false },
            onConfirm = { odo, country, notes, _ ->
                onEndShift(odo, country, notes)
                showEndDialog = false
            }
        )
    }
}

@Composable
private fun ReportStatTile(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    val tachoColors = LocalTachoColors.current
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, tachoColors.cardBorder),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge.copy(fontFamily = MonoFontFamily),
                color = if (tachoColors.isOledNight) tachoColors.timerPrimaryText else accent,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun CompensationDebtCard(
    debt: CompensationDebt,
    onMarkCompensated: () -> Unit
) {
    val tachoColors = LocalTachoColors.current
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = tachoColors.dangerContainer),
        border = BorderStroke(1.dp, tachoColors.danger),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Filled.Warning, contentDescription = "Parāds", tint = tachoColors.danger)
                Text(
                    text = "Jākompensē: ${TachoRulesEngine.formatDurationHm(debt.debtMs)}",
                    style = MaterialTheme.typography.titleMedium,
                    color = tachoColors.danger
                )
            }
            Text(
                text = "Faktiskā atpūta: ${TachoRulesEngine.formatDurationHm(debt.actualRestMs)} • Galīgais termiņš: ${formatDateOnly(debt.deadlineUtcMs)} (jāpievieno ≥ 9h atpūtai)",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            TextButton(
                onClick = onMarkCompensated,
                modifier = Modifier.align(Alignment.End)
            ) {
                Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = tachoColors.driving, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Atzīmēt kompensētu", color = tachoColors.driving)
            }
        }
    }
}

@Composable
private fun ShiftItemCard(
    metrics: ShiftMetrics,
    onTogglePerDiem: () -> Unit,
    onDelete: () -> Unit
) {
    val tachoColors = LocalTachoColors.current
    val shift = metrics.shift
    val countryRoute = if (shift.endCountryCode != null && shift.endCountryCode != shift.startCountryCode) {
        "${shift.startCountryCode} → ${shift.endCountryCode}"
    } else {
        shift.startCountryCode
    }

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, tachoColors.cardBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = tachoColors.availableContainer
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(Icons.Filled.Flag, contentDescription = "Valsts", tint = tachoColors.available, modifier = Modifier.size(14.dp))
                            Text(
                                text = countryRoute,
                                style = MaterialTheme.typography.labelMedium,
                                color = tachoColors.available
                            )
                        }
                    }
                    Text(
                        text = formatDateTime(shift.startTimeMs),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                IconButton(onClick = onDelete) {
                    Icon(
                        imageVector = Icons.Filled.Delete,
                        contentDescription = "Dzēst maiņu",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Braukšana: ${TachoRulesEngine.formatDurationHm(metrics.drivingMs)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = tachoColors.driving
                )
                Text(
                    text = "Darbs: ${TachoRulesEngine.formatDurationHm(metrics.workMs)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = tachoColors.work
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Filled.NightlightRound,
                        contentDescription = "Nakts stundas",
                        tint = tachoColors.rest,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(Modifier.width(3.dp))
                    Text(
                        text = TachoRulesEngine.formatDurationHm(metrics.nightWorkMs),
                        style = MaterialTheme.typography.bodySmall,
                        color = tachoColors.rest
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (shift.endOdometerKm != null) {
                        "Odo: ${shift.startOdometerKm.toInt()} → ${shift.endOdometerKm.toInt()} km (+${metrics.distanceKm.toInt()} km)"
                    } else {
                        "Sākuma odo: ${shift.startOdometerKm.toInt()} km (aktīva)"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (shift.isPerDiemDay) tachoColors.drivingContainer else MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.clickable(onClick = onTogglePerDiem)
                ) {
                    Text(
                        text = if (shift.isPerDiemDay) "Komandējums ✓" else "Bez komand.",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (shift.isPerDiemDay) tachoColors.driving else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ShiftInputDialog(
    title: String,
    confirmLabel: String,
    initialOdometer: String,
    initialCountry: String,
    showPerDiemOption: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (Double, String, String, Boolean) -> Unit
) {
    var odometerText by remember { mutableStateOf(initialOdometer) }
    var selectedCountry by remember { mutableStateOf(initialCountry) }
    var notes by remember { mutableStateOf("") }
    var isPerDiem by remember { mutableStateOf(true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = odometerText,
                    onValueChange = { odometerText = it.filter { ch -> ch.isDigit() || ch == '.' } },
                    label = { Text("Odometrs (km)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("input_shift_odometer")
                )

                Text("Valsts kods:", style = MaterialTheme.typography.labelMedium)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    EUROPEAN_COUNTRIES.forEach { country ->
                        FilterChip(
                            selected = selectedCountry == country.code,
                            onClick = { selectedCountry = country.code },
                            label = { Text("${country.code} (${country.nameLv})") }
                        )
                    }
                }

                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Piezīmes (neobligāti)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                if (showPerDiemOption) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.clickable { isPerDiem = !isPerDiem }
                    ) {
                        Checkbox(checked = isPerDiem, onCheckedChange = { isPerDiem = it })
                        Text("Skaitīt kā komandējuma dienu", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val odo = odometerText.toDoubleOrNull() ?: 0.0
                    onConfirm(odo, selectedCountry, notes, isPerDiem)
                },
                modifier = Modifier.testTag("btn_confirm_shift_dialog")
            ) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Atcelt")
            }
        }
    )
}

private fun formatDateTime(ms: Long): String {
    return SimpleDateFormat("dd.MM HH:mm", Locale.getDefault()).format(Date(ms))
}

private fun formatDateOnly(ms: Long): String {
    return SimpleDateFormat("dd.MM.yyyy", Locale.getDefault()).format(Date(ms))
}
