package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.AppSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.tachoDataStore: DataStore<Preferences> by preferencesDataStore(name = "tahoborts_settings")

class SettingsDataStore(private val context: Context) {

    private object Keys {
        val OLED_NIGHT_MODE = booleanPreferencesKey("oled_night_mode")
        val AUTO_TACHO_ENABLED = booleanPreferencesKey("auto_tacho_enabled")
        val TUNNEL_GUARD_ENABLED = booleanPreferencesKey("tunnel_guard_enabled")
        val KEEP_SCREEN_ON = booleanPreferencesKey("keep_screen_on")
        val ALERT_30M_ENABLED = booleanPreferencesKey("alert_30m_enabled")
        val ALERT_15M_ENABLED = booleanPreferencesKey("alert_15m_enabled")
        val VOICE_ALERTS_ENABLED = booleanPreferencesKey("voice_alerts_enabled")
        val SOUND_ALERTS_ENABLED = booleanPreferencesKey("sound_alerts_enabled")
        val CUSTOM_ALERT_URI = stringPreferencesKey("custom_alert_uri")
        val CUSTOM_ALERT_NAME = stringPreferencesKey("custom_alert_name")
        val DEFAULT_COUNTRY_CODE = stringPreferencesKey("default_country_code")
    }

    val settingsFlow: Flow<AppSettings> = context.tachoDataStore.data.map { prefs ->
        AppSettings(
            oledNightMode = prefs[Keys.OLED_NIGHT_MODE] ?: false,
            autoTachoEnabled = prefs[Keys.AUTO_TACHO_ENABLED] ?: true,
            tunnelGuardEnabled = prefs[Keys.TUNNEL_GUARD_ENABLED] ?: true,
            keepScreenOnDuringShift = prefs[Keys.KEEP_SCREEN_ON] ?: true,
            alert30MinEnabled = prefs[Keys.ALERT_30M_ENABLED] ?: true,
            alert15MinEnabled = prefs[Keys.ALERT_15M_ENABLED] ?: true,
            voiceAlertsEnabled = prefs[Keys.VOICE_ALERTS_ENABLED] ?: true,
            soundAlertsEnabled = prefs[Keys.SOUND_ALERTS_ENABLED] ?: true,
            customAlertSoundUri = prefs[Keys.CUSTOM_ALERT_URI],
            customAlertSoundName = prefs[Keys.CUSTOM_ALERT_NAME],
            defaultCountryCode = prefs[Keys.DEFAULT_COUNTRY_CODE] ?: "LV"
        )
    }

    suspend fun setOledNightMode(enabled: Boolean) {
        context.tachoDataStore.edit { it[Keys.OLED_NIGHT_MODE] = enabled }
    }

    suspend fun setAutoTachoEnabled(enabled: Boolean) {
        context.tachoDataStore.edit { it[Keys.AUTO_TACHO_ENABLED] = enabled }
    }

    suspend fun setTunnelGuardEnabled(enabled: Boolean) {
        context.tachoDataStore.edit { it[Keys.TUNNEL_GUARD_ENABLED] = enabled }
    }

    suspend fun setKeepScreenOn(enabled: Boolean) {
        context.tachoDataStore.edit { it[Keys.KEEP_SCREEN_ON] = enabled }
    }

    suspend fun setAlert30MinEnabled(enabled: Boolean) {
        context.tachoDataStore.edit { it[Keys.ALERT_30M_ENABLED] = enabled }
    }

    suspend fun setAlert15MinEnabled(enabled: Boolean) {
        context.tachoDataStore.edit { it[Keys.ALERT_15M_ENABLED] = enabled }
    }

    suspend fun setVoiceAlertsEnabled(enabled: Boolean) {
        context.tachoDataStore.edit { it[Keys.VOICE_ALERTS_ENABLED] = enabled }
    }

    suspend fun setSoundAlertsEnabled(enabled: Boolean) {
        context.tachoDataStore.edit { it[Keys.SOUND_ALERTS_ENABLED] = enabled }
    }

    suspend fun setCustomAlertSound(uri: String?, name: String?) {
        context.tachoDataStore.edit { prefs ->
            if (uri == null) {
                prefs.remove(Keys.CUSTOM_ALERT_URI)
                prefs.remove(Keys.CUSTOM_ALERT_NAME)
            } else {
                prefs[Keys.CUSTOM_ALERT_URI] = uri
                prefs[Keys.CUSTOM_ALERT_NAME] = name ?: "Pielāgota skaņa"
            }
        }
    }

    suspend fun setDefaultCountryCode(code: String) {
        context.tachoDataStore.edit { it[Keys.DEFAULT_COUNTRY_CODE] = code }
    }
}
