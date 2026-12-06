package com.example.alerts

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.ToneGenerator
import android.net.Uri
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.speech.tts.TextToSpeech
import android.util.Log
import com.example.engine.TachoRulesEngine
import com.example.model.ActivityType
import com.example.model.AppSettings
import com.example.model.TachoCalculationState
import java.util.Locale

class AlertManager(private val context: Context) {

    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var mediaPlayer: MediaPlayer? = null
    private val firedKeys = mutableSetOf<String>()

    init {
        try {
            tts = TextToSpeech(context.applicationContext) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    val lv = Locale("lv", "LV")
                    val res = tts?.setLanguage(lv)
                    ttsReady = res != TextToSpeech.LANG_MISSING_DATA &&
                        res != TextToSpeech.LANG_NOT_SUPPORTED
                    if (!ttsReady) {
                        // Fallback so TTS still speaks if lv-LV pack is unavailable on emulator
                        tts?.setLanguage(Locale.getDefault())
                        ttsReady = true
                    }
                    tts?.setSpeechRate(0.95f)
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "TTS initialization skipped: ${e.message}")
        }
    }

    /**
     * Evaluates active EU 561/2006 limits and triggers 30m / 15m voice + audio warnings once per cycle.
     */
    fun evaluateAndAlert(state: TachoCalculationState, settings: AppSettings) {
        // Clear cycle keys when driver resets continuous driving or starts a fresh rest
        if (state.breakProgress.continuousDrivingMs == 0L) {
            firedKeys.removeAll { it.startsWith("BREAK_") }
        }
        if (state.dailyDrivingMs == 0L) {
            firedKeys.removeAll { it.startsWith("DAILY_") || it.startsWith("WINDOW_") }
        }

        if (state.currentActivity != ActivityType.DRIVING) return

        val breakRem = state.breakProgress.remainingContinuousDrivingMs
        val dailyRem = state.effectiveDailyDrivingRemainingMs
        val windowRem = state.effectiveWindowRemainingMs

        checkThreshold(
            keyPrefix = "BREAK",
            remainingMs = breakRem,
            settings = settings,
            msg30 = "Uzmanību! Līdz četrarpus stundu pauzei atlikušas trīsdesmit minūtes.",
            msg15 = "Brīdinājums! Līdz obligātajai pauzei atlikušas piecpadsmit minūtes. Meklējiet stāvvietu."
        )

        checkThreshold(
            keyPrefix = "DAILY",
            remainingMs = dailyRem,
            settings = settings,
            msg30 = "Uzmanību! Līdz dienas braukšanas limita beigām atlikušas trīsdesmit minūtes.",
            msg15 = "Brīdinājums! Līdz dienas braukšanas limita beigām atlikušas piecpadsmit minūtes."
        )

        checkThreshold(
            keyPrefix = "WINDOW",
            remainingMs = windowRem,
            settings = settings,
            msg30 = "Uzmanību! Līdz diennakts darba loga beigām atlikušas trīsdesmit minūtes.",
            msg15 = "Brīdinājums! Līdz diennakts darba loga beigām atlikušas piecpadsmit minūtes."
        )
    }

    private fun checkThreshold(
        keyPrefix: String,
        remainingMs: Long,
        settings: AppSettings,
        msg30: String,
        msg15: String
    ) {
        val m30 = 30 * TachoRulesEngine.ONE_MINUTE_MS
        val m15 = 15 * TachoRulesEngine.ONE_MINUTE_MS

        if (settings.alert15MinEnabled && remainingMs in 1L..m15) {
            val key = "${keyPrefix}_15"
            if (firedKeys.add(key)) {
                triggerAlert(msg15, settings, urgent = true)
            }
        } else if (settings.alert30MinEnabled && remainingMs in (m15 + 1L)..m30) {
            val key = "${keyPrefix}_30"
            if (firedKeys.add(key)) {
                triggerAlert(msg30, settings, urgent = false)
            }
        }
    }

    fun triggerAlert(spokenMessageLv: String, settings: AppSettings, urgent: Boolean = false) {
        if (settings.soundAlertsEnabled) {
            playSound(settings.customAlertSoundUri, urgent)
        }
        if (settings.voiceAlertsEnabled) {
            speak(spokenMessageLv)
        }
        vibratePulse(urgent)
    }

    fun testAlert(settings: AppSettings) {
        triggerAlert(
            spokenMessageLv = "TahoBorts skaņas un balss brīdinājuma pārbaude. Līdz pauzei atlikušas piecpadsmit minūtes.",
            settings = settings,
            urgent = false
        )
    }

    fun speak(text: String) {
        if (!ttsReady) return
        try {
            tts?.speak(text, TextToSpeech.QUEUE_ADD, null, "tacho_${System.currentTimeMillis()}")
        } catch (e: Exception) {
            Log.w(TAG, "TTS speak failed: ${e.message}")
        }
    }

    private fun playSound(customUriString: String?, urgent: Boolean) {
        if (!customUriString.isNullOrBlank()) {
            try {
                releaseMediaPlayer()
                val uri = Uri.parse(customUriString)
                mediaPlayer = MediaPlayer().apply {
                    setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ALARM)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    setDataSource(context, uri)
                    setOnCompletionListener { releaseMediaPlayer() }
                    setOnErrorListener { _, _, _ ->
                        releaseMediaPlayer()
                        playFallbackTone(urgent)
                        true
                    }
                    prepare()
                    start()
                }
                return
            } catch (e: Exception) {
                Log.w(TAG, "Custom audio playback failed, falling back to ToneGenerator: ${e.message}")
            }
        }
        playFallbackTone(urgent)
    }

    private fun playFallbackTone(urgent: Boolean) {
        try {
            val toneGen = ToneGenerator(AudioManager.STREAM_ALARM, 90)
            val toneType = if (urgent) ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD else ToneGenerator.TONE_PROP_BEEP2
            toneGen.startTone(toneType, if (urgent) 700 else 450)
        } catch (e: Exception) {
            Log.w(TAG, "ToneGenerator failed: ${e.message}")
        }
    }

    private fun vibratePulse(urgent: Boolean) {
        try {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                vm?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            } ?: return

            if (!vibrator.hasVibrator()) return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val pattern = if (urgent) longArrayOf(0, 220, 120, 220) else longArrayOf(0, 180)
                vibrator.vibrate(VibrationEffect.createWaveform(pattern, -1))
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(if (urgent) 350L else 180L)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Vibration skipped: ${e.message}")
        }
    }

    private fun releaseMediaPlayer() {
        try {
            mediaPlayer?.stop()
        } catch (_: Exception) {
        }
        try {
            mediaPlayer?.release()
        } catch (_: Exception) {
        }
        mediaPlayer = null
    }

    fun release() {
        releaseMediaPlayer()
        try {
            tts?.stop()
            tts?.shutdown()
        } catch (_: Exception) {
        }
        tts = null
    }

    companion object {
        private const val TAG = "AlertManager"
    }
}
