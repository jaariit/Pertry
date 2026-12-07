package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AirlineSeatReclineNormal
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.DirectionsBoat
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.GpsOff
import androidx.compose.material.icons.filled.Hotel
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.TachoRulesEngine
import com.example.model.ActivityType
import com.example.ui.theme.LocalTachoColors
import com.example.ui.theme.MonoFontFamily
import com.example.viewmodel.TachoUiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun CockpitScreen(
    uiState: TachoUiState,
    isDetailedMode: Boolean,
    onToggleDetailedMode: () -> Unit,
    onSwitchActivity: (ActivityType) -> Unit,
    onAdjustStartBack: (Int) -> Unit,
    onToggleOledMode: () -> Unit,
    onToggleFerryMode: (Boolean) -> Unit,
    onDismissQuickRestPrompt: () -> Unit,
    onOpenShiftsTab: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (!isDetailedMode) {
        FocusCockpitContent(
            uiState = uiState,
            onToggleDetailedMode = onToggleDetailedMode,
            onSwitchActivity = onSwitchActivity,
            onAdjustStartBack = onAdjustStartBack,
            onToggleOledMode = onToggleOledMode,
            onToggleFerryMode = onToggleFerryMode,
            onDismissQuickRestPrompt = onDismissQuickRestPrompt,
            modifier = modifier
        )
    } else {
        DetailedCockpitContent(
            uiState = uiState,
            onToggleDetailedMode = onToggleDetailedMode,
            onSwitchActivity = onSwitchActivity,
            onAdjustStartBack = onAdjustStartBack,
            onToggleOledMode = onToggleOledMode,
            onToggleFerryMode = onToggleFerryMode,
            onDismissQuickRestPrompt = onDismissQuickRestPrompt,
            onOpenShiftsTab = onOpenShiftsTab,
            modifier = modifier
        )
    }
}

/**
 * Minimalist fullscreen Focus Mode (default Cab view):
 * - Slim top bar (small GPS status indicator, OLED Night toggle, "Detalizēti" button)
 * - Huge active session timer + quick -5m / -15m / -30m adjustment buttons
 * - 3 large-font core indicators: Līdz pauzei, Darbs maiņā, Jāstājas līdz (+9h/10h driving remaining)
 * - Ferry switch shown strictly during PAUZE / GULTA
 * - Bottom 42% of screen dedicated to 4 giant 2x2 activity buttons with zero nav-bar clutter
 */
