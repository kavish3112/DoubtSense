package com.example.util

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Provides gentle haptic vibration alerts when a doubt is identified or resolved,
 * honoring [AppPreferencesManager.vibrationFeedback].
 */
object VibrationHelper {

    private val _lastVibrationTimestamp = MutableStateFlow(0L)
    val lastVibrationTimestamp: StateFlow<Long> = _lastVibrationTimestamp.asStateFlow()

    @Suppress("DEPRECATION")
    fun vibrateDoubtDetected(context: Context): Boolean {
        if (!AppPreferencesManager.vibrationFeedback.value) return false
        val now = System.currentTimeMillis()
        _lastVibrationTimestamp.value = now
        return runCatching {
            val appCtx = context.applicationContext
            val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = appCtx.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                vm?.defaultVibrator
            } else {
                appCtx.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            if (vibrator?.hasVibrator() == true) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    val effect = VibrationEffect.createWaveform(
                        longArrayOf(0L, 45L, 55L, 65L),
                        intArrayOf(0, 120, 0, 180),
                        -1
                    )
                    vibrator.vibrate(effect)
                } else {
                    vibrator.vibrate(longArrayOf(0L, 45L, 55L, 65L), -1)
                }
                true
            } else {
                false
            }
        }.getOrDefault(false)
    }

    fun resetForTesting() {
        _lastVibrationTimestamp.value = 0L
    }
}
