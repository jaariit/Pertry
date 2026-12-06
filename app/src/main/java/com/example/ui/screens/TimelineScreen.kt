package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Hotel
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.engine.TachoRulesEngine
import com.example.model.ActivityEvent
import com.example.model.ActivityType
import com.example.ui.theme.LocalTachoColors
import com.example.ui.theme.MonoFontFamily
import com.example.viewmodel.TachoUiState
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

private const val DAY_MS = 24L * 3600_000L

@Composable
fun TimelineScreen(
    uiState: TachoUiState,
    onChangeDay: (Int) -> Unit,
    onResetToday: () -> Unit,
    onUpdateEvent: (ActivityEvent) -> Unit,
    onDeleteEvent: (ActivityEvent) -> Unit,
    onInsertRestUntilNow: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val tachoColors = LocalTachoColors.current
    val dayStart = uiState.selectedTimelineDayStartMs
    val dayEnd = dayStart + DAY_MS
    val nowMs = uiState.calc.nowMs

    val dayEvents = remember(uiState.events, dayStart, nowMs) {
        uiState.events.filter { ev ->
            val evEnd = ev.endTimeMs ?: nowMs
            evEnd > dayStart && ev.startTimeMs < dayEnd
        }.sortedBy { it.startTimeMs }
    }

    var editingEvent by remember { mutableStateOf<ActivityEvent?>(null) }
    var showRestEntryDialog by remember { mutableStateOf(false) }

    val dayDriveMs = TachoRulesEngine.sumActivityInRange(dayEvents, ActivityType.DRIVING, dayStart, min(dayEnd, nowMs), nowMs)
    val dayWorkMs = TachoRulesEngine.sumActivityInRange(dayEvents, ActivityType.WORK, dayStart, min(dayEnd, nowMs), nowMs)
    val dayRestMs = TachoRulesEngine.sumActivityInRange(dayEvents, ActivityType.REST, dayStart, min(dayEnd, nowMs), nowMs)

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Spacer(modifier = Modifier.height(4.dp))

        // Header + Date Navigation
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            IconButton(onClick = { onChangeDay(-1) }, modifier = Modifier.testTag("btn_timeline_prev_day")) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Iepriekšējā diena")
            }
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.clickable(onClick = onResetToday)
            ) {
                Text(
                    text = formatDayTitle(dayStart),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "24h laika josla • Uzklikšķiniet nogrieznim labošanai",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = { onChangeDay(1) }, modifier = Modifier.testTag("btn_timeline_next_day")) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Nākamā diena")
            }
        }

        // Interactive 24h Visual Bar Card
        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, tachoColors.cardBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Interactive24hTimelineBar(
                    events = dayEvents,
                    dayStartMs = dayStart,
                    nowMs = nowMs,
                    onSegmentTapped = { tapped -> editingEvent = tapped }
                )

                // Hour ticks 00, 04, 08, 12, 16, 20, 24
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    listOf("00", "04", "08", "12", "16", "20", "24").forEach { hr ->
                        Text(
                            text = hr,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // Daily summary row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Braukšana: ${TachoRulesEngine.formatDurationHm(dayDriveMs)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = tachoColors.driving
                    )
                    Text(
                        text = "Darbs: ${TachoRulesEngine.formatDurationHm(dayWorkMs)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = tachoColors.work
                    )
                    Text(
                        text = "Atpūta: ${TachoRulesEngine.formatDurationHm(dayRestMs)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = tachoColors.rest
                    )
                }
            }
        }

        // Prominent "Ievadīt gultu līdz tagadējam brīdim" button
        Button(
            onClick = { showRestEntryDialog = true },
            colors = ButtonDefaults.buttonColors(containerColor = tachoColors.rest),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .testTag("btn_insert_rest_until_now")
        ) {
            Icon(Icons.Filled.Hotel, contentDescription = null, tint = Color.Black)
            Spacer(Modifier.width(8.dp))
            Text(
                text = "Ievadīt gultu līdz tagadējam brīdim",
                style = MaterialTheme.typography.labelLarge,
                color = Color.Black
            )
        }

        // Event Segment List
        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(bottom = 16.dp)
        ) {
            items(dayEvents.reversed(), key = { it.id }) { event ->
                TimelineSegmentCard(
                    event = event,
                    dayStartMs = dayStart,
                    dayEndMs = dayEnd,
                    nowMs = nowMs,
                    onClick = { editingEvent = event }
                )
            }
        }
    }

    editingEvent?.let { target ->
        EditSegmentDialog(
            event = target,
            nowMs = nowMs,
            onDismiss = { editingEvent = null },
            onSave = { updated ->
                onUpdateEvent(updated)
                editingEvent = null
            },
            onDelete = {
                onDeleteEvent(target)
                editingEvent = null
            }
        )
    }

    if (showRestEntryDialog) {
        InsertRestUntilNowDialog(
            nowMs = nowMs,
            onDismiss = { showRestEntryDialog = false },
            onConfirm = { startMs ->
                onInsertRestUntilNow(startMs)
                showRestEntryDialog = false
            }
        )
    }
}