@Composable
private fun FocusCockpitContent(
    uiState: TachoUiState,
    onToggleDetailedMode: () -> Unit,
    onSwitchActivity: (ActivityType) -> Unit,
    onAdjustStartBack: (Int) -> Unit,
    onToggleOledMode: () -> Unit,
    onToggleFerryMode: (Boolean) -> Unit,
    onDismissQuickRestPrompt: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tachoColors = LocalTachoColors.current
    val calc = uiState.calc
    val telemetry = uiState.telemetry
    val activeColor = tachoColors.colorFor(calc.currentActivity)
    val activeContainer = tachoColors.containerFor(calc.currentActivity)

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // 1. Minimalist Top Status Bar: small status indicator + OLED + "Detalizēti"
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, tachoColors.cardBorder)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(
                                    if (telemetry.hasLocationFix) tachoColors.driving
                                    else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                        )
                        Text(
                            text = "${telemetry.speedKmh.toInt()} km/h",
                            style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily),
                            color = tachoColors.timerPrimaryText
                        )
                    }
                }

                if (telemetry.isTunnelGuardActive) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = tachoColors.workContainer,
                        border = BorderStroke(1.dp, tachoColors.work)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Shield,
                                contentDescription = "Tunnel Guard",
                                tint = tachoColors.work,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = formatMinSec(telemetry.tunnelGuardRemainingMs),
                                style = MaterialTheme.typography.labelSmall,
                                color = tachoColors.work
                            )
                        }
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Compact OLED Night toggle
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (uiState.settings.oledNightMode) tachoColors.dangerContainer else MaterialTheme.colorScheme.surface,
                    border = BorderStroke(
                        1.dp,
                        if (uiState.settings.oledNightMode) tachoColors.danger else tachoColors.cardBorder
                    ),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(onClick = onToggleOledMode)
                        .testTag("btn_toggle_oled_night")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = if (uiState.settings.oledNightMode) Icons.Filled.LightMode else Icons.Filled.DarkMode,
                            contentDescription = "OLED Nakts režīms",
                            tint = if (uiState.settings.oledNightMode) tachoColors.danger else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "OLED",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (uiState.settings.oledNightMode) tachoColors.danger else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                // "Detalizēti" button -> opens full statistics & bottom navigation
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(1.dp, tachoColors.cardBorder),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(onClick = onToggleDetailedMode)
                        .testTag("btn_toggle_cockpit_detail")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Dashboard,
                            contentDescription = "Detalizēts skats",
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Detalizēti",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }

        // 2. Main Focus Info Zone (~57% of screen height, scrollable if tight)
        Column(
            modifier = Modifier
                .weight(0.57f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            AnimatedVisibility(
                visible = telemetry.showQuickRestPrompt,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                QuickRestPromptBanner(
                    onSwitchToRest = { onSwitchActivity(ActivityType.REST) },
                    onDismiss = onDismissQuickRestPrompt
                )
            }

            // Huge Current Session Timer + Quick -5m / -15m / -30m Corrections
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.5.dp, activeColor.copy(alpha = if (tachoColors.isOledNight) 0.6f else 0.9f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    activeContainer.copy(alpha = if (tachoColors.isOledNight) 0.45f else 0.75f),
                                    MaterialTheme.colorScheme.surface
                                )
                            )
                        )
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(12.dp)
                                    .clip(CircleShape)
                                    .background(activeColor)
                            )
                            Text(
                                text = calc.currentActivity.labelLv,
                                style = MaterialTheme.typography.titleLarge,
                                color = activeColor
                            )
                        }
                        Text(
                            text = "Sākts ${formatClockHm(calc.currentActivityStartMs)}",
                            style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Text(
                        text = TachoRulesEngine.formatDurationHms(calc.currentActivityElapsedMs),
                        style = MaterialTheme.typography.displayLarge.copy(
                            fontSize = 48.sp,
                            lineHeight = 52.sp
                        ),
                        color = tachoColors.timerPrimaryText,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("active_timer_text")
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(5, 15, 30).forEach { mins ->
                            OutlinedButton(
                                onClick = { onAdjustStartBack(mins) },
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, tachoColors.cardBorder),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("btn_adjust_minus_${mins}m")
                            ) {
                                Text(
                                    text = "-${mins}m",
                                    style = MaterialTheme.typography.labelLarge.copy(fontFamily = MonoFontFamily),
                                    color = tachoColors.timerPrimaryText
                                )
                            }
                        }
                    }
                }
            }

            // 3 Key Large-Font Indicators
            // (a) Līdz pauzei + exact required break duration ("Jāpaņem: 45 min" / "Jāpaņem: 30 min")
            FocusBreakIndicatorCard(uiState = uiState)

            // (b) Darbs maiņā (Driving + Work) & (c) Jāstājas līdz (13h / 15h clock + 9h/10h driving rem)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                FocusShiftWorkCard(
                    shiftPureWorkMs = calc.shiftPureWorkMs,
                    modifier = Modifier.weight(1f)
                )
                FocusStopByCard(
                    uiState = uiState,
                    modifier = Modifier.weight(1f)
                )
            }

            // Ferry Switch ONLY when active mode is PAUZE / GULTA (hidden while driving / working / available)
            AnimatedVisibility(
                visible = calc.currentActivity == ActivityType.REST,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                FerryModeCard(
                    ferryStatus = calc.ferryStatus,
                    onToggleFerry = onToggleFerryMode
                )
            }
        }

        // 3. Bottom 43% of Screen: 4 GIANT Activity Buttons (no bottom navigation bar)
        Column(
            modifier = Modifier
                .weight(0.43f)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                FocusGiantActivityButton(
                    type = ActivityType.DRIVING,
                    icon = Icons.Filled.DirectionsCar,
                    isSelected = calc.currentActivity == ActivityType.DRIVING,
                    onClick = { onSwitchActivity(ActivityType.DRIVING) },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .testTag("btn_activity_driving")
                )
                FocusGiantActivityButton(
                    type = ActivityType.WORK,
                    icon = Icons.Filled.Build,
                    isSelected = calc.currentActivity == ActivityType.WORK,
                    onClick = { onSwitchActivity(ActivityType.WORK) },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .testTag("btn_activity_work")
                )
            }
            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                FocusGiantActivityButton(
                    type = ActivityType.AVAILABLE,
                    icon = Icons.Filled.AirlineSeatReclineNormal,
                    isSelected = calc.currentActivity == ActivityType.AVAILABLE,
                    onClick = { onSwitchActivity(ActivityType.AVAILABLE) },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .testTag("btn_activity_available")
                )
                FocusGiantActivityButton(
                    type = ActivityType.REST,
                    icon = Icons.Filled.Hotel,
                    isSelected = calc.currentActivity == ActivityType.REST,
                    onClick = { onSwitchActivity(ActivityType.REST) },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .testTag("btn_activity_rest")
                )
            }
        }
    }
}

