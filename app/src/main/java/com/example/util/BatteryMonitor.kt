package com.example.util

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import com.example.service.ListeningStateManager

data class DeviceBatteryStatus(
    val levelPercent: Int,
    val isPowerSaveMode: Boolean,
    val isLowBattery: Boolean
)

data class DeviceIdleState(
    val isScreenOff: Boolean = false,
    val isKeyguardLocked: Boolean = false,
    val isOsDeviceIdle: Boolean = false,
    val isSpeechIdle: Boolean = false
) {
    val isIdle: Boolean
        get() = isScreenOff || isKeyguardLocked || isOsDeviceIdle || isSpeechIdle

    val reasonLabel: String
        get() = when {
            isOsDeviceIdle -> "Device Doze Idle"
            isScreenOff -> "Screen Off"
            isKeyguardLocked -> "Lock Screen Idle"
            isSpeechIdle -> "Inactivity Timeout"
            else -> "Active"
        }
}

data class IdleWakePolicy(
    val powerSaverEnabled: Boolean = false,
    val isDeviceIdle: Boolean = false,
    val idleReason: String = "Active",
    val configuredSensitivity: WakeSensitivityLevel = WakeSensitivityLevel.BALANCED,
    val effectiveSensitivity: WakeSensitivityLevel = WakeSensitivityLevel.BALANCED,
    val isPowerSaverThrottled: Boolean = false,
    val scanPartialResults: Boolean = true,
    val restartCooldownMs: Long = 450L,
    val minSilenceCompleteMs: Long = 800L,
    val minInputLengthMs: Long = 450L,
    val holdContinuousWakeLock: Boolean = true
)

/**
 * Reads device battery percentage, OS power-save status, and device idle state (screen off,
 * keyguard locked, Doze mode, or speech inactivity) to power DoubtSense Power Saver mode.
 */
object BatteryMonitor {
    const val LOW_BATTERY_THRESHOLD_PERCENT = 20
    const val IDLE_SPEECH_TIMEOUT_MS = 120_000L

    fun getBatteryStatus(context: Context): DeviceBatteryStatus {
        val appCtx = context.applicationContext
        val powerManager = appCtx.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val isOsPowerSave = runCatching { powerManager?.isPowerSaveMode ?: false }.getOrDefault(false)

        val batteryLevel = readBatteryPercent(appCtx)
        val low = batteryLevel <= LOW_BATTERY_THRESHOLD_PERCENT || isOsPowerSave
        return DeviceBatteryStatus(
            levelPercent = batteryLevel,
            isPowerSaveMode = isOsPowerSave,
            isLowBattery = low
        )
    }

    fun getDeviceIdleState(
        context: Context,
        lastSpeechActivityMillis: Long = 0L,
        nowMillis: Long = System.currentTimeMillis()
    ): DeviceIdleState {
        val appCtx = context.applicationContext
        val powerManager = appCtx.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val keyguardManager = appCtx.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager

        val screenOff = runCatching { powerManager?.isInteractive == false }.getOrDefault(false)
        val keyguardLocked = runCatching { keyguardManager?.isKeyguardLocked == true }.getOrDefault(false)
        val osDeviceIdle = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            runCatching { powerManager?.isDeviceIdleMode == true }.getOrDefault(false)
        } else {
            false
        }
        val speechIdle = lastSpeechActivityMillis > 0L &&
            (nowMillis - lastSpeechActivityMillis) >= IDLE_SPEECH_TIMEOUT_MS