@Composable
private fun Interactive24hTimelineBar(
    events: List<ActivityEvent>,
    dayStartMs: Long,
    nowMs: Long,
    onSegmentTapped: (ActivityEvent) -> Unit
) {
    val tachoColors = LocalTachoColors.current
    val dayEndMs = dayStartMs + DAY_MS
    val trackBg = MaterialTheme.colorScheme.surfaceVariant
    val tickColor = MaterialTheme.colorScheme.outline

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(64.dp)
            .clip(RoundedCornerShape(12.dp))
            .pointerInput(events, dayStartMs, nowMs) {
                detectTapGestures { offset ->
                    val frac = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                    val tappedMs = dayStartMs + (frac * DAY_MS).toLong()
                    val match = events.firstOrNull { ev ->
                        val s = max(ev.startTimeMs, dayStartMs)
                        val e = min(ev.endTimeMs ?: nowMs, dayEndMs)
                        tappedMs in s..e
                    }
                    if (match != null) onSegmentTapped(match)
                }
            }
            .testTag("canvas_24h_timeline")
    ) {
        drawRoundRect(
            color = trackBg,
            cornerRadius = CornerRadius(12.dp.toPx(), 12.dp.toPx())
        )

        // Draw activity segments with distinct bar heights like a digital tachograph chart
        for (ev in events) {
            val s = max(ev.startTimeMs, dayStartMs)
            val e = min(ev.endTimeMs ?: nowMs, dayEndMs)
            if (e <= s) continue

            val left = ((s - dayStartMs).toFloat() / DAY_MS.toFloat()) * size.width
            val right = ((e - dayStartMs).toFloat() / DAY_MS.toFloat()) * size.width
            val segWidth = max(right - left, 3f)

            val (topFrac, heightFrac) = when (ev.type) {
                ActivityType.DRIVING -> 0.08f to 0.84f
                ActivityType.WORK -> 0.24f to 0.68f
                ActivityType.AVAILABLE -> 0.42f to 0.50f
                ActivityType.REST -> 0.62f to 0.30f
            }

            drawRect(
                color = tachoColors.colorFor(ev.type),
                topLeft = Offset(left, size.height * topFrac),
                size = Size(segWidth, size.height * heightFrac)
            )
        }

        // Hour gridlines every 2 hours
        for (h in 2..22 step 2) {
            val x = (h / 24f) * size.width
            drawLine(
                color = tickColor.copy(alpha = 0.5f),
                start = Offset(x, 0f),
                end = Offset(x, size.height),
                strokeWidth = 1.dp.toPx()
            )
        }
    }
}