@Composable
private fun FocusBreakIndicatorCard(uiState: TachoUiState) {
    val tachoColors = LocalTachoColors.current
    val bp = uiState.calc.breakProgress
    val remaining = bp.remainingContinuousDrivingMs
    val progress = (bp.continuousDrivingMs.toFloat() / TachoRulesEngine.CONTINUOUS_DRIVING_LIMIT_MS.toFloat()).coerceIn(0f, 1f)

    val accent = when {
        remaining <= 15 * 60_000L -> tachoColors.danger
        remaining <= 30 * 60_000L -> tachoColors.work
        else -> tachoColors.driving
    }

    val requiredBreakText = when {
        bp.isBreakSatisfied -> "Pauze izpildīta ✓"
        uiState.calc.currentActivity == ActivityType.REST -> {
            val minsLeft = ((bp.requiredRemainingBreakMs + 59_999L) / 60_000L).toInt().coerceAtLeast(1)
            "Vēl pauzē: $minsLeft min"
        }
        bp.hasFirstSplit15m -> "Jāpaņem: 30 min"
        else -> "Jāpaņem: 45 min"
    }

    val requiredBreakSubtext = when {
        bp.isBreakSatisfied -> "Pilns 4h 30m cikls"
        bp.hasFirstSplit15m -> "15 min daļa jau ir ✓"
        else -> "vai 15 min + 30 min"
    }

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, tachoColors.cardBorder),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("focus_card_break")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        text = "LĪDZ PAUZEI",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = TachoRulesEngine.formatDurationHm(remaining),
                        style = MaterialTheme.typography.displayMedium.copy(
                            fontSize = 32.sp,
                            lineHeight = 36.sp
                        ),
                        color = if (tachoColors.isOledNight) tachoColors.timerPrimaryText else accent
                    )
                }

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(1.dp, accent.copy(alpha = 0.5f))
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalAlignment = Alignment.End
                    ) {
                        Text(
                            text = requiredBreakText,
                            style = MaterialTheme.typography.titleMedium,
                            color = if (tachoColors.isOledNight) tachoColors.timerPrimaryText else accent
                        )
                        Text(
                            text = requiredBreakSubtext,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            LinearProgressIndicator(
                progress = { progress },
                color = accent,
                trackColor = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
            )
        }
    }
}

