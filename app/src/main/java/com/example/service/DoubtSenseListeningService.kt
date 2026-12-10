package com.example.service

import android.Manifest
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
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
import androidx.core.content.ContextCompat
import com.example.ai.AnswerEngine
import com.example.ai.OfflineKnowledgeBase
import com.example.audio.LiveVoiceCaptureManager
import com.example.audio.VoiceCaptureListener
import com.example.data.local.OfflineResponseCache
import com.example.util.ActiveListeningSessionMode
import com.example.util.AppPreferencesManager
import com.example.util.BatteryMonitor
import com.example.util.NotificationHelper
import com.example.util.VoiceCommandProcessor
import com.example.util.VoiceTargetSection
import com.example.util.WakeWordDetector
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
    private var awaitingWakeFollowUp = false
    private var wakeFollowUpRetryCount = 0
    private var consecutiveRecognizerErrors = 0
    private var preferAudioRecordFallbackForLockScreen = false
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
        ListeningStateManager.initRepository(this)
        NotificationHelper.createNotificationChannels(this)
        TtsManager.init(this)
        initializeRecognizer()
        ListeningStateManager.registerServiceMicHandoffHook {
            cancelPendingRestart()
            awaitingWakeFollowUp = false
            isPaused = true
            releaseMicCpuWakeLock()
            stopListeningInternal()
        }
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

    private fun hasRecordAudioPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun startMicForeground(targetSection: VoiceTargetSection, standbyOnly: Boolean): Boolean {
        if (!hasRecordAudioPermission()) {
            Log.w(TAG, "Cannot start microphone foreground service without RECORD_AUDIO permission")
            ListeningStateManager.setStatusMessage("Microphone permission is required to listen.")
            stopSelf()
            return false
        }
        val policy = ListeningStateManager.refreshWakePowerPolicy(this)
        val notification = NotificationHelper.buildListeningNotification(
            context = this,
            isPaused = false,
            wakeNickname = activeWakeNicknameOrNull(),
            isWakeStandbyOnly = standbyOnly,
            targetSection = targetSection,
            isPowerSaverIdleThrottled = policy.isPowerSaverThrottled
        )
        val fgType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
        } else {
            0
        }
        return try {
            ServiceCompat.startForeground(
                this,
                NotificationHelper.NOTIFICATION_LISTENING_ID,
                notification,
                fgType
            )
            true
        } catch (se: SecurityException) {
            Log.e(TAG, "Microphone foreground service blocked by OS security policy", se)
            ListeningStateManager.setStatusMessage("Microphone capture blocked while app is restricted in background.")
            stopSelf()
            false
        }
    }

    private fun refreshListeningNotification(
        paused: Boolean = isPaused,
        transcriptSnippet: String? = null
    ) {
        val policy = ListeningStateManager.refreshWakePowerPolicy(this)
        val notification = NotificationHelper.buildListeningNotification(
            context = this,
            isPaused = paused,
            transcriptSnippet = transcriptSnippet,
            wakeNickname = activeWakeNicknameOrNull(),
            isWakeStandbyOnly = isWakeStandbyOnly,
            targetSection = activeTargetSection,
            isPowerSaverIdleThrottled = policy.isPowerSaverThrottled,
            awaitingWakeFollowUp = awaitingWakeFollowUp
        )
        val manager = getSystemService(NOTIFICATION_SERVICE) as android.app.NotificationManager
        manager.notify(NotificationHelper.NOTIFICATION_LISTENING_ID, notification)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        AppPreferencesManager.ensureInitialized(this)
        ListeningStateManager.initRepository(this)
        cancelPendingRestart()

        val action = intent?.action
        if (action == null) {
            // Sticky restart after OS process kill when the app UI isn't open
            val savedMode = AppPreferencesManager.activeListeningSessionMode.value
            if (hasRecordAudioPermission()) {
                when {
                    savedMode == ActiveListeningSessionMode.LIVE_SENSE -> {
                        activeTargetSection = VoiceTargetSection.LIVE_SENSE
                        isWakeStandbyOnly = false
                        awaitingWakeFollowUp = false
                        wakeFollowUpRetryCount = 0
                        preferAudioRecordFallbackForLockScreen = false
                        if (!startMicForeground(activeTargetSection, standbyOnly = false)) {
                            return START_NOT_STICKY
                        }
                        isServiceRunning = true
                        isPaused = false
                        acquireMicCpuWakeLock()
                        ListeningStateManager.onLiveSenseStickyRestored(applicationContext)
                        startListeningInternal()
                        return START_STICKY
                    }
                    savedMode == ActiveListeningSessionMode.ANSWERS -> {
                        activeTargetSection = VoiceTargetSection.ANSWERS
                        isWakeStandbyOnly = false
                        awaitingWakeFollowUp = false
                        wakeFollowUpRetryCount = 0
                        preferAudioRecordFallbackForLockScreen = false
                        if (!startMicForeground(activeTargetSection, standbyOnly = false)) {
                            return START_NOT_STICKY
                        }
                        isServiceRunning = true
                        isPaused = false
                        acquireMicCpuWakeLock()
                        ListeningStateManager.onAnswerListeningServiceStarted()
                        startListeningInternal()
                        return START_STICKY
                    }
                    savedMode == ActiveListeningSessionMode.WAKE_STANDBY || AppPreferencesManager.wakeWordEnabled.value -> {
                        activeTargetSection = AppPreferencesManager.preferredVoiceSection.value
                        isWakeStandbyOnly = true
                        awaitingWakeFollowUp = false
                        wakeFollowUpRetryCount = 0
                        preferAudioRecordFallbackForLockScreen = false
                        if (!startMicForeground(activeTargetSection, standbyOnly = true)) {
                            return START_NOT_STICKY
                        }
                        isServiceRunning = true
                        isPaused = false
                        acquireMicCpuWakeLock()
                        ListeningStateManager.onWakeStandbyStickyRestored(applicationContext)
                        startListeningInternal()
                        return START_STICKY
                    }
                }
            }
            AppPreferencesManager.setActiveListeningSessionMode(this, ActiveListeningSessionMode.NONE)
            stopSelf()
            return START_NOT_STICKY
        }

        when (action) {
            ACTION_START -> {
                activeTargetSection = VoiceTargetSection.LIVE_SENSE
                isWakeStandbyOnly = false
                awaitingWakeFollowUp = false
                wakeFollowUpRetryCount = 0
                preferAudioRecordFallbackForLockScreen = false
                AppPreferencesManager.setActiveListeningSessionMode(this, ActiveListeningSessionMode.LIVE_SENSE)
                if (!startMicForeground(activeTargetSection, standbyOnly = false)) {
                    AppPreferencesManager.setActiveListeningSessionMode(this, ActiveListeningSessionMode.NONE)
                    return START_NOT_STICKY
                }
                isServiceRunning = true
                isPaused = false
                acquireMicCpuWakeLock()
                ListeningStateManager.updateListeningState(ListeningState.LISTENING)
                ListeningStateManager.setStatusMessage("Live Sense active — works even when minimized or locked.")
                refreshListeningNotification(paused = false)
                startListeningInternal()
            }
            ACTION_START_ANSWER_LISTENING -> {
                activeTargetSection = VoiceTargetSection.ANSWERS
                isWakeStandbyOnly = false
                awaitingWakeFollowUp = false
                wakeFollowUpRetryCount = 0
                preferAudioRecordFallbackForLockScreen = false
                AppPreferencesManager.setActiveListeningSessionMode(this, ActiveListeningSessionMode.ANSWERS)
                if (!startMicForeground(activeTargetSection, standbyOnly = false)) {
                    AppPreferencesManager.setActiveListeningSessionMode(this, ActiveListeningSessionMode.NONE)
                    return START_NOT_STICKY
                }
                isServiceRunning = true
                isPaused = false
                acquireMicCpuWakeLock()
                ListeningStateManager.onAnswerListeningServiceStarted()
                refreshListeningNotification(paused = false)
                startListeningInternal()
            }
            ACTION_START_WAKE_STANDBY -> {
                activeTargetSection = AppPreferencesManager.preferredVoiceSection.value
                isWakeStandbyOnly = true
                awaitingWakeFollowUp = false
                wakeFollowUpRetryCount = 0
                preferAudioRecordFallbackForLockScreen = false
                AppPreferencesManager.setActiveListeningSessionMode(this, ActiveListeningSessionMode.WAKE_STANDBY)
                if (!startMicForeground(activeTargetSection, standbyOnly = true)) {
                    AppPreferencesManager.setActiveListeningSessionMode(this, ActiveListeningSessionMode.NONE)
                    return START_NOT_STICKY
                }
                isServiceRunning = true
                isPaused = false
                acquireMicCpuWakeLock()
                ListeningStateManager.setWakeStandbyActiveFromService(true)
                refreshListeningNotification(paused = false)
                startListeningInternal()
            }
            ACTION_START_WAKE_FOLLOWUP -> {
                val sectionRaw = intent.getStringExtra(EXTRA_TARGET_SECTION)
                activeTargetSection = sectionRaw?.let {
                    runCatching { VoiceTargetSection.valueOf(it) }.getOrNull()
                } ?: AppPreferencesManager.preferredVoiceSection.value
                isWakeStandbyOnly = false
                awaitingWakeFollowUp = true
                wakeFollowUpRetryCount = 0
                if (!startMicForeground(activeTargetSection, standbyOnly = false)) {
                    return START_NOT_STICKY
                }
                isServiceRunning = true
                isPaused = false
                acquireMicCpuWakeLock()
                ListeningStateManager.setWakeStandbyActiveFromService(true)
                ListeningStateManager.setStatusMessage(
                    getString(com.example.R.string.wake_listening_followup_prompt)
                )
                refreshListeningNotification(paused = false)
                startListeningInternal()
            }
            ACTION_STOP_WAKE_STANDBY -> {
                if (isWakeStandbyOnly || awaitingWakeFollowUp) {
                    awaitingWakeFollowUp = false
                    AppPreferencesManager.setActiveListeningSessionMode(this, ActiveListeningSessionMode.NONE)
                    stopSelf()
                    return START_NOT_STICKY
                }
            }
            ACTION_STOP_ANSWER_LISTENING -> {
                if (!isWakeStandbyOnly && activeTargetSection == VoiceTargetSection.ANSWERS) {
                    awaitingWakeFollowUp = false
                    AppPreferencesManager.setActiveListeningSessionMode(this, ActiveListeningSessionMode.NONE)
                    stopSelf()
                    return START_NOT_STICKY
                }
            }
            NotificationHelper.ACTION_PAUSE -> {
                isPaused = true
                awaitingWakeFollowUp = false
                releaseMicCpuWakeLock()
                stopListeningInternal()
                refreshListeningNotification(paused = true)
                if (isWakeStandbyOnly || activeTargetSection == VoiceTargetSection.ANSWERS) {
                    ListeningStateManager.onWakePausedByService(applicationContext)
                } else {
                    ListeningStateManager.updateListeningState(ListeningState.PAUSED)
                    ListeningStateManager.setStatusMessage("Live listening paused from notification.")
                }
            }
            NotificationHelper.ACTION_RESUME -> {
                isPaused = false
                preferAudioRecordFallbackForLockScreen = false
                acquireMicCpuWakeLock()
                refreshListeningNotification(paused = false)
                if (isWakeStandbyOnly) {
                    ListeningStateManager.onWakeResumedByService(applicationContext)
                } else if (activeTargetSection == VoiceTargetSection.ANSWERS) {
                    ListeningStateManager.onWakeResumedByService(applicationContext, VoiceTargetSection.ANSWERS)
                } else {
                    ListeningStateManager.updateListeningState(ListeningState.LISTENING)
                    ListeningStateManager.setStatusMessage("Live Sense resumed from notification.")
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
                    preferAudioRecordFallbackForLockScreen = false
                    acquireMicCpuWakeLock()
                    refreshListeningNotification(paused = false)
                    startListeningInternal()
                }
            }
            NotificationHelper.ACTION_STOP -> {
                awaitingWakeFollowUp = false
                ListeningStateManager.onNotificationStoppedByService(applicationContext)
                stopSelf()
                return START_NOT_STICKY
            }
        }

        return if (isServiceRunning) START_STICKY else START_NOT_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        ListeningStateManager.setUiInForeground(false)
        if (isServiceRunning && !isPaused && hasRecordAudioPermission()) {
            if (activeTargetSection == VoiceTargetSection.LIVE_SENSE && !isWakeStandbyOnly) {
                startMicForeground(VoiceTargetSection.LIVE_SENSE, standbyOnly = false)
                scheduleNextListenCycle()
            } else if (isWakeStandbyOnly || AppPreferencesManager.wakeWordEnabled.value || activeTargetSection == VoiceTargetSection.ANSWERS) {
                isWakeStandbyOnly = (AppPreferencesManager.wakeWordEnabled.value && activeTargetSection != VoiceTargetSection.ANSWERS) || isWakeStandbyOnly
                awaitingWakeFollowUp = false
                startMicForeground(activeTargetSection, standbyOnly = isWakeStandbyOnly)
                ListeningStateManager.onTaskRemovedKeepStandby(applicationContext)
                scheduleNextListenCycle()
            }
        }
        super.onTaskRemoved(rootIntent)
    }

    private fun startListeningInternal() {
        if (isPaused || !isServiceRunning) return
        if (BatteryMonitor.shouldPauseBackgroundListening(this)) {
            isPaused = true
            releaseMicCpuWakeLock()
            ListeningStateManager.updateListeningState(ListeningState.PAUSED)
            ListeningStateManager.setStatusMessage("Background listening paused (Battery Saver)")
            refreshListeningNotification(paused = true)
            return
        }
        if (preferAudioRecordFallbackForLockScreen && !ListeningStateManager.isDeviceLocked(this)) {
            preferAudioRecordFallbackForLockScreen = false
        }
        val policy = ListeningStateManager.refreshWakePowerPolicy(this)
        if (!policy.holdContinuousWakeLock) {
            releaseMicCpuWakeLock()
        } else {
            acquireMicCpuWakeLock()
        }

        val silenceLengthMs = if (awaitingWakeFollowUp) {
            maxOf(policy.minSilenceCompleteMs, 2200L)
        } else {
            policy.minSilenceCompleteMs
        }
        val minInputMs = if (awaitingWakeFollowUp) {
            maxOf(policy.minInputLengthMs, 800L)
        } else {
            policy.minInputLengthMs
        }

        mainHandler.post {
            try {
                val useDirectFallbackNow = preferAudioRecordFallbackForLockScreen && !OfflineResponseCache.isOfflineActive(this)
                if (!useDirectFallbackNow && SpeechRecognizer.isRecognitionAvailable(this)) {
                    if (speechRecognizer == null) {
                        initializeRecognizer()
                    }
                    val sttTag = AppPreferencesManager.sttLanguageTag.value.ifBlank { Locale.getDefault().toLanguageTag() }
                    val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE, sttTag)
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, sttTag)
                        putExtra(
                            RecognizerIntent.EXTRA_PARTIAL_RESULTS,
                            policy.scanPartialResults || !isWakeStandbyOnly || awaitingWakeFollowUp
                        )
                        putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, if (policy.isPowerSaverThrottled) 2 else 3)
                        putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, silenceLengthMs)
                        putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, silenceLengthMs)
                        putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, minInputMs)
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
                            handleCapturedTranscript(transcript)
                        }
                        if (!isPaused) {
                            scheduleNextListenCycle()
                        }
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
                                        handleCapturedTranscript(transcript)
                                    }
                                }
                            } catch (e: Exception) {
                                Log.w(TAG, "AudioRecord transcription failed: ${e.message}")
                            } finally {
                                if (!isPaused) {
                                    scheduleNextListenCycle()
                                }
                            }
                        }
                    }

                    override fun onCaptureError(message: String) {
                        if (!isWakeStandbyOnly) {
                            ListeningStateManager.setStatusMessage(message)
                        }
                        if (!isPaused) {
                            scheduleNextListenCycle()
                        }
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
        val releaseBlock = {
            try {
                speechRecognizer?.stopListening()
                speechRecognizer?.cancel()
                speechRecognizer?.destroy()
            } catch (e: Exception) {
                Log.e(TAG, "Error stopping speech listener", e)
            } finally {
                speechRecognizer = null
            }
            try {
                fallbackCaptureManager?.cancelCapture()
            } catch (e: Exception) {
                Log.e(TAG, "Error stopping fallback audio capture", e)
            }
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            releaseBlock()
        } else {
            mainHandler.post { releaseBlock() }
        }
    }

    private fun handleCapturedTranscript(transcript: String) {
        if (awaitingWakeFollowUp) {
            val handled = ListeningStateManager.handleWakeFollowUpUtterance(
                utterance = transcript,
                context = applicationContext,
                section = activeTargetSection
            )
            if (handled || wakeFollowUpRetryCount >= 1) {
                awaitingWakeFollowUp = false
                wakeFollowUpRetryCount = 0
                if (AppPreferencesManager.wakeWordEnabled.value) {
                    isWakeStandbyOnly = true
                }
                refreshListeningNotification(paused = isPaused)
            } else {
                wakeFollowUpRetryCount++
            }
            return
        }

        val woke = ListeningStateManager.checkAndHandleWakeUtterance(transcript, applicationContext, isPartial = false)
        if (!woke && !isWakeStandbyOnly) {
            processActiveTranscript(transcript)
        }
    }

    private fun processActiveTranscript(rawText: String) {
        val trimmed = rawText.trim()
        if (trimmed.isBlank()) return
        val nickMatch = AppPreferencesManager.detectConfiguredWake(trimmed)
        val effective = if (nickMatch.matched) {
            WakeWordDetector.stripBareWakeFiller(nickMatch.inlineCommand)
        } else {
            trimmed
        }
        if (nickMatch.matched && effective.isBlank()) {
            ListeningStateManager.triggerWakeByNickname(applicationContext, trimmed)
            return
        }
        if (effective.isBlank()) return

        if (activeTargetSection == VoiceTargetSection.ANSWERS) {
            ListeningStateManager.updateAnswerLiveTranscript("")
            ListeningStateManager.onAnswerSectionUtteranceFinalized(effective, applicationContext)
        } else {
            val directive = VoiceCommandProcessor.parseSectionQueryDirective(effective)
            if (directive != null) {
                if (directive.section == VoiceTargetSection.ANSWERS) {
                    ListeningStateManager.switchActiveVoiceSection(
                        applicationContext,
                        VoiceTargetSection.ANSWERS,
                        startMicNow = true
                    )
                    ListeningStateManager.onAnswerSectionUtteranceFinalized(
                        utterance = directive.query,
                        context = applicationContext,
                        forceSpeakAloud = directive.speakAloudImmediately
                    )
                } else {
                    ListeningStateManager.onUtteranceFinalized(
                        utterance = directive.query,
                        context = applicationContext,
                        isExplicitQuery = true,
                        forceSpeakAloud = directive.speakAloudImmediately
                    )
                }
            } else {
                val cmd = VoiceCommandProcessor.parseCommand(effective)
                if (cmd != null) {
                    ListeningStateManager.executeVoiceCommand(
                        cmd,
                        applicationContext,
                        fromWakeWord = nickMatch.matched
                    )
                } else {
                    val hasDoubtSignal = OfflineKnowledgeBase.isLikelyDoubtOrQuestion(
                        segment = effective,
                        surroundingContext = ListeningStateManager.conversationHistory.value,
                        speechSensitivity = AppPreferencesManager.speechDetectionSensitivity.value
                    )
                    ListeningStateManager.onUtteranceFinalized(
                        utterance = effective,
                        context = applicationContext,
                        isExplicitQuery = hasDoubtSignal
                    )
                }
            }
        }
    }

    // RecognitionListener callbacks
    override fun onReadyForSpeech(params: Bundle?) {
        consecutiveRecognizerErrors = 0
        if (!isPaused && isServiceRunning && !isWakeStandbyOnly && !awaitingWakeFollowUp &&
            activeTargetSection == VoiceTargetSection.LIVE_SENSE
        ) {
            ListeningStateManager.updateListeningState(ListeningState.LISTENING)
        }
    }

    override fun onBeginningOfSpeech() {}

    override fun onRmsChanged(rmsdB: Float) {
        if (!isPaused && isServiceRunning && (!isWakeStandbyOnly || awaitingWakeFollowUp)) {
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
                AppPreferencesManager.setActiveListeningSessionMode(this, ActiveListeningSessionMode.NONE)
                ListeningStateManager.setStatusMessage("Microphone permission required for real-time speech transcription.")
                stopSelf()
                return
            }
            SpeechRecognizer.ERROR_NO_MATCH,
            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> {
                if (awaitingWakeFollowUp) {
                    if (wakeFollowUpRetryCount < 1) {
                        wakeFollowUpRetryCount++
                    } else {
                        awaitingWakeFollowUp = false
                        wakeFollowUpRetryCount = 0
                        if (AppPreferencesManager.wakeWordEnabled.value) {
                            isWakeStandbyOnly = true
                        }
                        refreshListeningNotification(paused = isPaused)
                    }
                }
            }
            SpeechRecognizer.ERROR_AUDIO,
            SpeechRecognizer.ERROR_CLIENT,
            SpeechRecognizer.ERROR_SERVER,
            SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> {
                consecutiveRecognizerErrors++
                stopListeningInternal()
                val shouldUseAudioRecordFallback = (!isWakeStandbyOnly && !OfflineResponseCache.isOfflineActive(this)) ||
                    (consecutiveRecognizerErrors >= 3 && !OfflineResponseCache.isOfflineActive(this))
                if (!shouldUseAudioRecordFallback) {
                    runCatching { speechRecognizer?.destroy() }
                    speechRecognizer = null
                    scheduleNextListenCycle()
                } else {
                    if (consecutiveRecognizerErrors >= 3 && ListeningStateManager.isDeviceLocked(this)) {
                        preferAudioRecordFallbackForLockScreen = true
                    }
                    consecutiveRecognizerErrors = 0
                    if (!isWakeStandbyOnly) {
                        ListeningStateManager.setStatusMessage("Switching to direct AudioRecord capture...")
                    }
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
        if (!isPaused) {
            scheduleNextListenCycle()
        }
    }

    override fun onResults(results: Bundle?) {
        consecutiveRecognizerErrors = 0
        val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
        val text = matches.firstOrNull()?.trim()
        if (matches.isNotEmpty()) {
            if (matches.any { it.isNotBlank() }) {
                ListeningStateManager.recordSpeechActivity(applicationContext)
            }
            if (awaitingWakeFollowUp && !text.isNullOrBlank()) {
                val handled = ListeningStateManager.handleWakeFollowUpUtterance(
                    utterance = text,
                    context = applicationContext,
                    section = activeTargetSection
                )
                if (handled || wakeFollowUpRetryCount >= 1) {
                    awaitingWakeFollowUp = false
                    wakeFollowUpRetryCount = 0
                    if (AppPreferencesManager.wakeWordEnabled.value) {
                        isWakeStandbyOnly = true
                    }
                } else {
                    wakeFollowUpRetryCount++
                }
                refreshListeningNotification(paused = isPaused)
                if (!isPaused) {
                    scheduleNextListenCycle()
                }
                return
            }
            val wokeByNickname = ListeningStateManager.checkAndHandleWakeUtteranceCandidates(
                candidates = matches,
                context = applicationContext,
                isPartial = false
            )
            if (wokeByNickname) {
                refreshListeningNotification(paused = isPaused)
                if (!isPaused) {
                    scheduleNextListenCycle()
                }
                return
            }
            if (!isWakeStandbyOnly && !text.isNullOrBlank()) {
                processActiveTranscript(text)
            }
        }

        val snippetForNotif = if (!isPaused && !isWakeStandbyOnly && !awaitingWakeFollowUp && !text.isNullOrBlank()) {
            text.take(90)
        } else {
            null
        }
        refreshListeningNotification(paused = isPaused, transcriptSnippet = snippetForNotif)
        if (!isPaused) {
            scheduleNextListenCycle()
        }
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
            if (woke) {
                return
            }
            if (!isWakeStandbyOnly && !partialText.isNullOrBlank()) {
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
        ListeningStateManager.registerServiceMicHandoffHook(null)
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
        const val ACTION_START_WAKE_FOLLOWUP = "com.example.doubtsense.ACTION_START_WAKE_FOLLOWUP"
        const val ACTION_STOP_WAKE_STANDBY = "com.example.doubtsense.ACTION_STOP_WAKE_STANDBY"
        const val ACTION_PAUSE_SILENT = "com.example.doubtsense.ACTION_PAUSE_SILENT"
        const val ACTION_RESUME_SILENT = "com.example.doubtsense.ACTION_RESUME_SILENT"
        const val EXTRA_TARGET_SECTION = "extra_target_section"
        private const val TAG = "DoubtSenseService"
    }
}
