package com.example.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import android.util.Log
import com.example.service.ListeningStateManager
import com.example.util.AppPreferencesManager
import com.example.util.NotificationHelper
import com.example.util.TtsManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val TAG = "LockScreenDoubtAction"

/**
 * Handles notification actions sent while the phone is locked, specifically reading aloud
 * a sensed doubt's answer over TTS without requiring the user to unlock the device or open the app.
 */
class LockScreenDoubtActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != ACTION_READ_DOUBT_ALOUD) return

        val appCtx = context.applicationContext
        AppPreferencesManager.ensureInitialized(appCtx)
        ListeningStateManager.initRepository(appCtx)
        TtsManager.init(appCtx)

        val doubtId = intent.getLongExtra(NotificationHelper.EXTRA_DOUBT_ID, -1L)
        val topic = intent.getStringExtra(NotificationHelper.EXTRA_DOUBT_TOPIC).orEmpty()
        val answer = intent.getStringExtra(NotificationHelper.EXTRA_DOUBT_ANSWER).orEmpty()

        if (doubtId > 0L) {
            NotificationHelper.cancelDoubtNotification(appCtx, doubtId)
        }
        ListeningStateManager.pauseWakeServiceForMicHandoff(appCtx)

        val wakeLock = runCatching {
            val powerManager = appCtx.getSystemService(Context.POWER_SERVICE) as? PowerManager
            powerManager?.newWakeLock(
                PowerManager.PARTIAL_WAKE_LOCK,
                "DoubtSense:LockScreenReadAloud"
            )?.apply {
                setReferenceCounted(false)
                acquire(35_000L)
            }
        }.getOrNull()

        val pendingResult: PendingResult? = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                ListeningStateManager.readDoubtAloudFromNotification(
                    context = appCtx,
                    doubtId = doubtId,
                    fallbackTopic = topic,
                    fallbackAnswer = answer
                )
                // Keep receiver + partial wake lock alive briefly while TTS speaks (max 30s)
                var elapsed = 0L
                delay(400L)
                while ((TtsManager.isSpeaking.value || TtsManager.isPaused.value) && elapsed < 30_000L) {
                    delay(500L)
                    elapsed += 500L
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed reading locked-screen doubt answer aloud", e)
            } finally {
                ListeningStateManager.resumeWakeStandbyIfIdle(appCtx)
                runCatching {
                    if (wakeLock?.isHeld == true) {
                        wakeLock.release()
                    }
                }
                pendingResult?.finish()
            }
        }
    }

    companion object {
        const val ACTION_READ_DOUBT_ALOUD = "com.example.doubtsense.ACTION_READ_DOUBT_ALOUD"
    }
}