@Composable
private fun FocusShiftWorkCard(
    shiftPureWorkMs: Long,
    modifier: Modifier = Modifier
) {
    val tachoColors = LocalTachoColors.current
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, tachoColors.cardBorder),
        modifier = modifier.testTag("focus_card_shift_work")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = "DARBS MAIŅĀ",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
            Text(
                text = TachoRulesEngine.formatDurationHm(shiftPureWorkMs),
                style = MaterialTheme.typography.displayMedium.copy(
                    fontSize = 28.sp,
                    lineHeight = 32.sp
                ),
                color = if (tachoColors.isOledNight) tachoColors.timerPrimaryText else tachoColors.work,
                maxLines = 1
            )
            Text(
                text = "Braukšana + Cits darbs",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun FocusStopByCard(
    uiState: TachoUiState,
    modifier: Modifier = Modifier
) {
    val tachoColors = LocalTachoColors.current
    val calc = uiState.calc
    val end13hStr = calc.regularWindow13hEndMs?.let { formatClockHm(it) } ?: "--:--"
    val end15hStr = calc.extendedWindow15hEndMs?.let { formatClockHm(it) } ?: "--:--"
    val accent = when {
        calc.shiftWindowStartMs == null -> tachoColors.available
        calc.regularWindow13hRemainingMs <= 15 * 60_000L -> tachoColors.danger
        calc.regularWindow13hRemainingMs <= 30 * 60_000L -> tachoColors.work
        else -> tachoColors.available
    }
    val driveRem9h = TachoRulesEngine.formatDurationHm(calc.dailyDrivingLimit9hRemainingMs)
    val driveRem10h = TachoRulesEngine.formatDurationHm(calc.dailyDrivingLimit10hRemainingMs)
    val drivingSummary = if (calc.extended10hDaysRemaining > 0) {
        "Braukt: $driveRem9h / $driveRem10h"
    } else {
        "Braukt (9h): $driveRem9h"
    }

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, tachoColors.cardBorder),
        modifier = modifier.testTag("focus_card_stop_by")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = "JĀSTĀJAS LĪDZ",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
            Text(
                text = end13hStr,
                style = MaterialTheme.typography.displayMedium.copy(
                    fontSize = 28.sp,
                    lineHeight = 32.sp
                ),
                color = if (tachoColors.isOledNight) tachoColors.timerPrimaryText else accent,
                maxLines = 1
            )
            Text(
                text = if (calc.shiftWindowStartMs != null) "15h logs: $end15hStr" else "13h / 15h logs brīvs",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = drivingSummary,
                style = MaterialTheme.typography.labelSmall,
                color = if (tachoColors.isOledNight) tachoColors.timerPrimaryText else tachoColors.driving,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun FocusGiantActivityButton(
    type: ActivityType,
    icon: ImageVector,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tachoColors = LocalTachoColors.current
    val accent = tachoColors.colorFor(type)
    val container = if (isSelected) accent else tachoColors.containerFor(type)
    val contentColor = if (isSelected) Color.Black else accent

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = container,
        border = BorderStroke(
            width = if (isSelected) 3.dp else 1.5.dp,
            color = accent.copy(alpha = if (isSelected) 1f else 0.7f)
        ),
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(12.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = icon,
                contentDescription = type.labelLv,
                tint = contentColor,
                modifier = Modifier.size(38.dp)
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = type.labelLv,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                ),
                color = contentColor,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Full Detailed Cockpit View (toggled via "Detalizēti" button, shows all 4 EU 561/2006 cards + bottom nav).
 */
@Composable
private fun DetailedCockpitContent(
    uiState: TachoUiState,
    onToggleDetailedMode: () -> Unit,
    onSwitchActivity: (ActivityType) -> Unit,
    onAdjustStartBack: (Int) -> Unit,
    onToggleOledMode: () -> Unit,
    onToggleFerryMode: (Boolean) -> Unit,
    onDismissQuickRestPrompt: () -> Unit,
    onOpenShiftsTab: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tachoColors = LocalTachoColors.current
    val calc = uiState.calc
    val telemetry = uiState.telemetry
    val activeColor = tachoColors.colorFor(calc.currentActivity)
    val activeContainer = tachoColors.containerFor(calc.currentActivity)

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            CockpitHeaderBar(
                speedKmh = telemetry.speedKmh,
                hasGpsFix = telemetry.hasLocationFix,
                accuracyM = telemetry.accuracyMeters,
                autoTachoEnabled = uiState.settings.autoTachoEnabled,
                oledNightMode = uiState.settings.oledNightMode,
                isTunnelGuardActive = telemetry.isTunnelGuardActive,
                tunnelGuardRemainingMs = telemetry.tunnelGuardRemainingMs,
                onToggleOledMode = onToggleOledMode,
                onSwitchToFocusMode = onToggleDetailedMode
            )

            AnimatedVisibility(
                visible = telemetry.showQuickRestPrompt,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                QuickRestPromptBanner(
                    onSwitchToRest = { onSwitchActivity(ActivityType.REST) },
                    onDismiss = onDismissQuickRestPrompt
                )
            }

            ActiveTimerHeroCard(
                activity = calc.currentActivity,
                elapsedMs = calc.currentActivityElapsedMs,
                startTimeMs = calc.currentActivityStartMs,
                activeColor = activeColor,
                activeContainer = activeContainer,
                activeShiftCountry = uiState.activeShift?.startCountryCode,
                restReadyAtMs = calc.currentRestReadyAtMs,
                onAdjustStartBack = onAdjustStartBack,
                onOpenShiftsTab = onOpenShiftsTab
            )

            // Article 9 Ferry / Train Mode card shown strictly during PAUZE / GULTA
            AnimatedVisibility(
                visible = calc.currentActivity == ActivityType.REST,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                FerryModeCard(
                    ferryStatus = calc.ferryStatus,
                    onToggleFerry = onToggleFerryMode
                )
            }

            // 4 Large EU 561/2006 Countdown Blocks (2x2 Grid)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ContinuousBreakBlock(
                    uiState = uiState,
                    modifier = Modifier.weight(1f)
                )
                DailyDrivingBlock(
                    uiState = uiState,
                    modifier = Modifier.weight(1f)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                DailyWindowBlock(
                    uiState = uiState,
                    modifier = Modifier.weight(1f)
                )
                WeeklyLimitBlock(
                    uiState = uiState,
                    modifier = Modifier.weight(1f)
                )
            }

            val weeklyRest = calc.weeklyRestStatus
            if (weeklyRest.isWarningActive || weeklyRest.activeDebts.isNotEmpty()) {
                WeeklyRestWarningStrip(
                    remainingBeforeWeeklyMs = weeklyRest.remainingBeforeWeeklyRestMs,
                    debtCount = weeklyRest.activeDebts.size,
                    totalDebtMs = weeklyRest.totalDebtMs,
                    onClick = onOpenShiftsTab
                )
            }
        }

        // Compact 4 Activity Buttons above NavigationBar in Detailed Mode
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 4.dp,
            border = BorderStroke(1.dp, tachoColors.cardBorder)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    BigActivityButton(
                        type = ActivityType.DRIVING,
                        icon = Icons.Filled.DirectionsCar,
                        isSelected = calc.currentActivity == ActivityType.DRIVING,
                        onClick = { onSwitchActivity(ActivityType.DRIVING) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("btn_activity_driving")
                    )
                    BigActivityButton(
                        type = ActivityType.WORK,
                        icon = Icons.Filled.Build,
                        isSelected = calc.currentActivity == ActivityType.WORK,
                        onClick = { onSwitchActivity(ActivityType.WORK) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("btn_activity_work")
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    BigActivityButton(
                        type = ActivityType.AVAILABLE,
                        icon = Icons.Filled.AirlineSeatReclineNormal,
                        isSelected = calc.currentActivity == ActivityType.AVAILABLE,
                        onClick = { onSwitchActivity(ActivityType.AVAILABLE) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("btn_activity_available")
                    )
                    BigActivityButton(
                        type = ActivityType.REST,
                        icon = Icons.Filled.Hotel,
                        isSelected = calc.currentActivity == ActivityType.REST,
                        onClick = { onSwitchActivity(ActivityType.REST) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("btn_activity_rest")
                    )
                }
            }
        }
    }
}

@Composable
private fun CockpitHeaderBar(
    speedKmh: Float,
    hasGpsFix: Boolean,
    accuracyM: Float,
    autoTachoEnabled: Boolean,
    oledNightMode: Boolean,
    isTunnelGuardActive: Boolean,
    tunnelGuardRemainingMs: Long,
    onToggleOledMode: () -> Unit,
    onSwitchToFocusMode: () -> Unit
) {
    val tachoColors = LocalTachoColors.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, tachoColors.cardBorder)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = if (hasGpsFix) Icons.Filled.GpsFixed else Icons.Filled.GpsOff,
                            contentDescription = "GPS statuss",
                            tint = if (hasGpsFix) tachoColors.driving else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "${speedKmh.toInt()} km/h",
                            style = MaterialTheme.typography.labelLarge.copy(fontFamily = MonoFontFamily),
                            color = tachoColors.timerPrimaryText
                        )
                        if (hasGpsFix && accuracyM > 0f) {
                            Text(
                                text = "±${accuracyM.toInt()}m",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                if (autoTachoEnabled) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = tachoColors.drivingContainer,
                        border = BorderStroke(1.dp, tachoColors.driving.copy(alpha = 0.5f))
                    ) {
                        Text(
                            text = "AUTO",
                            style = MaterialTheme.typography.labelSmall,
                            color = tachoColors.driving,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 6.dp)
                        )
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (oledNightMode) tachoColors.dangerContainer else MaterialTheme.colorScheme.surface,
                    border = BorderStroke(
                        width = 1.dp,
                        color = if (oledNightMode) tachoColors.danger else tachoColors.cardBorder
                    ),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(onClick = onToggleOledMode)
                        .testTag("btn_toggle_oled_night")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = if (oledNightMode) Icons.Filled.LightMode else Icons.Filled.DarkMode,
                            contentDescription = "OLED Nakts režīms",
                            tint = if (oledNightMode) tachoColors.danger else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "OLED",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (oledNightMode) tachoColors.danger else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = tachoColors.drivingContainer,
                    border = BorderStroke(1.dp, tachoColors.driving.copy(alpha = 0.7f)),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(onClick = onSwitchToFocusMode)
                        .testTag("btn_toggle_cockpit_focus")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.CenterFocusStrong,
                            contentDescription = "Fokusa režīms",
                            tint = tachoColors.driving,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Fokuss",
                            style = MaterialTheme.typography.labelLarge,
                            color = tachoColors.driving
                        )
                    }
                }
            }
        }

        AnimatedVisibility(visible = isTunnelGuardActive) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = tachoColors.workContainer,
                border = BorderStroke(1.5.dp, tachoColors.work),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Shield,
                            contentDescription = "Tunnel Guard aktīvs",
                            tint = tachoColors.work,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "TUNNEL GUARD • Akselerometra aizsardzība",
                            style = MaterialTheme.typography.labelMedium,
                            color = tachoColors.work
                        )
                    }
                    Text(
                        text = formatMinSec(tunnelGuardRemainingMs),
                        style = MaterialTheme.typography.labelLarge.copy(fontFamily = MonoFontFamily),
                        color = tachoColors.work
                    )
                }
            }
        }
    }
}

