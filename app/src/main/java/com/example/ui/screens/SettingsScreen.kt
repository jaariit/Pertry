package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.ui.theme.LocalTachoColors
import com.example.viewmodel.TachoUiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SettingsScreen(
    uiState: TachoUiState,
    hasLocationPermission: Boolean,
    onRequestPermissions: () -> Unit,
    onToggleOledNight: () -> Unit,
    onSetKeepScreenOn: (Boolean) -> Unit,
    onSetAutoTacho: (Boolean) -> Unit,
    onSetTunnelGuard: (Boolean) -> Unit,
    onSetAlert30Min: (Boolean) -> Unit,
    onSetAlert15Min: (Boolean) -> Unit,
    onSetVoiceAlerts: (Boolean) -> Unit,
    onSetSoundAlerts: (Boolean) -> Unit,
    onCustomSoundSelected: (Uri?) -> Unit,
    onTestAlert: () -> Unit,
    onExportJson: (Uri) -> Unit,
    onImportJson: (Uri) -> Unit,
    onExportCsv: (Uri) -> Unit,
    onImportCsv: (Uri) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val tachoColors = LocalTachoColors.current
    val settings = uiState.settings

    val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())

    // Android SAF Launchers (Zero Storage Permissions, Bluetooth / Nearby Share ready)
    val exportJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri -> uri?.let(onExportJson) }

    val importJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri -> uri?.let(onImportJson) }

    val exportCsvLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv")
    ) { uri -> uri?.let(onExportCsv) }

    val importCsvLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri -> uri?.let(onImportCsv) }

    val customAudioLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            onCustomSoundSelected(uri)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Borta Datora Iestatījumi",
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground
        )

        // GPS & Foreground Service Status Card
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(
                1.dp,
                if (hasLocationPermission) tachoColors.driving.copy(alpha = 0.6f) else tachoColors.work
            ),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.GpsFixed,
                        contentDescription = "GPS un Fona serviss",
                        tint = if (hasLocationPermission) tachoColors.driving else tachoColors.work
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (uiState.telemetry.isServiceRunning) "Fona serviss AKTĪVS" else "Fona serviss neaktīvs",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (hasLocationPermission) {
                                "GPS atļauja piešķirta • Darbojas arī ar izslēgtu ekrānu"
                            } else {
                                "Nepieciešama GPS atļauja Auto-Tacho un maršruta ierakstam"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (!hasLocationPermission) {
                    Button(
                        onClick = onRequestPermissions,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("btn_grant_gps_permissions")
                    ) {
                        Text("Piešķirt GPS un paziņojumu atļaujas")
                    }
                }
            }
        }

        // Cab Display & Automation Section
        SettingsSectionCard(title = "Kabīne un GPS Automātika") {
            SettingToggleRow(
                title = "OLED Nakts režīms",
                subtitle = "Pilnīgi melns #000000 fons ar blāvi sarkaniem cipariem",
                checked = settings.oledNightMode,
                onCheckedChange = { onToggleOledNight() },
                testTag = "switch_settings_oled"
            )
            HorizontalDivider(color = tachoColors.cardBorder)
            SettingToggleRow(
                title = "Ekrāns vienmēr nomodā",
                subtitle = "Neizslēdz ekrānu aktīvas maiņas / braukšanas laikā",
                checked = settings.keepScreenOnDuringShift,
                onCheckedChange = onSetKeepScreenOn,
                testTag = "switch_keep_screen_on"
            )
            HorizontalDivider(color = tachoColors.cardBorder)
            SettingToggleRow(
                title = "Auto-Tacho (GPS automātika)",
                subtitle = ">15 km/h (20s) → Braukšana • <3 km/h (2m) → Cits darbs",
                checked = settings.autoTachoEnabled,
                onCheckedChange = onSetAutoTacho,
                testTag = "switch_auto_tacho"
            )
            HorizontalDivider(color = tachoColors.cardBorder)
            SettingToggleRow(
                title = "Tunnel Guard (Tuneļu aizsardzība)",
                subtitle = "Akselerometra vibrācija saglabā braukšanu līdz 12 min bez GPS",
                checked = settings.tunnelGuardEnabled,
                onCheckedChange = onSetTunnelGuard,
                testTag = "switch_tunnel_guard"
            )
        }

        // Alerts, TTS & Custom MP3 Section
        SettingsSectionCard(title = "Brīdinājumi un Balss Asistents (lv-LV)") {
            SettingToggleRow(
                title = "Brīdināt 30 min pirms limita",
                subtitle = "4h30m pauze, 9h/10h dienas braukšana, 13h/15h logs",
                checked = settings.alert30MinEnabled,
                onCheckedChange = onSetAlert30Min,
                testTag = "switch_alert_30m"
            )
            HorizontalDivider(color = tachoColors.cardBorder)
            SettingToggleRow(
                title = "Brīdināt 15 min pirms limita",
                subtitle = "Steidzams signāls stāvvietas meklēšanai",
                checked = settings.alert15MinEnabled,
                onCheckedChange = onSetAlert15Min,
                testTag = "switch_alert_15m"
            )
            HorizontalDivider(color = tachoColors.cardBorder)
            SettingToggleRow(
                title = "Balss brīdinājumi (TTS lv-LV)",
                subtitle = "Latviešu valodas balss paziņojumi kabīnē",
                checked = settings.voiceAlertsEnabled,
                onCheckedChange = onSetVoiceAlerts,
                testTag = "switch_voice_alerts"
            )
            HorizontalDivider(color = tachoColors.cardBorder)
            SettingToggleRow(
                title = "Skaņas signāli",
                subtitle = "Iebūvētais brīdinājuma signāls vai izvēlēts MP3",
                checked = settings.soundAlertsEnabled,
                onCheckedChange = onSetSoundAlerts,
                testTag = "switch_sound_alerts"
            )
            HorizontalDivider(color = tachoColors.cardBorder)

            Column(
                modifier = Modifier.padding(top = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Pielāgota signāla skaņa: ${settings.customAlertSoundName ?: "Noklusējuma signāls"}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { customAudioLauncher.launch(arrayOf("audio/*")) },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("btn_pick_custom_mp3")
                    ) {
                        Icon(Icons.Filled.AudioFile, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Izvēlēties MP3")
                    }
                    Button(
                        onClick = onTestAlert,
                        colors = ButtonDefaults.buttonColors(containerColor = tachoColors.work),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("btn_test_alert")
                    ) {
                        Icon(Icons.Filled.VolumeUp, contentDescription = null, tint = Color.Black, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Pārbaudīt", color = Color.Black)
                    }
                }
                if (settings.customAlertSoundUri != null) {
                    TextButton(onClick = { onCustomSoundSelected(null) }) {
                        Text("Atiestatīt uz noklusējuma signālu")
                    }
                }
            }
        }

        // Offline Database Backup & Restore (SAF JSON / CSV)
        SettingsSectionCard(title = "Datubāzes Eksports / Imports (SAF)") {
            Text(
                text = "Pilna bezsaistes SQLite rezerves kopija JSON vai CSV formātā. Saglabājiet failu tālrunī vai kopīgojiet caur Bluetooth / Nearby Share.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = { exportJsonLauncher.launch("tahoborts_backup_$stamp.json") },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("btn_export_json")
                ) {
                    Icon(Icons.Filled.Upload, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Eksportēt JSON")
                }
                OutlinedButton(
                    onClick = { importJsonLauncher.launch(arrayOf("application/json", "*/*")) },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("btn_import_json")
                ) {
                    Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Importēt JSON")
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = { exportCsvLauncher.launch("tahoborts_export_$stamp.csv") },
                    colors = ButtonDefaults.buttonColors(containerColor = tachoColors.available),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("btn_export_csv")
                ) {
                    Icon(Icons.Filled.Upload, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Eksportēt CSV", color = Color.White)
                }
                OutlinedButton(
                    onClick = { importCsvLauncher.launch(arrayOf("text/csv", "text/comma-separated-values", "*/*")) },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("btn_import_csv")
                ) {
                    Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Importēt CSV")
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Datubāzē: ${uiState.events.size} notikumi • ${uiState.shifts.size} maiņas • ${uiState.gpsPoints.size} GPS punkti",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Spacer(modifier = Modifier.height(16.dp))
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    content: @Composable () -> Unit
) {
    val tachoColors = LocalTachoColors.current
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, tachoColors.cardBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(modifier = Modifier.height(8.dp))
            content()
        }
    }
}

@Composable
private fun SettingToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag)
        )
    }
}
