package com.example.service

import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import androidx.core.app.ServiceCompat
import com.example.ai.AnswerEngine
import com.example.ai.OfflineKnowledgeBase
import com.example.audio.LiveVoiceCaptureManager
import com.example.audio.VoiceCaptureListener
import com.example.data.local.OfflineResponseCache
import com.example.util.AppPreferencesManager
import com.example.util.BatteryMonitor
import com.example.util.NotificationHelper
import com.example.util.VoiceCommandProcessor
import com.example.util.VoiceTargetSection
import com.example.util.TtsManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.util.Locale

class DoubtSenseListeningService : Service(), RecognitionListener {

    private var speechRecognizer: SpeechRecognizer? = null
    private var fallbackCaptureManager: LiveVoiceCaptureManager? = null
    private var isPaused = false
    private var isServiceRunning = false
    private var isWakeStandbyOnly = false
    private var activeTargetSection: VoiceTargetSection = VoiceTargetSection.LIVE_SENSE
    private var cpuWakeLock: PowerManager.WakeLock? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private var pendingRestartRunnable: Runnable? = null
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val answerEngine = AnswerEngine()

    private fun cancelPendingRestart() {
        pendingRestartRunnable?.let { mainHandler.removeCallbacks(it) }
        pendingRestartRunnable = null
    }

    override fun onCreate() {
        super.onCreate()
        AppPreferencesManager.ensureInitialized(this)
        NotificationHelper.createNotificationChannels(this)
        TtsManager.init(this)
        initializeRecognizer()
    }