@Composable
private fun QuickRestPromptBanner(
    onSwitchToRest: () -> Unit,
    onDismiss: () -> Unit
) {
    val tachoColors = LocalTachoColors.current
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = tachoColors.restContainer,
        border = BorderStroke(1.5.dp, tachoColors.rest),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Auto-Tacho: apstāšanās > 2 min",
                    style = MaterialTheme.typography.labelLarge,
                    color = tachoColors.rest
                )
                Text(
                    text = "Pārslēgts uz CITS DARBS. Pārslēgt uz PAUZE / GULTA?",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextButton(onClick = onDismiss) {
                    Text("Nē", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Button(
                    onClick = onSwitchToRest,
                    colors = ButtonDefaults.buttonColors(containerColor = tachoColors.rest),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier.testTag("btn_quick_switch_rest")
                ) {
                    Text("GULTA", color = Color.Black, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun ActiveTimerHeroCard(
    activity: ActivityType,
    elapsedMs: Long,
    startTimeMs: Long,
    activeColor: Color,
    activeContainer: Color,
    activeShiftCountry: String?,
    restReadyAtMs: Long?,
    onAdjustStartBack: (Int) -> Unit,
    onOpenShiftsTab: () -> Unit
) {
    val tachoColors = LocalTachoColors.current
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.5.dp, activeColor.copy(alpha = if (tachoColors.isOledNight) 0.6f else 0.85f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            activeContainer.copy(alpha = if (tachoColors.isOledNight) 0.45f else 0.7f),
                            MaterialTheme.colorScheme.surface
                        )
                    )
                )
                .padding(16.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(12.dp)
                                .clip(CircleShape)
                                .background(activeColor)
                        )
                        Text(
                            text = activity.labelLv,
                            style = MaterialTheme.typography.headlineSmall,
                            color = activeColor
                        )
                    }

                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(onClick = onOpenShiftsTab)
                    ) {
                        Text(
                            text = if (activeShiftCountry != null) "MAIŅA: $activeShiftCountry" else "SĀKT MAIŅU",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (activeShiftCountry != null) tachoColors.driving else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = TachoRulesEngine.formatDurationHms(elapsedMs),
                        style = MaterialTheme.typography.displayLarge,
                        color = tachoColors.timerPrimaryText,
                        modifier = Modifier.testTag("active_timer_text")
                    )
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = "Sākts ${formatClockHm(startTimeMs)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (activity == ActivityType.REST && restReadyAtMs != null) {
                            Text(
                                text = "Pilna gulta: ${formatClockHm(restReadyAtMs)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = tachoColors.rest
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Korekcija:",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    listOf(5, 15, 30).forEach { mins ->
                        OutlinedButton(
                            onClick = { onAdjustStartBack(mins) },
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, tachoColors.cardBorder),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .weight(1f)
                                .testTag("btn_adjust_minus_${mins}m")
                        ) {
                            Text(
                                text = "-${mins}m",
                                style = MaterialTheme.typography.labelLarge.copy(fontFamily = MonoFontFamily),
                                color = tachoColors.timerPrimaryText
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FerryModeCard(
    ferryStatus: com.example.model.FerryStatus,
    onToggleFerry: (Boolean) -> Unit
) {
    val tachoColors = LocalTachoColors.current
    val borderColor = when {
        ferryStatus.isRuleViolated -> tachoColors.danger
        ferryStatus.isActive -> tachoColors.available
        else -> tachoColors.cardBorder
    }

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (ferryStatus.isActive) tachoColors.availableContainer.copy(alpha = 0.6f)
            else MaterialTheme.colorScheme.surface
        ),
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.DirectionsBoat,
                        contentDescription = "Prāmja / vilciena režīms",
                        tint = if (ferryStatus.isActive) tachoColors.available else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                    Column {
                        Text(
                            text = "Prāmja / vilciena režīms (9. pants)",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "11h regulārā gulta • max 2 pārtraukumi (≤ 60 min)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Switch(
                    checked = ferryStatus.isActive,
                    onCheckedChange = onToggleFerry,
                    colors = SwitchDefaults.colors(checkedThumbColor = tachoColors.available),
                    modifier = Modifier.testTag("switch_ferry_mode")
                )
            }

            if (ferryStatus.isActive) {
                val remIntMins = (ferryStatus.interruptionRemainingMs / 60_000L).toInt()
                val readyClock = ferryStatus.clean11hReadyAtMs?.let { formatClockHm(it) } ?: "--:--"
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Pārtraukumi: ${ferryStatus.interruptionsUsed}/2 • Atl. $remIntMins min",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (ferryStatus.isRuleViolated) tachoColors.danger else tachoColors.available
                    )
                    Text(
                        text = "11h tīra gulta: $readyClock",
                        style = MaterialTheme.typography.labelSmall,
                        color = tachoColors.timerPrimaryText
                    )
                }
            }
        }
    }
}

