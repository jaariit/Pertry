package com.example

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.alerts.AlertManager
import com.example.data.SettingsDataStore
import com.example.data.TachoDatabase
import com.example.data.TachoRepository
import com.example.model.ActivityType
import com.example.service.LocationTrackingService
import com.example.ui.screens.CockpitScreen
import com.example.ui.screens.RouteMapScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.ShiftsScreen
import com.example.ui.screens.TimelineScreen
import com.example.ui.theme.TahoBortsTheme
import com.example.viewmodel.TachoViewModel

private enum class TachoTab(
    val route: String,
    val labelLv: String,
    val icon: ImageVector
) {
    COCKPIT("cockpit", "Kabīne", Icons.Filled.Speed),
    SHIFTS("shifts", "Maiņas", Icons.Filled.Assessment),
    MAP("map", "Karte", Icons.Filled.Map),
    TIMELINE("timeline", "Grafiks", Icons.Filled.Timeline),
    SETTINGS("settings", "Iestatījumi", Icons.Filled.Settings)
}

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )

        val db = TachoDatabase.getInstance(applicationContext)
        val settingsStore = SettingsDataStore(applicationContext)
        val repository = TachoRepository(db, settingsStore)
        val alertManager = AlertManager(applicationContext)
        val vmFactory = TachoViewModel.Factory(repository, alertManager)

        setContent {
            val viewModel: TachoViewModel = viewModel(factory = vmFactory)
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()
            val statusMessage by viewModel.statusMessage.collectAsStateWithLifecycle()

            // Dynamically keep screen awake during active shift or non-rest activity
            val shouldKeepScreenOn = uiState.settings.keepScreenOnDuringShift &&
                (uiState.activeShift != null || uiState.calc.currentActivity != ActivityType.REST)
            LaunchedEffect(shouldKeepScreenOn) {
                if (shouldKeepScreenOn) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
            }

            TahoBortsTheme(oledNightMode = uiState.settings.oledNightMode) {
                TahoBortsApp(
                    viewModel = viewModel,
                    uiState = uiState,
                    statusMessage = statusMessage
                )
            }
        }
    }
}