    private fun initializeRecognizer() {
        if (SpeechRecognizer.isRecognitionAvailable(this)) {
            speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this).apply {
                setRecognitionListener(this@DoubtSenseListeningService)
            }
        } else {
            Log.w(TAG, "Android SpeechRecognizer unavailable; using AudioRecord + Gemini speech-to-text fallback")
        }
    }

    private fun activeWakeNicknameOrNull(): String? {
        return if (AppPreferencesManager.wakeWordEnabled.value) {
            AppPreferencesManager.wakeNickname.value
        } else {
            null
        }
    }

    private fun acquireMicCpuWakeLock() {
        val policy = ListeningStateManager.refreshWakePowerPolicy(this)
        if (!AppPreferencesManager.lockScreenAccessEnabled.value || !policy.holdContinuousWakeLock) {
            releaseMicCpuWakeLock()
            return
        }
        runCatching {
            if (cpuWakeLock == null) {
                val pm = getSystemService(POWER_SERVICE) as? PowerManager
                cpuWakeLock = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "DoubtSense:ListeningWakeLock")?.apply {
                    setReferenceCounted(false)
                }
            }
            if (cpuWakeLock?.isHeld == false) {
                cpuWakeLock?.acquire(30 * 60 * 1000L)
            }
        }
    }

    private fun releaseMicCpuWakeLock() {
        runCatching {
            if (cpuWakeLock?.isHeld == true) {
                cpuWakeLock?.release()
            }
        }
    }

    private fun startMicForeground(targetSection: VoiceTargetSection, standbyOnly: Boolean) {
        val policy = ListeningStateManager.refreshWakePowerPolicy(this)
        val notification = NotificationHelper.buildListeningNotification(
            context = this,
            isPaused = false,
            wakeNickname = activeWakeNicknameOrNull(),
            isWakeStandbyOnly = standbyOnly,
            targetSection = targetSection,
            isPowerSaverIdleThrottled = policy.isPowerSaverThrottled
        )
        val fgType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
        } else {
            0
        }
        ServiceCompat.startForeground(
            this,
            NotificationHelper.NOTIFICATION_LISTENING_ID,
            notification,
            fgType
        )
    }

    private fun refreshListeningNotification(paused: Boolean = isPaused) {
        val policy = ListeningStateManager.refreshWakePowerPolicy(this)
        val notification = NotificationHelper.buildListeningNotification(
            context = this,
            isPaused = paused,
            wakeNickname = activeWakeNicknameOrNull(),
            isWakeStandbyOnly = isWakeStandbyOnly,
            targetSection = activeTargetSection,
            isPowerSaverIdleThrottled = policy.isPowerSaverThrottled
        )
        val manager = getSystemService(NOTIFICATION_SERVICE) as android.app.NotificationManager
        manager.notify(NotificationHelper.NOTIFICATION_LISTENING_ID, notification)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action ?: ACTION_START
        cancelPendingRestart()

        when (action) {
            ACTION_START -> {
                isServiceRunning = true
                isPaused = false
                isWakeStandbyOnly = false
                activeTargetSection = VoiceTargetSection.LIVE_SENSE
                acquireMicCpuWakeLock()
                startMicForeground(activeTargetSection, standbyOnly = false)
                ListeningStateManager.updateListeningState(ListeningState.LISTENING)
                startListeningInternal()
            }
            ACTION_START_ANSWER_LISTENING -> {
                isServiceRunning = true
                isPaused = false
                isWakeStandbyOnly = false
                activeTargetSection = VoiceTargetSection.ANSWERS
                acquireMicCpuWakeLock()
                startMicForeground(activeTargetSection, standbyOnly = false)
                ListeningStateManager.onAnswerListeningServiceStarted()
                startListeningInternal()
            }
            ACTION_START_WAKE_STANDBY -> {
                isServiceRunning = true
                isPaused = false
                isWakeStandbyOnly = true
                activeTargetSection = AppPreferencesManager.preferredVoiceSection.value
                acquireMicCpuWakeLock()
                startMicForeground(activeTargetSection, standbyOnly = true)
                startListeningInternal()
            }
            ACTION_STOP_WAKE_STANDBY -> {
                if (isWakeStandbyOnly) {
                    stopSelf()
                }
            }
            ACTION_STOP_ANSWER_LISTENING -> {
                if (!isWakeStandbyOnly && activeTargetSection == VoiceTargetSection.ANSWERS) {
                    stopSelf()
                }
            }
            NotificationHelper.ACTION_PAUSE -> {
                isPaused = true
                releaseMicCpuWakeLock()
                stopListeningInternal()
                val notification = NotificationHelper.buildListeningNotification(
                    context = this,
                    isPaused = true,
                    wakeNickname = activeWakeNicknameOrNull(),
                    isWakeStandbyOnly = isWakeStandbyOnly,
                    targetSection = activeTargetSection
                )
                val manager = getSystemService(NOTIFICATION_SERVICE) as android.app.NotificationManager
                manager.notify(NotificationHelper.NOTIFICATION_LISTENING_ID, notification)
                if (isWakeStandbyOnly || activeTargetSection == VoiceTargetSection.ANSWERS) {
                    ListeningStateManager.onWakePausedByService(applicationContext)
                } else {
                    ListeningStateManager.updateListeningState(ListeningState.PAUSED)
                }
            }
            NotificationHelper.ACTION_RESUME -> {
                isPaused = false
                acquireMicCpuWakeLock()
                val notification = NotificationHelper.buildListeningNotification(
                    context = this,
                    isPaused = false,
                    wakeNickname = activeWakeNicknameOrNull(),
                    isWakeStandbyOnly = isWakeStandbyOnly,
                    targetSection = activeTargetSection
                )
                val manager = getSystemService(NOTIFICATION_SERVICE) as android.app.NotificationManager
                manager.notify(NotificationHelper.NOTIFICATION_LISTENING_ID, notification)
                if (isWakeStandbyOnly) {
                    ListeningStateManager.onWakeResumedByService(applicationContext)
                } else if (activeTargetSection == VoiceTargetSection.ANSWERS) {
                    ListeningStateManager.onWakeResumedByService(applicationContext, VoiceTargetSection.ANSWERS)
                } else {
                    ListeningStateManager.updateListeningState(ListeningState.LISTENING)
                }
                startListeningInternal()
            }
            ACTION_PAUSE_SILENT -> {
                isPaused = true
                releaseMicCpuWakeLock()
                stopListeningInternal()
            }
            ACTION_RESUME_SILENT -> {
                if (isServiceRunning) {
                    isPaused = false
                    acquireMicCpuWakeLock()
                    startListeningInternal()
                }
            }
            NotificationHelper.ACTION_STOP -> {
                stopSelf()
            }
        }

        return START_STICKY
    }

    private fun startListeningInternal() {
        if (isPaused || !isServiceRunning) return
        if (BatteryMonitor.shouldPauseBackgroundListening(this)) {
            isPaused = true
            releaseMicCpuWakeLock()
            ListeningStateManager.updateListeningState(ListeningState.PAUSED)
            ListeningStateManager.setStatusMessage("Background listening paused (Battery Saver)")
            return
        }
        val policy = ListeningStateManager.refreshWakePowerPolicy(this)
        if (!policy.holdContinuousWakeLock) {
            releaseMicCpuWakeLock()
        } else {
            acquireMicCpuWakeLock()
        }

        mainHandler.post {
            try {
                if (SpeechRecognizer.isRecognitionAvailable(this)) {
                    if (speechRecognizer == null) {
                        initializeRecognizer()
                    }
                    val sttTag = AppPreferencesManager.sttLanguageTag.value.ifBlank { Locale.getDefault().toLanguageTag() }
                    val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE, sttTag)
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, sttTag)
                        putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, policy.scanPartialResults || !isWakeStandbyOnly)
                        putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, if (policy.isPowerSaverThrottled) 2 else 3)
                        putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, policy.minSilenceCompleteMs)
                        putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, policy.minSilenceCompleteMs)
                        putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, policy.minInputLengthMs)
                    }
                    speechRecognizer?.startListening(intent)
                } else {
                    startAudioRecordFallbackCapture()
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error starting speech listener, switching to direct AudioRecord fallback", e)
                startAudioRecordFallbackCapture()
            }
        }
    }

    private fun startAudioRecordFallbackCapture() {
        if (isPaused || !isServiceRunning) return
        if (fallbackCaptureManager == null) {
            fallbackCaptureManager = LiveVoiceCaptureManager(
                this,
                object : VoiceCaptureListener {
                    override fun onCaptureStarted(modeLabel: String) {
                        if (!isWakeStandbyOnly) {
                            ListeningStateManager.setStatusMessage("Live mic active ($modeLabel)")
                        }
                    }

                    override fun onAudioLevelChanged(level: Float) {
                        if (!isPaused && isServiceRunning) {
                            if (activeTargetSection == VoiceTargetSection.ANSWERS && !isWakeStandbyOnly) {
                                ListeningStateManager.updateAnswerAudioRms(level * 10f)
                            } else {
                                ListeningStateManager.updateAudioRms(level * 10f)
                            }
                        }
                    }

                    override fun onPartialTranscript(text: String) {
                        if (!isPaused) {
                            val woke = ListeningStateManager.checkAndHandleWakeUtterance(text, applicationContext, isPartial = true)
                            if (!woke && !isWakeStandbyOnly) {
                                if (activeTargetSection == VoiceTargetSection.ANSWERS) {
                                    ListeningStateManager.updateAnswerLiveTranscript(text)
                                } else {
                                    ListeningStateManager.updateLiveTranscript(text)
                                }
                            }
                        }
                    }

                    override fun onElapsedSecondsChanged(seconds: Int) {}

                    override fun onFinalTranscriptReady(transcript: String) {
                        if (transcript.isNotBlank()) {
                            val woke = ListeningStateManager.checkAndHandleWakeUtterance(transcript, applicationContext, isPartial = false)
                            if (!woke && !isWakeStandbyOnly) {
                                if (activeTargetSection == VoiceTargetSection.ANSWERS) {
                                    ListeningStateManager.onAnswerSectionUtteranceFinalized(transcript, applicationContext)
                                } else {
                                    val hasDoubtSignal = OfflineKnowledgeBase.isLikelyDoubtOrQuestion(transcript)
                                    ListeningStateManager.onUtteranceFinalized(
                                        transcript,
                                        applicationContext,
                                        isExplicitQuery = hasDoubtSignal
                                    )
                                }
                            }
                        }
                        scheduleNextListenCycle()
                    }

                    override fun onWavAudioReady(wavBytes: ByteArray) {
                        serviceScope.launch {
                            try {
                                if (!isWakeStandbyOnly) {
                                    ListeningStateManager.setStatusMessage("Transcribing captured microphone audio...")
                                }
                                val transcript = answerEngine.transcribeAudio(wavBytes)
                                if (transcript.isNotBlank()) {
                                    mainHandler.post {
                                        val woke = ListeningStateManager.checkAndHandleWakeUtterance(
                                            transcript,
                                            applicationContext,
                                            isPartial = false
                                        )
                                        if (!woke && !isWakeStandbyOnly) {
                                            if (activeTargetSection == VoiceTargetSection.ANSWERS) {
                                                ListeningStateManager.onAnswerSectionUtteranceFinalized(transcript, applicationContext)
                                            } else {
                                                val hasDoubtSignal = OfflineKnowledgeBase.isLikelyDoubtOrQuestion(transcript)
                                                ListeningStateManager.onUtteranceFinalized(
                                                    transcript,
                                                    applicationContext,
                                                    isExplicitQuery = hasDoubtSignal
                                                )
                                            }
                                        }
                                    }
                                }
                            } catch (e: Exception) {
                                Log.w(TAG, "AudioRecord transcription failed: ${e.message}")
                            } finally {
                                scheduleNextListenCycle()
                            }
                        }
                    }

                    override fun onCaptureError(message: String) {
                        if (!isWakeStandbyOnly) {
                            ListeningStateManager.setStatusMessage(message)
                        }
                        scheduleNextListenCycle()
                    }
                }
            )
        }
        fallbackCaptureManager?.startCapture(preferDirectAudio = true)
    }

    private fun scheduleNextListenCycle() {
        cancelPendingRestart()
        val policy = ListeningStateManager.refreshWakePowerPolicy(this)
        val restartDelay = policy.restartCooldownMs
        if (isServiceRunning && !isPaused) {
            val runnable = Runnable {
                pendingRestartRunnable = null
                startListeningInternal()
            }
            pendingRestartRunnable = runnable
            mainHandler.postDelayed(runnable, restartDelay)
        }
    }

    private fun stopListeningInternal() {
        cancelPendingRestart()
        try {
            speechRecognizer?.stopListening()
            speechRecognizer?.cancel()
            fallbackCaptureManager?.cancelCapture()
        } catch (e: Exception) {
            Log.e(TAG, "Error stopping speech listener", e)
        }
    }

    // RecognitionListener callbacks
    override fun onReadyForSpeech(params: Bundle?) {
        if (!isPaused && isServiceRunning && !isWakeStandbyOnly && activeTargetSection == VoiceTargetSection.LIVE_SENSE) {
            ListeningStateManager.updateListeningState(ListeningState.LISTENING)
        }
    }

    override fun onBeginningOfSpeech() {}

    override fun onRmsChanged(rmsdB: Float) {
        if (!isPaused && isServiceRunning && !isWakeStandbyOnly) {
            if (activeTargetSection == VoiceTargetSection.ANSWERS) {
                ListeningStateManager.updateAnswerAudioRms(rmsdB)
            } else {
                ListeningStateManager.updateAudioRms(rmsdB)
            }
        }
    }

    override fun onBufferReceived(buffer: ByteArray?) {}

    override fun onEndOfSpeech() {
        if (activeTargetSection == VoiceTargetSection.ANSWERS) {
            ListeningStateManager.updateAnswerAudioRms(0f)
        } else {
            ListeningStateManager.updateAudioRms(0f)
        }
    }

    override fun onError(error: Int) {
        ListeningStateManager.updateAudioRms(0f)
        when (error) {
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                ListeningStateManager.setStatusMessage("Microphone permission required for real-time speech transcription.")
                stopSelf()
                return
            }
            SpeechRecognizer.ERROR_AUDIO,
            SpeechRecognizer.ERROR_CLIENT,
            SpeechRecognizer.ERROR_SERVER,
            SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> {
                stopListeningInternal()
                if (isWakeStandbyOnly || OfflineResponseCache.isOfflineActive(this)) {
                    runCatching { speechRecognizer?.destroy() }
                    speechRecognizer = null
                    scheduleNextListenCycle()
                } else {
                    ListeningStateManager.setStatusMessage("Switching to direct AudioRecord capture...")
                    if (isServiceRunning && !isPaused) {
                        val fallbackRunnable = Runnable {
                            pendingRestartRunnable = null
                            if (isServiceRunning && !isPaused) {
                                startAudioRecordFallbackCapture()
                            }
                        }
                        pendingRestartRunnable = fallbackRunnable
                        mainHandler.postDelayed(fallbackRunnable, 300L)
                    }
                }
                return
            }
            SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> {
                if (!isWakeStandbyOnly) {
                    ListeningStateManager.setStatusMessage("Speech recognizer busy; reinitializing...")
                }
                stopListeningInternal()
                runCatching { speechRecognizer?.destroy() }
                speechRecognizer = null
            }
            SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> {
                if (!isWakeStandbyOnly) {
                    ListeningStateManager.setStatusMessage("Speech recognition offline/network delay; retrying...")
                }
            }
        }
        scheduleNextListenCycle()
    }

    override fun onResults(results: Bundle?) {
        val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
        val text = matches.firstOrNull()?.trim()
        if (matches.isNotEmpty()) {
            if (matches.any { it.isNotBlank() }) {
                ListeningStateManager.recordSpeechActivity(applicationContext)
            }
            val wokeByNickname = ListeningStateManager.checkAndHandleWakeUtteranceCandidates(
                candidates = matches,
                context = applicationContext,
                isPartial = false
            )
            if (!wokeByNickname && !isWakeStandbyOnly && !text.isNullOrBlank()) {
                if (activeTargetSection == VoiceTargetSection.ANSWERS) {
                    ListeningStateManager.updateAnswerLiveTranscript("")
                    ListeningStateManager.onAnswerSectionUtteranceFinalized(text, applicationContext)
                } else {
                    val directive = VoiceCommandProcessor.parseSectionQueryDirective(text)
                    if (directive != null && directive.section == VoiceTargetSection.ANSWERS) {
                        ListeningStateManager.switchActiveVoiceSection(
                            applicationContext,
                            VoiceTargetSection.ANSWERS,
                            startMicNow = true
                        )
                        ListeningStateManager.onAnswerSectionUtteranceFinalized(directive.query, applicationContext)
                    } else {
                        val cmd = VoiceCommandProcessor.parseCommand(text)
                        if (cmd != null) {
                            ListeningStateManager.executeVoiceCommand(cmd, applicationContext)
                        } else {
                            val hasDoubtSignal = OfflineKnowledgeBase.isLikelyDoubtOrQuestion(text)
                            ListeningStateManager.onUtteranceFinalized(
                                utterance = text,
                                context = applicationContext,
                                isExplicitQuery = hasDoubtSignal
                            )
                        }
                    }
                }
            }
        }

        refreshListeningNotification(paused = isPaused)
        scheduleNextListenCycle()
    }

    override fun onPartialResults(partialResults: Bundle?) {
        val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
        val partialText = matches.firstOrNull()
        if (matches.isNotEmpty() && !isPaused) {
            if (matches.any { it.isNotBlank() }) {
                ListeningStateManager.recordSpeechActivity(applicationContext)
            }
            val policy = ListeningStateManager.refreshWakePowerPolicy(this)
            val woke = if (policy.scanPartialResults) {
                ListeningStateManager.checkAndHandleWakeUtteranceCandidates(
                    candidates = matches,
                    context = applicationContext,
                    isPartial = true
                )
            } else {
                false
            }
            if (!woke && !isWakeStandbyOnly && !partialText.isNullOrBlank()) {
                if (activeTargetSection == VoiceTargetSection.ANSWERS) {
                    ListeningStateManager.updateAnswerLiveTranscript(partialText)
                } else {
                    ListeningStateManager.updateLiveTranscript(partialText)
                }
            }
        }
    }

    override fun onEvent(eventType: Int, params: Bundle?) {}

    override fun onDestroy() {
        isServiceRunning = false
        isPaused = false
        isWakeStandbyOnly = false
        cancelPendingRestart()
        releaseMicCpuWakeLock()
        stopListeningInternal()
        speechRecognizer?.destroy()
        speechRecognizer = null
        fallbackCaptureManager?.release()
        fallbackCaptureManager = null
        serviceScope.cancel()
        ListeningStateManager.onListeningServiceDestroyed(applicationContext)
        ListeningStateManager.updateListeningState(ListeningState.IDLE)
        ListeningStateManager.updateAudioRms(0f)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_START = "com.example.doubtsense.ACTION_START"
        const val ACTION_START_ANSWER_LISTENING = "com.example.doubtsense.ACTION_START_ANSWER_LISTENING"
        const val ACTION_STOP_ANSWER_LISTENING = "com.example.doubtsense.ACTION_STOP_ANSWER_LISTENING"
        const val ACTION_START_WAKE_STANDBY = "com.example.doubtsense.ACTION_START_WAKE_STANDBY"
        const val ACTION_STOP_WAKE_STANDBY = "com.example.doubtsense.ACTION_STOP_WAKE_STANDBY"
        const val ACTION_PAUSE_SILENT = "com.example.doubtsense.ACTION_PAUSE_SILENT"
        const val ACTION_RESUME_SILENT = "com.example.doubtsense.ACTION_RESUME_SILENT"
        private const val TAG = "DoubtSenseService"
    }
}