@Composable
private fun ContinuousBreakBlock(
    uiState: TachoUiState,
    modifier: Modifier = Modifier
) {
    val tachoColors = LocalTachoColors.current
    val bp = uiState.calc.breakProgress
    val remaining = bp.remainingContinuousDrivingMs
    val progress = (bp.continuousDrivingMs.toFloat() / TachoRulesEngine.CONTINUOUS_DRIVING_LIMIT_MS.toFloat()).coerceIn(0f, 1f)
    val accent = when {
        remaining <= 15 * 60_000L -> tachoColors.danger
        remaining <= 30 * 60_000L -> tachoColors.work
        else -> tachoColors.driving
    }

    CountdownMetricCard(
        title = "4h 30m PAUZE",
        mainValue = TachoRulesEngine.formatDurationHm(remaining),
        accentColor = accent,
        progress = progress,
        badgeText = if (bp.hasFirstSplit15m) "15m ✓ → 30m" else "15m + 30m / 45m",
        subtitle = if (uiState.calc.currentActivity == ActivityType.REST && !bp.isBreakSatisfied) {
            "Pauze: vēl ${TachoRulesEngine.formatDurationHm(bp.requiredRemainingBreakMs)}"
        } else {
            "Nobraukts: ${TachoRulesEngine.formatDurationHm(bp.continuousDrivingMs)}"
        },
        modifier = modifier.testTag("card_limit_4h30")
    )
}

