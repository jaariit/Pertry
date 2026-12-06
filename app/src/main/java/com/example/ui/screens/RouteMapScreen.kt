package com.example.ui.screens

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.BitmapDrawable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Route
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.model.ActivityType
import com.example.model.GpsPoint
import com.example.ui.theme.LocalTachoColors
import com.example.ui.theme.MonoFontFamily
import com.example.viewmodel.TachoUiState
import com.example.viewmodel.startOfDayMs
import kotlinx.coroutines.delay
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class MapRangeFilter(val labelLv: String) {
    TODAY("Šodien"),
    WEEK("7 dienas"),
    ALL("Viss maršruts")
}

@Composable
fun RouteMapScreen(
    uiState: TachoUiState,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val tachoColors = LocalTachoColors.current

    // Configure osmdroid offline tile cache strictly in internal storage (zero storage permissions)
    remember {
        val baseDir = File(context.filesDir, "osmdroid").apply { mkdirs() }
        val tileDir = File(baseDir, "tiles").apply { mkdirs() }
        Configuration.getInstance().apply {
            userAgentValue = "TahoBorts-OfflineTacho/1.0"
            osmdroidBasePath = baseDir
            osmdroidTileCache = tileDir
        }
        true
    }

    var rangeFilter by remember { mutableStateOf(MapRangeFilter.TODAY) }
    val filteredPoints = remember(uiState.gpsPoints, rangeFilter) {
        val now = System.currentTimeMillis()
        when (rangeFilter) {
            MapRangeFilter.TODAY -> {
                val start = startOfDayMs(now)
                uiState.gpsPoints.filter { it.timestampMs >= start }
            }
            MapRangeFilter.WEEK -> {
                val start = now - 7L * 24L * 3600_000L
                uiState.gpsPoints.filter { it.timestampMs >= start }
            }
            MapRangeFilter.ALL -> uiState.gpsPoints
        }
    }

    var isPlaying by remember { mutableStateOf(false) }
    var playbackSpeed by remember { mutableIntStateOf(5) } // 1x, 5x, 20x
    var replayIndex by remember { mutableFloatStateOf(0f) }

    // Keep replayIndex within bounds when filter changes
    LaunchedEffect(filteredPoints.size) {
        if (filteredPoints.isEmpty()) {
            replayIndex = 0f
            isPlaying = false
        } else if (replayIndex >= filteredPoints.size) {
            replayIndex = (filteredPoints.size - 1).toFloat()
        }
    }

    // Playback loop
    LaunchedEffect(isPlaying, playbackSpeed, filteredPoints.size) {
        if (!isPlaying || filteredPoints.size < 2) return@LaunchedEffect
        val delayMs = when (playbackSpeed) {
            1 -> 600L
            5 -> 200L
            else -> 70L
        }
        while (isPlaying && filteredPoints.isNotEmpty()) {
            val next = replayIndex.toInt() + 1
            if (next >= filteredPoints.size) {
                replayIndex = (filteredPoints.size - 1).toFloat()
                isPlaying = false
            } else {
                replayIndex = next.toFloat()
            }
            delay(delayMs)
        }
    }

    val currentReplayPoint = filteredPoints.getOrNull(replayIndex.toInt().coerceIn(0, (filteredPoints.size - 1).coerceAtLeast(0)))
    val truckDrawable = remember(tachoColors.isOledNight) {
        createTruckMarkerDrawable(context, tachoColors.isOledNight)
    }
    var mapViewRef by remember { mutableStateOf<MapView?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            mapViewRef?.onPause()
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // Filter chips + color legend bar
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                MapRangeFilter.entries.forEach { filter ->
                    FilterChip(
                        selected = rangeFilter == filter,
                        onClick = { rangeFilter = filter },
                        label = { Text(filter.labelLv) }
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                LegendDot(color = Color(0xFF22C55E), label = ">50 km/h")
                LegendDot(color = Color(0xFFFACC15), label = "<30 km/h")
                LegendDot(color = Color(0xFFF97316), label = "Darbs")
                LegendDot(color = Color(0xFF3B82F6), label = "Pauze")
            }
        }

        // osmdroid Map Container
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            AndroidView(
                factory = { ctx ->
                    MapView(ctx).apply {
                        setTileSource(TileSourceFactory.MAPNIK)
                        setMultiTouchControls(true)
                        controller.setZoom(11.0)
                        val initialLat = uiState.telemetry.lastLat ?: filteredPoints.lastOrNull()?.lat ?: 56.9496
                        val initialLng = uiState.telemetry.lastLng ?: filteredPoints.lastOrNull()?.lng ?: 24.1052
                        controller.setCenter(GeoPoint(initialLat, initialLng))
                        onResume()
                        mapViewRef = this
                    }
                },
                update = { mapView ->
                    applyNightTileFilter(mapView, tachoColors.isOledNight)
                    redrawRouteAndTruck(
                        mapView = mapView,
                        points = filteredPoints,
                        activePoint = currentReplayPoint,
                        truckDrawable = truckDrawable,
                        followTruck = isPlaying
                    )
                },
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("osmdroid_map_view")
            )

            // Center on live GPS or latest route point FAB
            FloatingActionButton(
                onClick = {
                    val targetLat = uiState.telemetry.lastLat ?: currentReplayPoint?.lat ?: 56.9496
                    val targetLng = uiState.telemetry.lastLng ?: currentReplayPoint?.lng ?: 24.1052
                    mapViewRef?.controller?.animateTo(GeoPoint(targetLat, targetLng))
                    mapViewRef?.controller?.setZoom(13.5)
                },
                containerColor = MaterialTheme.colorScheme.surface,
                contentColor = tachoColors.driving,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(14.dp)
                    .testTag("btn_center_map_gps")
            ) {
                Icon(Icons.Filled.MyLocation, contentDescription = "Centrēt uz GPS pozīciju")
            }

            if (filteredPoints.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                    border = BorderStroke(1.dp, tachoColors.cardBorder),
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(12.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Filled.Route,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Maršruta punkti tiek ierakstīti automātiski braukšanas laikā (ik 15s).",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }

        // Interactive Route Replay Deck (Slider + Play/Pause + Speed + Telemetry Readout)
        Surface(
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, tachoColors.cardBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (currentReplayPoint != null) {
                    val actColor = tachoColors.colorFor(currentReplayPoint.activity)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = formatClockHms(currentReplayPoint.timestampMs),
                            style = MaterialTheme.typography.titleMedium.copy(fontFamily = MonoFontFamily),
                            color = tachoColors.timerPrimaryText
                        )
                        Text(
                            text = "${currentReplayPoint.speedKmh.toInt()} km/h",
                            style = MaterialTheme.typography.titleMedium.copy(fontFamily = MonoFontFamily),
                            color = actColor
                        )
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = tachoColors.containerFor(currentReplayPoint.activity)
                        ) {
                            Text(
                                text = if (currentReplayPoint.isTunnelInterpolated) {
                                    "${currentReplayPoint.activity.shortCode} • TUNNEL"
                                } else {
                                    currentReplayPoint.activity.labelLv
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = actColor,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                } else {
                    Text(
                        text = "Maršruta atskaņošana (${filteredPoints.size} punkti)",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    IconButton(
                        onClick = {
                            if (filteredPoints.size >= 2) {
                                if (!isPlaying && replayIndex.toInt() >= filteredPoints.size - 1) {
                                    replayIndex = 0f
                                }
                                isPlaying = !isPlaying
                            }
                        },
                        enabled = filteredPoints.size >= 2,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(tachoColors.drivingContainer)
                            .testTag("btn_replay_play_pause")
                    ) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                            contentDescription = if (isPlaying) "Pauzēt atskaņošanu" else "Atskaņot maršrutu",
                            tint = tachoColors.driving
                        )
                    }

                    Slider(
                        value = replayIndex,
                        onValueChange = {
                            isPlaying = false
                            replayIndex = it
                        },
                        valueRange = 0f..(filteredPoints.size - 1).coerceAtLeast(1).toFloat(),
                        enabled = filteredPoints.size >= 2,
                        colors = SliderDefaults.colors(
                            thumbColor = tachoColors.driving,
                            activeTrackColor = tachoColors.driving
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("slider_route_replay")
                    )

                    TextButton(
                        onClick = {
                            playbackSpeed = when (playbackSpeed) {
                                1 -> 5
                                5 -> 20
                                else -> 1
                            }
                        },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("btn_replay_speed")
                    ) {
                        Text(
                            text = "${playbackSpeed}×",
                            style = MaterialTheme.typography.labelLarge.copy(fontFamily = MonoFontFamily),
                            color = tachoColors.timerPrimaryText
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LegendDot(color: Color, label: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(color)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

private fun applyNightTileFilter(mapView: MapView, oledNightMode: Boolean) {
    val matrix = if (oledNightMode) {
        // Deep red-tinted inverted dark map for OLED night vision
        floatArrayOf(
            -0.55f, 0f, 0f, 0f, 120f,
            0f, -0.25f, 0f, 0f, 35f,
            0f, 0f, -0.25f, 0f, 35f,
            0f, 0f, 0f, 1f, 0f
        )
    } else {
        // Matte dark map tint
        floatArrayOf(
            -0.85f, 0f, 0f, 0f, 235f,
            0f, -0.85f, 0f, 0f, 235f,
            0f, 0f, -0.85f, 0f, 240f,
            0f, 0f, 0f, 1f, 0f
        )
    }
    mapView.overlayManager.tilesOverlay.setColorFilter(ColorMatrixColorFilter(ColorMatrix(matrix)))
}

private fun redrawRouteAndTruck(
    mapView: MapView,
    points: List<GpsPoint>,
    activePoint: GpsPoint?,
    truckDrawable: BitmapDrawable,
    followTruck: Boolean
) {
    mapView.overlays.clear()

    if (points.size >= 2) {
        // Draw color-coded route segments according to speed & activity
        for (i in 0 until points.size - 1) {
            val a = points[i]
            val b = points[i + 1]
            val segmentColor = colorForSegment(b)
            val polyline = Polyline(mapView).apply {
                addPoint(GeoPoint(a.lat, a.lng))
                addPoint(GeoPoint(b.lat, b.lng))
                outlinePaint.color = segmentColor
                outlinePaint.strokeWidth = 10f
                outlinePaint.strokeCap = Paint.Cap.ROUND
            }
            mapView.overlays.add(polyline)
        }
    }

    if (activePoint != null) {
        val geo = GeoPoint(activePoint.lat, activePoint.lng)
        val marker = Marker(mapView).apply {
            position = geo
            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
            icon = truckDrawable
            title = "${formatClockHms(activePoint.timestampMs)} • ${activePoint.speedKmh.toInt()} km/h (${activePoint.activity.labelLv})"
        }
        mapView.overlays.add(marker)
        if (followTruck) {
            mapView.controller.animateTo(geo)
        }
    }

    mapView.invalidate()
}

private fun colorForSegment(point: GpsPoint): Int {
    return when (point.activity) {
        ActivityType.DRIVING -> when {
            point.speedKmh > 50f -> AndroidColor.parseColor("#22C55E") // Green > 50 km/h
            point.speedKmh < 30f -> AndroidColor.parseColor("#FACC15") // Yellow < 30 km/h
            else -> AndroidColor.parseColor("#84CC16")                 // Medium speed 30-50 km/h
        }
        ActivityType.WORK -> AndroidColor.parseColor("#F97316")        // Orange = work
        ActivityType.REST, ActivityType.AVAILABLE -> AndroidColor.parseColor("#3B82F6") // Blue = pause
    }
}

private fun createTruckMarkerDrawable(context: Context, oledNightMode: Boolean): BitmapDrawable {
    val size = 72
    val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)

    val outerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = if (oledNightMode) AndroidColor.parseColor("#C94141") else AndroidColor.parseColor("#22C55E")
        style = Paint.Style.FILL
    }
    val innerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.parseColor("#12141A")
        style = Paint.Style.FILL
    }
    val cabPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = if (oledNightMode) AndroidColor.parseColor("#FF8A8A") else AndroidColor.WHITE
        style = Paint.Style.FILL
    }

    canvas.drawCircle(size / 2f, size / 2f, size / 2f - 2f, outerPaint)
    canvas.drawCircle(size / 2f, size / 2f, size / 2f - 9f, innerPaint)
    // Simple stylized truck cab top/front silhouette inside marker
    canvas.drawRoundRect(RectF(20f, 22f, 52f, 44f), 6f, 6f, cabPaint)
    canvas.drawCircle(27f, 48f, 4.5f, cabPaint)
    canvas.drawCircle(45f, 48f, 4.5f, cabPaint)

    return BitmapDrawable(context.resources, bmp)
}

private fun formatClockHms(ms: Long): String =
    SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(ms))
