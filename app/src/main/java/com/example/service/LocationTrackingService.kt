package com.example.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.os.Build
import android.os.IBinder
import android.os.Looper
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.alerts.AlertManager
import com.example.data.SettingsDataStore
import com.example.data.TachoDatabase
import com.example.data.TachoRepository
import com.example.engine.TachoRulesEngine
import com.example.model.ActivityType
import com.example.model.AppSettings
import com.example.model.GpsPoint
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sqrt

data class TelemetrySnapshot(
    val isServiceRunning: Boolean = false,
    val hasLocationFix: Boolean = false,
    val speedKmh: Float = 0f,
    val accuracyMeters: Float = 0f,
    val lastLat: Double? = null,
    val lastLng: Double? = null,
    val lastFixTimeMs: Long = 0L,
    val vibrationIntensity: Float = 0f,
    val isTunnelGuardActive: Boolean = false,
    val tunnelGuardRemainingMs: Long = 0L,
    val showQuickRestPrompt: Boolean = false
)

/**
 * Persistent Foreground Service managing real GPS tracking (FusedLocationProviderClient),
 * accelerometer-backed Tunnel Guard (up to 12 minutes without GPS fix),
 * Auto-Tacho switching (>15 km/h for 20s -> DRIVING; <3 km/h for 2m -> WORK + quick REST prompt),
 * Smart Breadcrumbs (15s while driving, start/end only while stopped),
 * and background EU 561/2006 limit monitoring + voice/sound alerts.
 */
class LocationTrackingService : Service(), SensorEventListener {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private lateinit var repository: TachoRepository
    private lateinit var alertManager: AlertManager
    private lateinit var fusedLocationClient: FusedLocationProviderClient
    private lateinit var sensorManager: SensorManager

    private var currentSettings: AppSettings = AppSettings()
    private var currentActivity: ActivityType = ActivityType.REST
    private var tickerJob: Job? = null

    // Auto-Tacho timers
    private var highSpeedStartMs: Long? = null
    private var lowSpeedStartMs: Long? = null

    // Tunnel Guard state
    private var tunnelGuardStartMs: Long? = null
    private var lastGoodFixTimeMs: Long = 0L
    private var lastLocation: Location? = null
    private var wasInTunnel: Boolean = false

    // Accelerometer rolling cabin vibration estimator
    private var smoothedVibration: Float = 0f

    // Smart Breadcrumbs state
    private var lastSavedBreadcrumbTimeMs: Long = 0L
    private var lastSavedActivity: ActivityType? = null
    private var stopStartRecorded: Boolean = false