@Composable
private fun DailyDrivingBlock(
    uiState: TachoUiState,
    modifier: Modifier = Modifier
) {
    val tachoColors = LocalTachoColors.current
    val calc = uiState.calc
    val remaining = calc.effectiveDailyDrivingRemainingMs
    val progress = (calc.dailyDrivingMs.toFloat() / calc.effectiveDailyDrivingLimitMs.toFloat()).coerceIn(0f, 1f)
    val accent = when {
        remaining <= 15 * 60_000L -> tachoColors.danger
        remaining <= 30 * 60_000L -> tachoColors.work
        else -> tachoColors.driving
    }
    val quotaLabel = "10h: ${calc.extended10hDaysRemaining}/2"

    CountdownMetricCard(
        title = "9h / 10h DIENA",
        mainValue = TachoRulesEngine.formatDurationHm(remaining),
        accentColor = accent,
        progress = progress,
        badgeText = quotaLabel,
        subtitle = "9h atl.: ${TachoRulesEngine.formatDurationHm(calc.dailyDrivingLimit9hRemainingMs)}",
        modifier = modifier.testTag("card_limit_daily_drive")
    )
}

@Composable
private fun DailyWindowBlock(
    uiState: TachoUiState,
    modifier: Modifier = Modifier
) {
    val tachoColors = LocalTachoColors.current
    val calc = uiState.calc
    val remaining = calc.effectiveWindowRemainingMs
    val progress = (calc.shiftWindowElapsedMs.toFloat() / calc.effectiveWindowLimitMs.toFloat()).coerceIn(0f, 1f)
    val accent = when {
        remaining <= 15 * 60_000L -> tachoColors.danger
        remaining <= 30 * 60_000L -> tachoColors.work
        else -> tachoColors.available
    }
    val badge = if (calc.hasSplitRest3hInShift) "3h+9h ✓" else "9h: ${calc.reducedDailyRestsRemaining}/3"

    CountdownMetricCard(
        title = "13h / 15h LOGS",
        mainValue = TachoRulesEngine.formatDurationHm(remaining),
        accentColor = accent,
        progress = progress,
        badgeText = badge,
        subtitle = "13h atl.: ${TachoRulesEngine.formatDurationHm(calc.regularWindow13hRemainingMs)}",
        modifier = modifier.testTag("card_limit_window")
    )
}