@Composable
private fun TimelineSegmentCard(
    event: ActivityEvent,
    dayStartMs: Long,
    dayEndMs: Long,
    nowMs: Long,
    onClick: () -> Unit
) {
    val tachoColors = LocalTachoColors.current
    val accent = tachoColors.colorFor(event.type)
    val clampedStart = max(event.startTimeMs, dayStartMs)
    val clampedEnd = min(event.endTimeMs ?: nowMs, dayEndMs)
    val dur = (clampedEnd - clampedStart).coerceAtLeast(0L)

    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, tachoColors.cardBorder),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(12.dp)
                        .clip(CircleShape)
                        .background(accent)
                )
                Column {
                    Text(
                        text = event.type.labelLv,
                        style = MaterialTheme.typography.titleSmall,
                        color = accent
                    )
                    Text(
                        text = "${formatClockHm(clampedStart)} – ${if (event.endTimeMs == null) "TAGAD" else formatClockHm(clampedEnd)} • ${TachoRulesEngine.formatDurationHm(dur)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (event.note.isNotBlank()) {
                        Text(
                            text = event.note,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            Icon(
                imageVector = Icons.Filled.Edit,
                contentDescription = "Labot nogriezni",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun EditSegmentDialog(
    event: ActivityEvent,
    nowMs: Long,
    onDismiss: () -> Unit,
    onSave: (ActivityEvent) -> Unit,
    onDelete: () -> Unit
) {
    var selectedType by remember { mutableStateOf(event.type) }
    var startHm by remember { mutableStateOf(formatClockHm(event.startTimeMs)) }
    var endHm by remember { mutableStateOf(event.endTimeMs?.let { formatClockHm(it) } ?: "") }
    var note by remember { mutableStateOf(event.note) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Labot laika nogriezni", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Režīms:", style = MaterialTheme.typography.labelMedium)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ActivityType.entries.take(2).forEach { t ->
                        FilterChip(
                            selected = selectedType == t,
                            onClick = { selectedType = t },
                            label = { Text(t.shortCode) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    ActivityType.entries.drop(2).forEach { t ->
                        FilterChip(
                            selected = selectedType == t,
                            onClick = { selectedType = t },
                            label = { Text(t.shortCode) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = startHm,
                        onValueChange = { startHm = it },
                        label = { Text("Sākums (HH:mm)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = endHm,
                        onValueChange = { endHm = it },
                        label = { Text(if (event.endTimeMs == null) "Beigas (aktīvs)" else "Beigas (HH:mm)") },
                        singleLine = true,
                        enabled = event.endTimeMs != null,
                        modifier = Modifier.weight(1f)
                    )
                }

                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("Piezīme") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(onClick = {
                val parsedStart = parseHmOnSameDay(event.startTimeMs, startHm) ?: event.startTimeMs
                val parsedEnd = if (event.endTimeMs != null) {
                    parseHmOnSameDay(event.endTimeMs, endHm) ?: event.endTimeMs
                } else {
                    null
                }
                onSave(
                    event.copy(
                        type = selectedType,
                        startTimeMs = min(parsedStart, nowMs),
                        endTimeMs = parsedEnd,
                        note = note
                    )
                )
            }) {
                Text("Saglabāt")
            }
        },
        dismissButton = {
            Row {
                if (event.endTimeMs != null) {
                    TextButton(onClick = onDelete) {
                        Text("Dzēst", color = MaterialTheme.colorScheme.error)
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text("Atcelt")
                }
            }
        }
    )
}

@Composable
private fun InsertRestUntilNowDialog(
    nowMs: Long,
    onDismiss: () -> Unit,
    onConfirm: (Long) -> Unit
) {
    var selectedHoursAgo by remember { mutableStateOf(11) }
    val presets = listOf(1 to "1h", 3 to "3h", 9 to "9h", 11 to "11h", 24 to "24h", 45 to "45h")

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Ievadīt gultu līdz šim brīdim", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Izvēlieties, cik ilga atpūta (gulta) bija pirms tagadējā brīža:",
                    style = MaterialTheme.typography.bodyMedium
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    presets.take(3).forEach { (h, label) ->
                        OutlinedButton(
                            onClick = { selectedHoursAgo = h },
                            border = BorderStroke(
                                if (selectedHoursAgo == h) 2.dp else 1.dp,
                                if (selectedHoursAgo == h) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                            ),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(label, fontFamily = MonoFontFamily)
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    presets.drop(3).forEach { (h, label) ->
                        OutlinedButton(
                            onClick = { selectedHoursAgo = h },
                            border = BorderStroke(
                                if (selectedHoursAgo == h) 2.dp else 1.dp,
                                if (selectedHoursAgo == h) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                            ),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(label, fontFamily = MonoFontFamily)
                        }
                    }
                }
                val startPreview = nowMs - selectedHoursAgo * 3600_000L
                Text(
                    text = "Periods: ${SimpleDateFormat("dd.MM HH:mm", Locale.getDefault()).format(Date(startPreview))} → TAGAD ($selectedHoursAgo h)",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(nowMs - selectedHoursAgo * 3600_000L) },
                modifier = Modifier.testTag("btn_confirm_insert_rest")
            ) {
                Text("Ievadīt gultu")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Atcelt")
            }
        }
    )
}

private fun formatClockHm(ms: Long): String =
    SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(ms))

private fun formatDayTitle(dayStartMs: Long): String =
    SimpleDateFormat("EEE, dd.MM.yyyy", Locale("lv", "LV")).format(Date(dayStartMs))

private fun parseHmOnSameDay(baseMs: Long, hm: String): Long? {
    val parts = hm.trim().split(":")
    if (parts.size != 2) return null
    val h = parts[0].toIntOrNull() ?: return null
    val m = parts[1].toIntOrNull() ?: return null
    if (h !in 0..23 || m !in 0..59) return null
    val cal = Calendar.getInstance().apply {
        timeInMillis = baseMs
        set(Calendar.HOUR_OF_DAY, h)
        set(Calendar.MINUTE, m)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }
    return cal.timeInMillis
}