    private val locationCallback = object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
            val location = result.lastLocation ?: return
            handleLocationUpdate(location)
        }
    }

    override fun onCreate() {
        super.onCreate()
        val db = TachoDatabase.getInstance(applicationContext)
        val settingsStore = SettingsDataStore(applicationContext)
        repository = TachoRepository(db, settingsStore)
        alertManager = AlertManager(applicationContext)
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this)
        sensorManager = getSystemService(Context.SENSOR_SERVICE) as SensorManager

        createNotificationChannels()
        startForegroundSafe()
        registerAccelerometer()
        startLocationUpdates()
        startMonitoringLoops()

        _telemetry.value = _telemetry.value.copy(isServiceRunning = true)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_DISMISS_REST_PROMPT -> {
                _telemetry.value = _telemetry.value.copy(showQuickRestPrompt = false)
            }
            ACTION_SWITCH_TO_REST -> {
                _telemetry.value = _telemetry.value.copy(showQuickRestPrompt = false)
                serviceScope.launch {
                    repository.switchActivity(ActivityType.REST, System.currentTimeMillis(), source = "QUICK_PROMPT")
                }
            }
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        super.onDestroy()
        try {
            fusedLocationClient.removeLocationUpdates(locationCallback)
        } catch (_: Exception) {
        }
        try {
            sensorManager.unregisterListener(this)
        } catch (_: Exception) {
        }
        alertManager.release()
        tickerJob?.cancel()
        serviceScope.cancel()
        _telemetry.value = _telemetry.value.copy(
            isServiceRunning = false,
            isTunnelGuardActive = false,
            tunnelGuardRemainingMs = 0L
        )
    }

    private fun startForegroundSafe() {
        val notification = buildNotification(
            activityLabel = currentActivity.labelLv,
            speedKmh = 0f,
            remainingText = "4h 30m • 9h 00m",
            tunnelActive = false
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val hasLoc = hasLocationPermission()
            val serviceType = if (hasLoc) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
            } else {
                0
            }
            try {
                if (serviceType != 0) {
                    startForeground(NOTIFICATION_ID, notification, serviceType)
                } else {
                    startForeground(NOTIFICATION_ID, notification)
                }
            } catch (e: Exception) {
                Log.w(TAG, "Foreground start fallback: ${e.message}")
                startForeground(NOTIFICATION_ID, notification)
            }
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun registerAccelerometer() {
        val accel = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        if (accel != null) {
            sensorManager.registerListener(this, accel, SensorManager.SENSOR_DELAY_NORMAL)
        }
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (event?.sensor?.type != Sensor.TYPE_ACCELEROMETER) return
        val x = event.values[0]
        val y = event.values[1]
        val z = event.values[2]
        val magnitude = sqrt((x * x + y * y + z * z).toDouble()).toFloat()
        val deltaFromGravity = abs(magnitude - SensorManager.GRAVITY_EARTH)
        // Low-pass smoothed vibration metric (moving truck cabin typically > 0.25 m/s^2)
        smoothedVibration = smoothedVibration * 0.85f + deltaFromGravity * 0.15f
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    private fun startLocationUpdates() {
        if (!hasLocationPermission()) return
        val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 3_000L)
            .setMinUpdateIntervalMillis(2_000L)
            .build()
        try {
            fusedLocationClient.requestLocationUpdates(
                request,
                locationCallback,
                Looper.getMainLooper()
            )
        } catch (se: SecurityException) {
            Log.w(TAG, "Missing location permission for GPS updates: ${se.message}")
        }
    }

    private fun handleLocationUpdate(location: Location) {
        val nowMs = System.currentTimeMillis()
        val accuracy = location.accuracy
        val speedKmh = if (location.hasSpeed()) location.speed * 3.6f else 0f

        // Check Tunnel Guard trigger on poor accuracy (> 60m) while driving
        if (accuracy > TUNNEL_ACCURACY_THRESHOLD_M) {
            if (currentActivity == ActivityType.DRIVING && currentSettings.tunnelGuardEnabled) {
                activateOrMaintainTunnelGuard(nowMs)
            }
            _telemetry.value = _telemetry.value.copy(
                accuracyMeters = accuracy,
                vibrationIntensity = smoothedVibration
            )
            return
        }

        // Good GPS fix received
        val returningFromTunnel = wasInTunnel
        wasInTunnel = false
        tunnelGuardStartMs = null
        lastGoodFixTimeMs = nowMs
        lastLocation = location

        _telemetry.value = _telemetry.value.copy(
            hasLocationFix = true,
            speedKmh = speedKmh,
            accuracyMeters = accuracy,
            lastLat = location.latitude,
            lastLng = location.longitude,
            lastFixTimeMs = nowMs,
            vibrationIntensity = smoothedVibration,
            isTunnelGuardActive = false,
            tunnelGuardRemainingMs = 0L
        )

        // Auto-Tacho evaluation
        if (currentSettings.autoTachoEnabled) {
            evaluateAutoTacho(speedKmh, nowMs)
        } else {
            highSpeedStartMs = null
            lowSpeedStartMs = null
        }

        // Smart Breadcrumbs recording
        recordSmartBreadcrumb(location, speedKmh, accuracy, nowMs, returningFromTunnel)
    }

    private fun evaluateAutoTacho(speedKmh: Float, nowMs: Long) {
        // Speed > 15 km/h for > 20 seconds -> DRIVING
        if (speedKmh > AUTO_DRIVE_SPEED_KMH) {
            lowSpeedStartMs = null
            if (highSpeedStartMs == null) highSpeedStartMs = nowMs
            if (currentActivity != ActivityType.DRIVING &&
                nowMs - (highSpeedStartMs ?: nowMs) >= AUTO_DRIVE_CONFIRM_MS
            ) {
                serviceScope.launch {
                    repository.switchActivity(
                        newType = ActivityType.DRIVING,
                        nowMs = nowMs,
                        source = "AUTO_GPS",
                        note = "Auto-Tacho (${speedKmh.toInt()} km/h)"
                    )
                }
                _telemetry.value = _telemetry.value.copy(showQuickRestPrompt = false)
            }
        } else if (speedKmh < AUTO_STOP_SPEED_KMH) {
            highSpeedStartMs = null
            if (currentActivity == ActivityType.DRIVING) {
                if (lowSpeedStartMs == null) lowSpeedStartMs = nowMs
                if (nowMs - (lowSpeedStartMs ?: nowMs) >= AUTO_STOP_CONFIRM_MS) {
                    serviceScope.launch {
                        repository.switchActivity(
                            newType = ActivityType.WORK,
                            nowMs = nowMs,
                            source = "AUTO_GPS",
                            note = "Auto-Tacho apstāšanās (< 3 km/h)"
                        )
                    }
                    _telemetry.value = _telemetry.value.copy(showQuickRestPrompt = true)
                    lowSpeedStartMs = null
                }
            }
        } else {
            // Between 3 and 15 km/h (crawling traffic / yard maneuver) -> keep current state
            highSpeedStartMs = null
            lowSpeedStartMs = null
        }
    }

    private fun recordSmartBreadcrumb(
        location: Location,
        speedKmh: Float,
        accuracy: Float,
        nowMs: Long,
        returningFromTunnel: Boolean
    ) {
        val activity = currentActivity
        val activityChanged = lastSavedActivity != activity

        if (activity == ActivityType.DRIVING) {
            stopStartRecorded = false
            val shouldSave = returningFromTunnel ||
                activityChanged ||
                (nowMs - lastSavedBreadcrumbTimeMs >= DRIVING_BREADCRUMB_INTERVAL_MS)

            if (shouldSave) {
                lastSavedBreadcrumbTimeMs = nowMs
                lastSavedActivity = activity
                serviceScope.launch {
                    repository.insertGpsPoint(
                        GpsPoint(
                            lat = location.latitude,
                            lng = location.longitude,
                            speedKmh = speedKmh,
                            accuracyMeters = accuracy,
                            timestampMs = nowMs,
                            activity = activity,
                            isTunnelInterpolated = returningFromTunnel
                        )
                    )
                }
            }
        } else {
            // Stationary: save ONLY start point and end point of a stop
            if (!stopStartRecorded || activityChanged) {
                stopStartRecorded = true
                lastSavedBreadcrumbTimeMs = nowMs
                lastSavedActivity = activity
                serviceScope.launch {
                    repository.insertGpsPoint(
                        GpsPoint(
                            lat = location.latitude,
                            lng = location.longitude,
                            speedKmh = speedKmh,
                            accuracyMeters = accuracy,
                            timestampMs = nowMs,
                            activity = activity,
                            isTunnelInterpolated = false
                        )
                    )
                }
            }
        }
    }

    private fun activateOrMaintainTunnelGuard(nowMs: Long) {
        val cabinMoving = smoothedVibration >= TUNNEL_VIBRATION_THRESHOLD
        if (tunnelGuardStartMs == null) {
            if (cabinMoving) {
                tunnelGuardStartMs = nowMs
                wasInTunnel = true
            }
        }
        val started = tunnelGuardStartMs ?: return
        val elapsed = nowMs - started
        val remaining = (TUNNEL_GUARD_MAX_MS - elapsed).coerceAtLeast(0L)

        if (remaining > 0L && (cabinMoving || elapsed < 30_000L)) {
            lowSpeedStartMs = null // Prevent Auto-Tacho stop trigger inside tunnel
            _telemetry.value = _telemetry.value.copy(
                isTunnelGuardActive = true,
                tunnelGuardRemainingMs = remaining,
                vibrationIntensity = smoothedVibration
            )
        } else {
            // Tunnel Guard window expired (> 12 min) or truck completely stationary inside tunnel
            _telemetry.value = _telemetry.value.copy(
                isTunnelGuardActive = false,
                tunnelGuardRemainingMs = 0L,
                vibrationIntensity = smoothedVibration
            )
        }
    }

    private fun startMonitoringLoops() {
        // Observe settings & active state
        serviceScope.launch {
            repository.settingsFlow.collectLatest { settings ->
                currentSettings = settings
            }
        }

        // Observe events, ferry session, and debts -> update notification + fire alerts
        serviceScope.launch {
            combine(
                repository.eventsFlow,
                repository.activeFerryFlow,
                repository.debtsFlow
            ) { events, ferry, debts -> Triple(events, ferry, debts) }
                .collectLatest { (events, ferry, debts) ->
                    val latest = events.lastOrNull()
                    if (latest != null) {
                        val prev = currentActivity
                        currentActivity = latest.type
                        // When transitioning FROM stopped back TO driving, record stop end point if we have a fix
                        if (prev != ActivityType.DRIVING && currentActivity == ActivityType.DRIVING) {
                            lastLocation?.let { loc ->
                                repository.insertGpsPoint(
                                    GpsPoint(
                                        lat = loc.latitude,
                                        lng = loc.longitude,
                                        speedKmh = if (loc.hasSpeed()) loc.speed * 3.6f else 0f,
                                        accuracyMeters = loc.accuracy,
                                        timestampMs = System.currentTimeMillis(),
                                        activity = prev,
                                        isTunnelInterpolated = false
                                    )
                                )
                            }
                            stopStartRecorded = false
                        }
                    }

                    tickerJob?.cancel()
                    tickerJob = launch {
                        while (true) {
                            val nowMs = System.currentTimeMillis()
                            val state = TachoRulesEngine.calculate(events, nowMs, ferry, debts)

                            // Check GPS signal loss for Tunnel Guard (> 10s without fix while DRIVING)
                            if (currentActivity == ActivityType.DRIVING &&
                                currentSettings.tunnelGuardEnabled &&
                                lastGoodFixTimeMs > 0L &&
                                nowMs - lastGoodFixTimeMs > GPS_LOSS_TIMEOUT_MS
                            ) {
                                activateOrMaintainTunnelGuard(nowMs)
                            } else {
                                _telemetry.value = _telemetry.value.copy(
                                    vibrationIntensity = smoothedVibration
                                )
                            }

                            // Evaluate EU 561/2006 voice & sound alerts
                            alertManager.evaluateAndAlert(state, currentSettings)

                            // Update persistent foreground notification
                            val breakStr = TachoRulesEngine.formatDurationHm(state.breakProgress.remainingContinuousDrivingMs)
                            val dailyStr = TachoRulesEngine.formatDurationHm(state.effectiveDailyDrivingRemainingMs)
                            val snap = _telemetry.value
                            val notif = buildNotification(
                                activityLabel = state.currentActivity.labelLv,
                                speedKmh = snap.speedKmh,
                                remainingText = "Pauze: $breakStr • Diena: $dailyStr",
                                tunnelActive = snap.isTunnelGuardActive
                            )
                            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                            nm.notify(NOTIFICATION_ID, notif)

                            delay(5_000L)
                        }
                    }
                }
        }
    }

    private fun buildNotification(
        activityLabel: String,
        speedKmh: Float,
        remainingText: String,
        tunnelActive: Boolean
    ): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val tunnelBadge = if (tunnelActive) " • TUNNEL GUARD" else ""
        val speedText = if (speedKmh >= 1f) " • ${speedKmh.toInt()} km/h" else ""

        return NotificationCompat.Builder(this, CHANNEL_TRACKING_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("$activityLabel$speedText$tunnelBadge")
            .setContentText(remainingText)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_NAVIGATION)
            .setContentIntent(pendingIntent)
            .build()
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val trackingChannel = NotificationChannel(
                CHANNEL_TRACKING_ID,
                getString(R.string.notification_channel_tracking),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Pastāvīga GPS un ES 561/2006 taimeru darbība fonā"
            }
            nm.createNotificationChannel(trackingChannel)
        }
    }

    private fun hasLocationPermission(): Boolean {
        val fine = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
        val coarse = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION)
        return fine == PackageManager.PERMISSION_GRANTED || coarse == PackageManager.PERMISSION_GRANTED
    }

    companion object {
        private const val TAG = "LocationTrackingService"
        const val CHANNEL_TRACKING_ID = "tahoborts_tracking_channel"
        const val NOTIFICATION_ID = 56101

        const val ACTION_START = "com.example.action.START_TRACKING"
        const val ACTION_STOP = "com.example.action.STOP_TRACKING"
        const val ACTION_DISMISS_REST_PROMPT = "com.example.action.DISMISS_REST_PROMPT"
        const val ACTION_SWITCH_TO_REST = "com.example.action.SWITCH_TO_REST"

        const val AUTO_DRIVE_SPEED_KMH = 15f
        const val AUTO_DRIVE_CONFIRM_MS = 20_000L
        const val AUTO_STOP_SPEED_KMH = 3f
        const val AUTO_STOP_CONFIRM_MS = 120_000L

        const val TUNNEL_ACCURACY_THRESHOLD_M = 60f
        const val GPS_LOSS_TIMEOUT_MS = 10_000L
        const val TUNNEL_GUARD_MAX_MS = 12 * 60_000L
        const val TUNNEL_VIBRATION_THRESHOLD = 0.22f
        const val DRIVING_BREADCRUMB_INTERVAL_MS = 15_000L

        private val _telemetry = MutableStateFlow(TelemetrySnapshot())
        val telemetry: StateFlow<TelemetrySnapshot> = _telemetry.asStateFlow()

        fun dismissQuickRestPrompt() {
            _telemetry.value = _telemetry.value.copy(showQuickRestPrompt = false)
        }

        fun startService(context: Context) {
            val intent = Intent(context, LocationTrackingService::class.java).apply {
                action = ACTION_START
            }
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            } catch (e: Exception) {
                Log.w(TAG, "Unable to start foreground service: ${e.message}")
            }
        }
    }
}
