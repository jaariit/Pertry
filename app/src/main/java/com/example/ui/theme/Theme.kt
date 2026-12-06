package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.example.model.ActivityType

@Immutable
data class TachoSemanticColors(
    val isOledNight: Boolean,
    val driving: Color,
    val drivingContainer: Color,
    val work: Color,
    val workContainer: Color,
    val available: Color,
    val availableContainer: Color,
    val rest: Color,
    val restContainer: Color,
    val danger: Color,
    val dangerContainer: Color,
    val warning: Color,
    val cardBorder: Color,
    val timerPrimaryText: Color
) {
    fun colorFor(type: ActivityType): Color = when (type) {
        ActivityType.DRIVING -> driving
        ActivityType.WORK -> work
        ActivityType.AVAILABLE -> available
        ActivityType.REST -> rest
    }

    fun containerFor(type: ActivityType): Color = when (type) {
        ActivityType.DRIVING -> drivingContainer
        ActivityType.WORK -> workContainer
        ActivityType.AVAILABLE -> availableContainer
        ActivityType.REST -> restContainer
    }
}

private val MatteSemanticColors = TachoSemanticColors(
    isOledNight = false,
    driving = DriveGreen,
    drivingContainer = DriveGreenContainer,
    work = WorkAmber,
    workContainer = WorkAmberContainer,
    available = AvailableBlue,
    availableContainer = AvailableBlueContainer,
    rest = RestViolet,
    restContainer = RestVioletContainer,
    danger = AlertRed,
    dangerContainer = AlertRedContainer,
    warning = WorkAmber,
    cardBorder = CockpitOutline,
    timerPrimaryText = CockpitTextPrimary
)

private val OledSemanticColors = TachoSemanticColors(
    isOledNight = true,
    driving = OledDriveGreen,
    drivingContainer = Color(0xFF0A140C),
    work = OledWorkAmber,
    workContainer = Color(0xFF171006),
    available = OledAvailableBlue,
    availableContainer = Color(0xFF080F19),
    rest = OledRestViolet,
    restContainer = Color(0xFF120B17),
    danger = OledRedPrimary,
    dangerContainer = Color(0xFF1A0707),
    warning = OledRedSoft,
    cardBorder = OledOutline,
    timerPrimaryText = OledRedPrimary
)

val LocalTachoColors = staticCompositionLocalOf { MatteSemanticColors }

private val MatteDarkColorScheme = darkColorScheme(
    primary = DriveGreen,
    onPrimary = Color(0xFF061B0D),
    primaryContainer = DriveGreenContainer,
    onPrimaryContainer = Color(0xFFBBF7D0),
    secondary = WorkAmber,
    onSecondary = Color(0xFF211502),
    secondaryContainer = WorkAmberContainer,
    onSecondaryContainer = Color(0xFFFDE68A),
    tertiary = RestViolet,
    onTertiary = Color(0xFF1D0930),
    tertiaryContainer = RestVioletContainer,
    onTertiaryContainer = Color(0xFFE9D5FF),
    background = CockpitBg,
    onBackground = CockpitTextPrimary,
    surface = CockpitSurface,
    onSurface = CockpitTextPrimary,
    surfaceVariant = CockpitSurfaceElevated,
    onSurfaceVariant = CockpitTextSecondary,
    outline = CockpitOutline,
    outlineVariant = Color(0xFF282630),
    error = AlertRed,
    onError = Color.White,
    errorContainer = AlertRedContainer,
    onErrorContainer = Color(0xFFFECACA)
)

private val OledNightColorScheme = darkColorScheme(
    primary = OledRedPrimary,
    onPrimary = Color.Black,
    primaryContainer = Color(0xFF1A0707),
    onPrimaryContainer = OledRedPrimary,
    secondary = OledRedSoft,
    onSecondary = Color.Black,
    secondaryContainer = Color(0xFF120808),
    onSecondaryContainer = OledRedPrimary,
    tertiary = OledGrayText,
    onTertiary = Color.Black,
    tertiaryContainer = Color(0xFF0F0B0D),
    onTertiaryContainer = OledGrayText,
    background = OledBg,
    onBackground = OledGrayText,
    surface = OledSurface,
    onSurface = OledGrayText,
    surfaceVariant = OledSurfaceElevated,
    onSurfaceVariant = Color(0xFF6B5A5C),
    outline = OledOutline,
    outlineVariant = Color(0xFF1B0C0D),
    error = OledRedPrimary,
    onError = Color.Black,
    errorContainer = Color(0xFF1F0808),
    onErrorContainer = OledRedPrimary
)

@Composable
fun TahoBortsTheme(
    oledNightMode: Boolean = false,
    content: @Composable () -> Unit
) {
    val colorScheme = if (oledNightMode) OledNightColorScheme else MatteDarkColorScheme
    val semanticColors = if (oledNightMode) OledSemanticColors else MatteSemanticColors

    CompositionLocalProvider(LocalTachoColors provides semanticColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = TachoTypography,
            content = content
        )
    }
}