@Composable
private fun WeeklyLimitBlock(
    uiState: TachoUiState,
    modifier: Modifier = Modifier
) {
    val tachoColors = LocalTachoColors.current
    val calc = uiState.calc
    val remaining = calc.thisWeekRemainingMs
    val limit = calc.effectiveThisWeekLimitMs.coerceAtLeast(1L)
    val progress = (calc.thisWeekDrivingMs.toFloat() / limit.toFloat()).coerceIn(0f, 1f)
    val accent = when {
        remaining <= 2 * 3600_000L -> tachoColors.danger
        remaining <= 6 * 3600_000L -> tachoColors.work
        else -> tachoColors.rest
    }

    CountdownMetricCard(
        title = "56h / 90h NEDĒĻA",
        mainValue = TachoRulesEngine.formatDurationHm(remaining),
        accentColor = accent,
        progress = progress,
        badgeText = "90h atl. ${TachoRulesEngine.formatDurationHm(calc.twoWeekRemainingMs)}",
        subtitle = "Šonedēļ: ${TachoRulesEngine.formatDurationHm(calc.thisWeekDrivingMs)} / ${TachoRulesEngine.formatDurationHm(calc.effectiveThisWeekLimitMs)}",
        modifier = modifier.testTag("card_limit_weekly")
    )
}

@Composable
private fun CountdownMetricCard(
    title: String,
    mainValue: String,
    accentColor: Color,
    progress: Float,
    badgeText: String,
    subtitle: String,
    modifier: Modifier = Modifier
) {
    val tachoColors = LocalTachoColors.current
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, tachoColors.cardBorder),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = mainValue,
                style = MaterialTheme.typography.displayMedium.copy(fontSize = 26.sp, lineHeight = 30.sp),
                color = if (tachoColors.isOledNight) tachoColors.timerPrimaryText else accentColor,
                maxLines = 1
            )
            LinearProgressIndicator(
                progress = { progress },
                color = accentColor,
                trackColor = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
            )
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = MaterialTheme.colorScheme.surfaceVariant
            ) {
                Text(
                    text = badgeText,
                    style = MaterialTheme.typography.labelSmall,
                    color = accentColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                )
            }
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun WeeklyRestWarningStrip(
    remainingBeforeWeeklyMs: Long,
    debtCount: Int,
    totalDebtMs: Long,
    onClick: () -> Unit
) {
    val tachoColors = LocalTachoColors.current
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = tachoColors.dangerContainer,
        border = BorderStroke(1.dp, tachoColors.danger),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.Warning,
                contentDescription = "Iknedēļas atpūtas brīdinājums",
                tint = tachoColors.danger,
                modifier = Modifier.size(22.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "6×24h termiņš: vēl ${TachoRulesEngine.formatDurationHm(remainingBeforeWeeklyMs)}",
                    style = MaterialTheme.typography.labelLarge,
                    color = tachoColors.danger
                )
                if (debtCount > 0) {
                    Text(
                        text = "Aktīvs kompensācijas parāds ($debtCount): ${TachoRulesEngine.formatDurationHm(totalDebtMs)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}

@Composable
private fun BigActivityButton(
    type: ActivityType,
    icon: ImageVector,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tachoColors = LocalTachoColors.current
    val accent = tachoColors.colorFor(type)
    val container = if (isSelected) accent else tachoColors.containerFor(type)
    val contentColor = if (isSelected) Color.Black else accent

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = container,
        border = BorderStroke(
            width = if (isSelected) 2.5.dp else 1.2.dp,
            color = accent.copy(alpha = if (isSelected) 1f else 0.65f)
        ),
        modifier = modifier
            .height(68.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = type.labelLv,
                tint = contentColor,
                modifier = Modifier.size(24.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = type.labelLv,
                style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp),
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

private fun formatClockHm(utcMs: Long): String {
    return SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(utcMs))
}

private fun formatMinSec(ms: Long): String {
    val sec = (ms.coerceAtLeast(0L) / 1000L)
    return String.format("%02d:%02d", sec / 60, sec % 60)
}