@Composable
private fun TahoBortsApp(
    viewModel: TachoViewModel,
    uiState: com.example.viewmodel.TachoUiState,
    statusMessage: String?
) {
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    var selectedTab by rememberSaveable { mutableStateOf(TachoTab.COCKPIT) }
    var isCockpitDetailedMode by rememberSaveable { mutableStateOf(false) }

    var hasLocationPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        )
    }

    val permissionsToRequest = remember {
        buildList {
            add(Manifest.permission.ACCESS_FINE_LOCATION)
            add(Manifest.permission.ACCESS_COARSE_LOCATION)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }.toTypedArray()
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val locGranted = results[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            results[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        hasLocationPermission = locGranted
        if (locGranted) {
            LocationTrackingService.startService(context)
        }
    }

    // Request permissions & launch Foreground Service once on startup
    LaunchedEffect(Unit) {
        if (hasLocationPermission) {
            LocationTrackingService.startService(context)
        } else {
            permissionLauncher.launch(permissionsToRequest)
        }
    }

    // Show snackbar feedback for actions (export/import, adjustments, shift changes)
    LaunchedEffect(statusMessage) {
        if (!statusMessage.isNullOrBlank()) {
            snackbarHostState.showSnackbar(statusMessage)
            viewModel.clearStatusMessage()
        }
    }

    // System Back: secondary tabs -> Cockpit (Detailed), Detailed Cockpit -> Focus Mode
    BackHandler(enabled = selectedTab != TachoTab.COCKPIT || isCockpitDetailedMode) {
        if (selectedTab != TachoTab.COCKPIT) {
            selectedTab = TachoTab.COCKPIT
        } else if (isCockpitDetailedMode) {
            isCockpitDetailedMode = false
        }
    }

    val showNavigationChrome = selectedTab != TachoTab.COCKPIT || isCockpitDetailedMode

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavigationRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                if (showNavigationChrome && !useNavigationRail) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface
                    ) {
                        TachoTab.entries.forEach { tab ->
                            NavigationBarItem(
                                selected = selectedTab == tab,
                                onClick = { selectedTab = tab },
                                icon = {
                                    Icon(
                                        imageVector = tab.icon,
                                        contentDescription = tab.labelLv
                                    )
                                },
                                label = { Text(tab.labelLv, maxLines = 1) },
                                modifier = Modifier.testTag("nav_tab_${tab.route}")
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (showNavigationChrome && useNavigationRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface
                    ) {
                        TachoTab.entries.forEach { tab ->
                            NavigationRailItem(
                                selected = selectedTab == tab,
                                onClick = { selectedTab = tab },
                                icon = {
                                    Icon(
                                        imageVector = tab.icon,
                                        contentDescription = tab.labelLv
                                    )
                                },
                                label = { Text(tab.labelLv) },
                                modifier = Modifier.testTag("rail_tab_${tab.route}")
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f)) {
                    when (selectedTab) {
                        TachoTab.COCKPIT -> CockpitScreen(
                            uiState = uiState,
                            isDetailedMode = isCockpitDetailedMode,
                            onToggleDetailedMode = { isCockpitDetailedMode = !isCockpitDetailedMode },
                            onSwitchActivity = viewModel::switchActivity,
                            onAdjustStartBack = viewModel::adjustCurrentStartBack,
                            onToggleOledMode = viewModel::toggleOledNightMode,
                            onToggleFerryMode = viewModel::toggleFerryMode,
                            onDismissQuickRestPrompt = viewModel::dismissQuickRestPrompt,
                            onOpenShiftsTab = {
                                isCockpitDetailedMode = true
                                selectedTab = TachoTab.SHIFTS
                            }
                        )
                        TachoTab.SHIFTS -> ShiftsScreen(
                            uiState = uiState,
                            onStartShift = viewModel::startShift,
                            onEndShift = viewModel::endShift,
                            onTogglePerDiem = viewModel::toggleShiftPerDiem,
                            onDeleteShift = viewModel::deleteShift,
                            onMarkDebtCompensated = viewModel::markDebtCompensated,
                            onChangeMonth = viewModel::changeReportMonth
                        )
                        TachoTab.MAP -> RouteMapScreen(
                            uiState = uiState
                        )
                        TachoTab.TIMELINE -> TimelineScreen(
                            uiState = uiState,
                            onChangeDay = viewModel::changeTimelineDay,
                            onResetToday = viewModel::resetTimelineToToday,
                            onUpdateEvent = viewModel::updateActivityEvent,
                            onDeleteEvent = viewModel::deleteActivityEvent,
                            onInsertRestUntilNow = viewModel::insertRestUntilNow
                        )
                        TachoTab.SETTINGS -> SettingsScreen(
                            uiState = uiState,
                            hasLocationPermission = hasLocationPermission,
                            onRequestPermissions = { permissionLauncher.launch(permissionsToRequest) },
                            onToggleOledNight = viewModel::toggleOledNightMode,
                            onSetKeepScreenOn = viewModel::setKeepScreenOn,
                            onSetAutoTacho = viewModel::setAutoTacho,
                            onSetTunnelGuard = viewModel::setTunnelGuard,
                            onSetAlert30Min = viewModel::setAlert30Min,
                            onSetAlert15Min = viewModel::setAlert15Min,
                            onSetVoiceAlerts = viewModel::setVoiceAlerts,
                            onSetSoundAlerts = viewModel::setSoundAlerts,
                            onCustomSoundSelected = { uri -> viewModel.setCustomAlertSound(context, uri) },
                            onTestAlert = viewModel::testAlert,
                            onExportJson = { uri -> viewModel.exportJson(context, uri) },
                            onImportJson = { uri -> viewModel.importJson(context, uri) },
                            onExportCsv = { uri -> viewModel.exportCsv(context, uri) },
                            onImportCsv = { uri -> viewModel.importCsv(context, uri) }
                        )
                    }
                }
            }
        }
    }
}