        return DeviceIdleState(
            isScreenOff = screenOff,
            isKeyguardLocked = keyguardLocked,
            isOsDeviceIdle = osDeviceIdle,
            isSpeechIdle = speechIdle
        )
    }

    /**
     * Pure deterministic policy calculation for wake-word sensitivity and listener duty cycling.
     */
    fun computeIdleWakePolicy(
        powerSaverEnabled: Boolean,
        batterySaverMode: Boolean,
        lowPowerMode: Boolean,
        configuredSensitivity: WakeSensitivityLevel,
        idleState: DeviceIdleState,
        batteryStatus: DeviceBatteryStatus,
        speechDetectionSensitivity: Float = AppPreferencesManager.DEFAULT_SPEECH_SENSITIVITY
    ): IdleWakePolicy {
        val saverEngaged = powerSaverEnabled || batterySaverMode || batteryStatus.isPowerSaveMode
        val shouldThrottleIdle = saverEngaged && idleState.isIdle

        val effectiveSensitivity = when {
            shouldThrottleIdle -> WakeSensitivityLevel.LOW_POWER
            batteryStatus.isPowerSaveMode && powerSaverEnabled -> WakeSensitivityLevel.LOW_POWER
            (powerSaverEnabled || lowPowerMode) && configuredSensitivity == WakeSensitivityLevel.HIGH ->
                WakeSensitivityLevel.BALANCED
            else -> configuredSensitivity
        }

        val scanPartialResults = effectiveSensitivity != WakeSensitivityLevel.LOW_POWER
        val restartCooldownMs = when {
            shouldThrottleIdle -> 2500L
            saverEngaged || lowPowerMode -> 1100L
            speechDetectionSensitivity >= 0.75f -> 320L
            else -> 400L
        }
        val minSilenceCompleteMs = when {
            shouldThrottleIdle -> 2200L
            saverEngaged || lowPowerMode -> 1400L
            speechDetectionSensitivity >= 0.75f -> 600L
            speechDetectionSensitivity <= 0.42f -> 1050L
            else -> 800L
        }
        val minInputLengthMs = when {
            shouldThrottleIdle -> 900L
            speechDetectionSensitivity >= 0.75f -> 350L
            speechDetectionSensitivity <= 0.42f -> 600L
            else -> 450L
        }
        val holdContinuousWakeLock = !shouldThrottleIdle && !batteryStatus.isPowerSaveMode

        return IdleWakePolicy(
            powerSaverEnabled = powerSaverEnabled,
            isDeviceIdle = idleState.isIdle,
            idleReason = idleState.reasonLabel,
            configuredSensitivity = configuredSensitivity,
            effectiveSensitivity = effectiveSensitivity,
            isPowerSaverThrottled = shouldThrottleIdle ||
                (powerSaverEnabled && effectiveSensitivity != configuredSensitivity),
            scanPartialResults = scanPartialResults,
            restartCooldownMs = restartCooldownMs,
            minSilenceCompleteMs = minSilenceCompleteMs,
            minInputLengthMs = minInputLengthMs,
            holdContinuousWakeLock = holdContinuousWakeLock
        )
    }

    fun resolveIdleWakePolicy(
        context: Context,
        lastSpeechActivityMillis: Long = 0L,
        nowMillis: Long = System.currentTimeMillis()
    ): IdleWakePolicy {
        val batteryStatus = getBatteryStatus(context)
        val idleState = getDeviceIdleState(context, lastSpeechActivityMillis, nowMillis)
        return computeIdleWakePolicy(
            powerSaverEnabled = AppPreferencesManager.powerSaverMode.value,
            batterySaverMode = AppPreferencesManager.batterySaverMode.value,
            lowPowerMode = ListeningStateManager.lowPowerMode.value,
            configuredSensitivity = AppPreferencesManager.wakeSensitivity.value,
            idleState = idleState,
            batteryStatus = batteryStatus,
            speechDetectionSensitivity = AppPreferencesManager.speechDetectionSensitivity.value
        )
    }

    fun shouldPauseBackgroundListening(context: Context): Boolean {
        if (!AppPreferencesManager.batterySaverMode.value) return false
        return getBatteryStatus(context).isLowBattery
    }

    private fun readBatteryPercent(context: Context): Int {
        val intentPct = try {
            val batteryIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
            if (level >= 0 && scale > 0) (level * 100) / scale else -1
        } catch (_: Exception) {
            -1
        }
        if (intentPct in 0..100) return intentPct

        val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        val cap = runCatching { bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1 }.getOrDefault(-1)
        return if (cap in 0..100) cap else 100
    }
}

