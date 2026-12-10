package com.example.service

import android.Manifest
import android.app.ActivityOptions
import android.app.KeyguardManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.ai.AdaptiveLearningAgent
import com.example.ai.AgentAction
import com.example.ai.AgentDecision
import com.example.ai.AgentExecutionManager
import com.example.ai.AnswerEngine
import com.example.ai.AnswerEngineResult
import com.example.ai.AssessmentQuestionGenerator
import com.example.ai.ClassroomInsightEngine
import com.example.ai.ContextAnalysisService
import com.example.ai.ConversationAnalysisScope
import com.example.ai.DoubtAnalysisEngine
import com.example.ai.HybridDoubtClassifier
import com.example.ai.LearningGapDetector
import com.example.ai.LearningGapRecommendation
import com.example.ai.OfflineKnowledgeBase
import com.example.ai.OperatingMode
import com.example.ai.OperatingModeController
import com.example.ai.UnderstandingCheckPrompt
import com.example.ai.UnderstandingEvaluation
import com.example.ai.UnderstandingEvaluator
import com.example.data.model.StructuredDoubtClassification
import com.example.audio.LiveVoiceCaptureManager
import com.example.audio.VoiceCaptureListener
import com.example.audio.WakeSoundEffectPlayer
import com.example.data.local.DoubtDatabase
import com.example.data.local.OfflineResponseCache
import com.example.data.model.ConversationSession
import com.example.data.model.DoubtItem
import com.example.data.remote.CloudSyncManager
import com.example.data.repository.ClassroomRepository
import com.example.data.repository.DoubtRepository
import com.example.data.repository.GeminiDoubtDetectionRepository
import com.example.util.ActiveListeningSessionMode
import com.example.util.AppPreferencesManager
import com.example.util.BatteryMonitor
import com.example.util.DoubtSegmentHighlighter
import com.example.util.ExportDocumentFormat
import com.example.util.IdleWakePolicy
import com.example.util.NotificationHelper
import com.example.util.ShareHelper
import com.example.util.SpeechSensitivityPreset
import com.example.util.ThemeMode
import com.example.util.TtsManager
import com.example.util.VibrationHelper
import com.example.util.VoiceCommand
import com.example.util.VoiceCommandProcessor
import com.example.util.VoiceTargetSection
import com.example.util.WakeWordDetector
import com.example.util.WakeWordMatch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicLong

private const val TAG = "ListeningStateManager"

enum class ListeningState {
    IDLE,
    LISTENING,
    PAUSED,
    PROCESSING
}

enum class ChatTurnHighlightState {
    NEUTRAL,
    UNCERTAIN_LIVE,
    DOUBT_CONFIRMED,
    AMBIGUOUS_DOUBT
}

data class LiveChatTurn(
    val id: Long,
    val text: String,
    val timestamp: Long = System.currentTimeMillis(),
    val uncertaintyScore: Float = 0.12f,
    val highlightState: ChatTurnHighlightState = ChatTurnHighlightState.NEUTRAL,
    val doubtId: Long? = null,
    val doubtTopic: String? = null,
    val subject: String? = null,
    val flaggedSegments: List<String> = emptyList(),
    val clarificationQuestions: List<String> = emptyList()
)

data class LiveDoubtVisualAlert(
    val turnId: Long,
    val doubtId: Long,
    val topic: String,
    val subject: String,
    val snippet: String,
    val isAmbiguous: Boolean,
    val confidence: Float,
    val timestamp: Long = System.currentTimeMillis(),
    val flaggedSegments: List<String> = emptyList(),
    val clarificationQuestions: List<String> = emptyList()
)

data class ThreadDoubtEntry(
    val indexInThread: Int,
    val doubt: DoubtItem,
    val turnId: Long,
    val flaggedSegments: List<String>,
    val clarificationQuestions: List<String>
)

sealed interface ChatVoiceInputState {
    data object Idle : ChatVoiceInputState
    data class Recording(
        val modeLabel: String,
        val partialTranscript: String,
        val audioLevel: Float,
        val elapsedSeconds: Int,
        val handsFreeContinuous: Boolean
    ) : ChatVoiceInputState
    data object Transcribing : ChatVoiceInputState
    data class PermissionDenied(val permanentlyDenied: Boolean) : ChatVoiceInputState
    data class Error(val message: String) : ChatVoiceInputState
}

data class WakeActivationState(
    val nickname: String,
    val inlineCommand: String = "",
    val targetSection: VoiceTargetSection = VoiceTargetSection.LIVE_SENSE,
    val fromLockScreen: Boolean = false,
    val activatedAtMillis: Long = System.currentTimeMillis()
)

data class WakeAnswerQueryRequest(
    val id: Long,
    val query: String,
    val capturedViaVoice: Boolean = true,
    val fromWakeWord: Boolean = false,
    val fromLockScreen: Boolean = false,
    val forceSpeakAloud: Boolean = false
)

enum class VoiceRouteTarget {
    LIVE_SENSE,
    ANSWERS,
    HISTORY,
    SETTINGS
}

data class VoiceNavigationRequest(
    val id: Long,
    val target: VoiceRouteTarget
)

object ListeningStateManager {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val aiEngine = DoubtAnalysisEngine()
    private val geminiDoubtRepository = GeminiDoubtDetectionRepository()
    private val contextAnalysisService = com.example.ai.ContextAnalysisService(geminiDoubtRepository)
    private val chatAnswerEngine = AnswerEngine(contextAnalysisService)

    private var repository: DoubtRepository? = null

    private val _listeningState = MutableStateFlow(ListeningState.IDLE)
    val listeningState: StateFlow<ListeningState> = _listeningState.asStateFlow()

    private val _liveTranscript = MutableStateFlow("")
    val liveTranscript: StateFlow<String> = _liveTranscript.asStateFlow()

    private val _conversationHistory = MutableStateFlow<List<String>>(emptyList())
    val conversationHistory: StateFlow<List<String>> = _conversationHistory.asStateFlow()

    private val turnIdGenerator = AtomicLong(1L)

    private val _liveChatTurns = MutableStateFlow<List<LiveChatTurn>>(emptyList())
    val liveChatTurns: StateFlow<List<LiveChatTurn>> = _liveChatTurns.asStateFlow()

    private val _liveTranscriptHighlight = MutableStateFlow(ChatTurnHighlightState.NEUTRAL)
    val liveTranscriptHighlight: StateFlow<ChatTurnHighlightState> = _liveTranscriptHighlight.asStateFlow()

    private val _liveDoubtAlert = MutableStateFlow<LiveDoubtVisualAlert?>(null)
    val liveDoubtAlert: StateFlow<LiveDoubtVisualAlert?> = _liveDoubtAlert.asStateFlow()

    private val _threadDoubts = MutableStateFlow<List<ThreadDoubtEntry>>(emptyList())
    val threadDoubts: StateFlow<List<ThreadDoubtEntry>> = _threadDoubts.asStateFlow()

    private val _audioRms = MutableStateFlow(0f)
    val audioRms: StateFlow<Float> = _audioRms.asStateFlow()

    private val _latestDetectedDoubt = MutableStateFlow<DoubtItem?>(null)
    val latestDetectedDoubt: StateFlow<DoubtItem?> = _latestDetectedDoubt.asStateFlow()

    private val _selectedDoubtForDetail = MutableStateFlow<DoubtItem?>(null)
    val selectedDoubtForDetail: StateFlow<DoubtItem?> = _selectedDoubtForDetail.asStateFlow()

    private val _isAnalyzing = MutableStateFlow(false)
    val isAnalyzing: StateFlow<Boolean> = _isAnalyzing.asStateFlow()

    private val _isRefiningAnswer = MutableStateFlow(false)
    val isRefiningAnswer: StateFlow<Boolean> = _isRefiningAnswer.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    // Battery Optimization low-power listening mode setting
    private val _lowPowerMode = MutableStateFlow(false)
    val lowPowerMode: StateFlow<Boolean> = _lowPowerMode.asStateFlow()

    // Clarification Mode: "PRIVATE" (on-device) vs "CONVERSATION" (suggest questions to ask aloud)
    private val _clarificationMode = MutableStateFlow("PRIVATE")
    val clarificationMode: StateFlow<String> = _clarificationMode.asStateFlow()

    // Real-time speech uncertainty intensity (0.0 to 1.0) and descriptive label
    private val _uncertaintyIntensity = MutableStateFlow(0f)
    val uncertaintyIntensity: StateFlow<Float> = _uncertaintyIntensity.asStateFlow()

    private val _uncertaintyLabel = MutableStateFlow("Calm / Neutral")
    val uncertaintyLabel: StateFlow<String> = _uncertaintyLabel.asStateFlow()

    // Automatic Text-to-Speech readback after doubt detection
    private val _autoReadAloud = MutableStateFlow(true)
    val autoReadAloud: StateFlow<Boolean> = _autoReadAloud.asStateFlow()

    // Fact-Checking Mode: requires AI to attach verified external sources to all generated answers
    private val _factCheckingMode = MutableStateFlow(false)
    val factCheckingMode: StateFlow<Boolean> = _factCheckingMode.asStateFlow()

    // Inline Chat Real-Time Voice-to-Text & Hands-Free Query State
    private val _chatVoiceInputState = MutableStateFlow<ChatVoiceInputState>(ChatVoiceInputState.Idle)
    val chatVoiceInputState: StateFlow<ChatVoiceInputState> = _chatVoiceInputState.asStateFlow()

    private val _handsFreeVoiceMode = MutableStateFlow(false)
    val handsFreeVoiceMode: StateFlow<Boolean> = _handsFreeVoiceMode.asStateFlow()

    private val _wakeStandbyActive = MutableStateFlow(false)
    val wakeStandbyActive: StateFlow<Boolean> = _wakeStandbyActive.asStateFlow()

    private val _wakeActivationBanner = MutableStateFlow<WakeActivationState?>(null)
    val wakeActivationBanner: StateFlow<WakeActivationState?> = _wakeActivationBanner.asStateFlow()

    private val _activeMicSection = MutableStateFlow(VoiceTargetSection.LIVE_SENSE)
    val activeMicSection: StateFlow<VoiceTargetSection> = _activeMicSection.asStateFlow()

    private val _answerMicActive = MutableStateFlow(false)
    val answerMicActive: StateFlow<Boolean> = _answerMicActive.asStateFlow()

    private val _latestClassification = MutableStateFlow<StructuredDoubtClassification?>(null)
    val latestClassification: StateFlow<StructuredDoubtClassification?> = _latestClassification.asStateFlow()

    private val _latestLearningGap = MutableStateFlow<LearningGapRecommendation?>(null)
    val latestLearningGap: StateFlow<LearningGapRecommendation?> = _latestLearningGap.asStateFlow()

    private val _latestAgentDecision = MutableStateFlow<AgentDecision?>(null)
    val latestAgentDecision: StateFlow<AgentDecision?> = _latestAgentDecision.asStateFlow()

    private val _latestInterventionId = MutableStateFlow<Long?>(null)
    private val _latestInterventionHelpful = MutableStateFlow<Boolean?>(null)
    val latestInterventionHelpful: StateFlow<Boolean?> = _latestInterventionHelpful.asStateFlow()

    private val _activeUnderstandingPrompt = MutableStateFlow<UnderstandingCheckPrompt?>(null)
    val activeUnderstandingPrompt: StateFlow<UnderstandingCheckPrompt?> = _activeUnderstandingPrompt.asStateFlow()

    private val _latestAssessmentEvaluation = MutableStateFlow<UnderstandingEvaluation?>(null)
    val latestAssessmentEvaluation: StateFlow<UnderstandingEvaluation?> = _latestAssessmentEvaluation.asStateFlow()

    fun dismissUnderstandingCheck() {
        _activeUnderstandingPrompt.value = null
        _latestAssessmentEvaluation.value = null
    }

    fun startUnderstandingCheckForLatest() {
        val doubt = _latestDetectedDoubt.value ?: return
        val decision = _latestAgentDecision.value
        val conceptId = decision?.targetConceptId?.ifBlank { null }
            ?: com.example.ai.KnowledgeGraphManager.matchConceptIds(
                queryOrTopic = "${doubt.topic} ${doubt.importantConcepts}"
            ).firstOrNull()
            ?: LearningGapDetector.normalizeSlug(doubt.topic)
        val fallbackKws = doubt.importantConcepts.split(",").map { it.trim() }.filter { it.isNotBlank() }
        _latestAssessmentEvaluation.value = null
        _activeUnderstandingPrompt.value = AssessmentQuestionGenerator.generateQuestion(
            conceptId = conceptId,
            conceptTitle = doubt.topic,
            subject = doubt.subject,
            fallbackKeywords = fallbackKws
        )
    }

    fun submitUnderstandingResponse(context: Context, learnerResponse: String) {
        val prompt = _activeUnderstandingPrompt.value ?: return
        scope.launch {
            val eval = withContext(Dispatchers.IO) {
                val db = DoubtDatabase.getInstance(context.applicationContext)
                UnderstandingEvaluator.evaluateAndPersist(
                    prompt = prompt,
                    learnerResponse = learnerResponse,
                    assessmentDao = db.assessmentDao(),
                    learningProfileDao = db.learningProfileDao()
                )
            }
            _latestAssessmentEvaluation.value = eval
        }
    }

    fun dismissLearningGap() {
        _latestLearningGap.value = null
    }

    fun reviewPrerequisiteConcept(gap: LearningGapRecommendation, context: Context) {
        _latestLearningGap.value = null
        val prompt = "Please explain ${gap.missingPrerequisiteTitle} clearly as a prerequisite for understanding ${gap.targetConceptTitle}."
        onUtteranceFinalized(prompt, context, isExplicitQuery = true)
    }

    fun markLatestInterventionHelpful(context: Context, helpful: Boolean) {
        _latestInterventionHelpful.value = helpful
        val rowId = _latestInterventionId.value ?: return
        scope.launch {
            runCatching {
                val dao = DoubtDatabase.getInstance(context.applicationContext).interventionDao()
                AgentExecutionManager.recordFeedback(rowId, helpful, dao)
            }
        }
    }

    val operatingMode: StateFlow<OperatingMode> = OperatingModeController.activeMode
    val conversationAnalysisScope: StateFlow<ConversationAnalysisScope> = OperatingModeController.conversationScope
    val classroomConsentGranted: StateFlow<Boolean> = OperatingModeController.classroomConsentGranted
    val universalConsentGranted: StateFlow<Boolean> = OperatingModeController.universalConsentGranted

    fun selectOperatingMode(context: Context, mode: OperatingMode) {
        OperatingModeController.selectMode(context, mode)
        _statusMessage.value = "Switched to ${mode.displayName}"
    }

    fun selectConversationScope(context: Context, scope: ConversationAnalysisScope) {
        OperatingModeController.selectConversationScope(context, scope)
    }

    fun setClassroomConsentGranted(context: Context, granted: Boolean) {
        OperatingModeController.setClassroomConsentGranted(context, granted)
        if (!granted && operatingMode.value == OperatingMode.CLASSROOM_INTELLIGENCE &&
            _listeningState.value == ListeningState.LISTENING
        ) {
            stopListening(context)
        }
    }

    fun setUniversalConsentGranted(context: Context, granted: Boolean) {
        OperatingModeController.setUniversalConsentGranted(context, granted)
    }

    private val _answerLiveTranscript = MutableStateFlow("")
    val answerLiveTranscript: StateFlow<String> = _answerLiveTranscript.asStateFlow()

    private val _answerAudioRms = MutableStateFlow(0f)
    val answerAudioRms: StateFlow<Float> = _answerAudioRms.asStateFlow()

    private val _pendingAnswerQuery = MutableStateFlow<WakeAnswerQueryRequest?>(null)
    val pendingAnswerQuery: StateFlow<WakeAnswerQueryRequest?> = _pendingAnswerQuery.asStateFlow()

    private val _pendingNavigationRequest = MutableStateFlow<VoiceNavigationRequest?>(null)
    val pendingNavigationRequest: StateFlow<VoiceNavigationRequest?> = _pendingNavigationRequest.asStateFlow()

    private val _wakePowerPolicy = MutableStateFlow(IdleWakePolicy())
    val wakePowerPolicy: StateFlow<IdleWakePolicy> = _wakePowerPolicy.asStateFlow()

    @Volatile
    private var lastSpeechActivityMillis: Long = System.currentTimeMillis()

    private val requestIdGenerator = AtomicLong(1L)

    @Volatile
    private var lastWakeTriggerAtMillis: Long = 0L

    private var chatVoiceCaptureManager: LiveVoiceCaptureManager? = null
    private var chatCaptureAppContext: Context? = null
    private var chatTranscriptionJob: Job? = null
    private var handsFreeRearmJob: Job? = null
    private var resumeWakeStandbyJob: Job? = null
    private var pendingAnswerFallbackJob: Job? = null

    @Volatile
    private var uiInForeground: Boolean = false

    fun setUiInForeground(active: Boolean) {
        uiInForeground = active
    }

    fun isBackgroundServiceNeeded(): Boolean {
        return _wakeStandbyActive.value ||
            _answerMicActive.value ||
            _listeningState.value == ListeningState.LISTENING ||
            _listeningState.value == ListeningState.PROCESSING
    }

    @Volatile
    private var serviceMicHandoffHook: (() -> Unit)? = null

    internal fun registerServiceMicHandoffHook(hook: (() -> Unit)?) {
        serviceMicHandoffHook = hook
    }

    internal var customAudioTranscriber: (suspend (ByteArray) -> String)? = null

    internal suspend fun transcribeVoiceSnippet(wavBytes: ByteArray): String {
        return (customAudioTranscriber?.invoke(wavBytes) ?: chatAnswerEngine.transcribeAudio(wavBytes)).trim()
    }

    private data class WakeInlineResolution(
        val targetSection: VoiceTargetSection,
        val query: String,
        val parsedCommand: VoiceCommand?,
        val speakAloudImmediately: Boolean = false
    )

    private fun resolveWakeInlineQueryAndSection(
        inlineRaw: String,
        defaultSection: VoiceTargetSection
    ): WakeInlineResolution {
        val cleanedInline = WakeWordDetector.stripBareWakeFiller(inlineRaw)
        if (cleanedInline.isBlank()) {
            return WakeInlineResolution(defaultSection, "", null)
        }
        val directive = VoiceCommandProcessor.parseSectionQueryDirective(cleanedInline)
        if (directive != null) {
            return WakeInlineResolution(
                targetSection = directive.section,
                query = directive.query,
                parsedCommand = null,
                speakAloudImmediately = directive.speakAloudImmediately
            )
        }
        val parsedCommand = VoiceCommandProcessor.parseCommand(cleanedInline)
        if (parsedCommand != null) {
            val sec = when (parsedCommand) {
                VoiceCommand.OPEN_ANSWERS -> VoiceTargetSection.ANSWERS
                VoiceCommand.OPEN_LIVE_SENSE -> VoiceTargetSection.LIVE_SENSE
                VoiceCommand.SWITCH_ON_APP -> AppPreferencesManager.preferredVoiceSection.value
                else -> defaultSection
            }
            return WakeInlineResolution(sec, "", parsedCommand)
        }
        return WakeInlineResolution(defaultSection, cleanedInline, null)
    }

    internal val chatCaptureListener = object : VoiceCaptureListener {
        override fun onCaptureStarted(modeLabel: String) {
            _chatVoiceInputState.value = ChatVoiceInputState.Recording(
                modeLabel = modeLabel,
                partialTranscript = "",
                audioLevel = 0.08f,
                elapsedSeconds = 0,
                handsFreeContinuous = _handsFreeVoiceMode.value
            )
            _statusMessage.value = "Listening for hands-free chat question ($modeLabel)..."
        }

        override fun onAudioLevelChanged(level: Float) {
            val clamped = level.coerceIn(0f, 1f)
            _audioRms.value = (clamped * 10f).coerceIn(0f, 10f)
            val current = _chatVoiceInputState.value
            if (current is ChatVoiceInputState.Recording) {
                _chatVoiceInputState.value = current.copy(audioLevel = clamped)
            }
        }

        override fun onPartialTranscript(text: String) {
            val current = _chatVoiceInputState.value
            if (current is ChatVoiceInputState.Recording) {
                _chatVoiceInputState.value = current.copy(partialTranscript = text)
            }
            updateLiveTranscript(text)
        }

        override fun onElapsedSecondsChanged(seconds: Int) {
            val current = _chatVoiceInputState.value
            if (current is ChatVoiceInputState.Recording) {
                _chatVoiceInputState.value = current.copy(elapsedSeconds = seconds)
            }
        }

        override fun onFinalTranscriptReady(transcript: String) {
            _audioRms.value = 0f
            val clean = transcript.trim()
            if (clean.isBlank()) {
                _chatVoiceInputState.value = ChatVoiceInputState.Error("Didn't catch any speech. Say your nickname or tap the mic to try again.")
                resumeWakeStandbyIfIdle(chatCaptureAppContext)
                return
            }
            _chatVoiceInputState.value = ChatVoiceInputState.Idle
            val ctx = chatCaptureAppContext
            if (ctx != null) {
                val wakeMatch = if (AppPreferencesManager.wakeWordEnabled.value) {
                    AppPreferencesManager.detectConfiguredWake(clean)
                } else {
                    WakeWordMatch(matched = false, rawTranscript = clean)
                }
                if (wakeMatch.matched) {
                    val strippedInline = WakeWordDetector.stripBareWakeFiller(wakeMatch.inlineCommand)
                    if (strippedInline.isBlank()) {
                        _wakeActivationBanner.value = WakeActivationState(
                            nickname = wakeMatch.nicknameUsed,
                            inlineCommand = ""
                        )
                        _statusMessage.value = "Awakened by \"${wakeMatch.nicknameUsed}\" — listening for your question..."
                        if (AppPreferencesManager.wakeWordAutoLaunchVoice.value && hasRecordAudioPermission(ctx)) {
                            startChatVoiceInput(ctx, forWakeFollowUp = true)
                        } else {
                            resumeWakeStandbyIfIdle(ctx)
                        }
                    } else {
                        handleWakeLaunchInApp(ctx, strippedInline, wakeMatch.nicknameUsed)
                        resumeWakeStandbyIfIdle(ctx)
                    }
                } else {
                    val strippedDirect = WakeWordDetector.stripBareWakeFiller(clean)
                    if (strippedDirect.isBlank() && AppPreferencesManager.wakeWordEnabled.value && hasRecordAudioPermission(ctx)) {
                        _statusMessage.value = "Listening for your question — speak clearly now..."
                        startChatVoiceInput(ctx, forWakeFollowUp = true)
                    } else {
                        onUtteranceFinalized(clean, ctx, isExplicitQuery = true)
                        resumeWakeStandbyIfIdle(ctx)
                    }
                }
            } else {
                updateLiveTranscript(clean)
            }
        }

        override fun onWavAudioReady(wavBytes: ByteArray) {
            _audioRms.value = 0f
            val ctx = chatCaptureAppContext
            if (ctx == null) {
                _chatVoiceInputState.value = ChatVoiceInputState.Error("Unable to transcribe voice audio without application context.")
                return
            }
            chatTranscriptionJob?.cancel()
            chatTranscriptionJob = scope.launch {
                _chatVoiceInputState.value = ChatVoiceInputState.Transcribing
                _statusMessage.value = "Transcribing hands-free voice question..."
                var launchedFollowUpCapture = false
                try {
                    val transcript = (customAudioTranscriber?.invoke(wavBytes) ?: chatAnswerEngine.transcribeAudio(wavBytes)).trim()
                    if (transcript.isBlank()) {
                        _chatVoiceInputState.value = ChatVoiceInputState.Error("No speech recognized. Please try again.")
                    } else {
                        _chatVoiceInputState.value = ChatVoiceInputState.Idle
                        val wakeMatch = if (AppPreferencesManager.wakeWordEnabled.value) {
                            AppPreferencesManager.detectConfiguredWake(transcript)
                        } else {
                            WakeWordMatch(matched = false, rawTranscript = transcript)
                        }
                        if (wakeMatch.matched) {
                            val strippedInline = WakeWordDetector.stripBareWakeFiller(wakeMatch.inlineCommand)
                            if (strippedInline.isBlank() && AppPreferencesManager.wakeWordAutoLaunchVoice.value && hasRecordAudioPermission(ctx)) {
                                launchedFollowUpCapture = true
                                _wakeActivationBanner.value = WakeActivationState(
                                    nickname = wakeMatch.nicknameUsed,
                                    inlineCommand = ""
                                )
                                _statusMessage.value = "Awakened by \"${wakeMatch.nicknameUsed}\" — listening for your question..."
                                startChatVoiceInput(ctx, forWakeFollowUp = true)
                            } else {
                                handleWakeLaunchInApp(ctx, strippedInline, wakeMatch.nicknameUsed)
                            }
                        } else {
                            onUtteranceFinalized(transcript, ctx, isExplicitQuery = true)
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.e(TAG, "Chat voice WAV transcription failed", e)
                    _chatVoiceInputState.value = ChatVoiceInputState.Error(
                        e.localizedMessage ?: "Could not transcribe voice audio."
                    )
                } finally {
                    if (!launchedFollowUpCapture) {
                        resumeWakeStandbyIfIdle(ctx)
                    }
                }
            }
        }

        override fun onCaptureError(message: String) {
            _audioRms.value = 0f
            if (message.contains("permission", ignoreCase = true)) {
                _handsFreeVoiceMode.value = false
                _chatVoiceInputState.value = ChatVoiceInputState.PermissionDenied(permanentlyDenied = false)
            } else {
                _chatVoiceInputState.value = ChatVoiceInputState.Error(message)
            }
            _statusMessage.value = message
            resumeWakeStandbyIfIdle(chatCaptureAppContext)
        }
    }

    private const val PREFS_NAME = "doubtsense_prefs"
    private const val KEY_FACT_CHECKING_MODE = "fact_checking_mode"

    // Active Room ConversationSession tracking
    private val _activeSessionId = MutableStateFlow<Long?>(null)
    val activeSessionId: StateFlow<Long?> = _activeSessionId.asStateFlow()

    private var activeSessionStartTime: Long = 0L
    private val sessionIntensitySamples = mutableListOf<Float>()
    private var sessionDoubtCount: Int = 0
    private var sessionCategory: String = "General"
    private var sessionTitle: String = "Live Conversation Session"

    fun initRepository(context: Context) {
        val appCtx = context.applicationContext
        if (chatCaptureAppContext == null) {
            chatCaptureAppContext = appCtx
        }
        AppPreferencesManager.ensureInitialized(appCtx)
        _lowPowerMode.value = AppPreferencesManager.lowPowerMode.value
        _clarificationMode.value = AppPreferencesManager.clarificationMode.value
        if (repository == null) {
            val db = DoubtDatabase.getInstance(appCtx)
            val created = DoubtRepository(db.doubtDao(), db.conversationSessionDao())
            repository = created
            val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            _factCheckingMode.value = prefs.getBoolean(KEY_FACT_CHECKING_MODE, false)
        }
        refreshWakePowerPolicy(appCtx)
        repository?.let { CloudSyncManager.attachRepository(appCtx, it) }
    }

    fun getRepository(context: Context): DoubtRepository {
        initRepository(context)
        return repository!!
    }

    fun setLowPowerMode(enabled: Boolean, context: Context? = null) {
        _lowPowerMode.value = enabled
        AppPreferencesManager.setLowPowerMode(context, enabled)
        context?.let { refreshWakePowerPolicy(it) }
    }

    fun setClarificationMode(mode: String, context: Context? = null) {
        val clean = if (mode.equals("CONVERSATION", ignoreCase = true)) "CONVERSATION" else "PRIVATE"
        _clarificationMode.value = clean
        AppPreferencesManager.setClarificationMode(context, clean)
    }

    fun recordSpeechActivity(context: Context? = null, timestampMillis: Long = System.currentTimeMillis()) {
        lastSpeechActivityMillis = timestampMillis
        context?.let { refreshWakePowerPolicy(it, nowMillis = timestampMillis) }
    }

    fun refreshWakePowerPolicy(
        context: Context,
        nowMillis: Long = System.currentTimeMillis()
    ): IdleWakePolicy {
        val policy = BatteryMonitor.resolveIdleWakePolicy(
            context = context,
            lastSpeechActivityMillis = lastSpeechActivityMillis,
            nowMillis = nowMillis
        )
        _wakePowerPolicy.value = policy
        return policy
    }

    fun setLastSpeechActivityForTesting(timestampMillis: Long) {
        lastSpeechActivityMillis = timestampMillis
    }

    fun setAutoReadAloud(enabled: Boolean) {
        _autoReadAloud.value = enabled
        if (!enabled) {
            TtsManager.stop()
        }
    }

    fun setFactCheckingMode(enabled: Boolean, context: Context? = null) {
        _factCheckingMode.value = enabled
        context?.applicationContext
            ?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.edit()
            ?.putBoolean(KEY_FACT_CHECKING_MODE, enabled)
            ?.apply()
    }

    fun isIgnoringBatteryOptimizations(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
            return powerManager?.isIgnoringBatteryOptimizations(context.packageName) ?: false
        }
        return true
    }

    fun updateListeningState(state: ListeningState) {
        _listeningState.value = state
        if (state == ListeningState.IDLE) {
            _audioRms.value = 0f
            _uncertaintyIntensity.value = 0f
            _uncertaintyLabel.value = "Microphone Idle"
        }
    }

    fun updateUncertainty(score: Float, label: String? = null) {
        val clamped = score.coerceIn(0f, 1f)
        _uncertaintyIntensity.value = clamped
        _uncertaintyLabel.value = label ?: when {
            clamped >= 0.75f -> "High Uncertainty"
            clamped >= 0.45f -> "Moderate Doubt"
            clamped >= 0.20f -> "Inquisitive Speech"
            clamped > 0.05f -> "Clear Statement"
            else -> "Calm / Neutral"
        }
    }

    fun updateLiveTranscript(text: String) {
        _liveTranscript.value = text
        if (text.isNotBlank()) {
            val liveScore = calculateRealtimeUncertainty(text)
            updateUncertainty(liveScore)
            val threshold = AppPreferencesManager.doubtHighlightThreshold()
            _liveTranscriptHighlight.value = if (liveScore >= threshold) {
                ChatTurnHighlightState.UNCERTAIN_LIVE
            } else {
                ChatTurnHighlightState.NEUTRAL
            }
        } else {
            _liveTranscriptHighlight.value = ChatTurnHighlightState.NEUTRAL
        }
    }

    fun classifyTextForChatHighlight(
        text: String,
        sensitivity: Float = AppPreferencesManager.speechDetectionSensitivity.value
    ): ChatTurnHighlightState {
        if (text.isBlank()) return ChatTurnHighlightState.NEUTRAL
        val threshold = AppPreferencesManager.doubtHighlightThreshold(sensitivity)
        return if (calculateRealtimeUncertainty(text, sensitivity) >= threshold) {
            ChatTurnHighlightState.UNCERTAIN_LIVE
        } else {
            ChatTurnHighlightState.NEUTRAL
        }
    }

    fun dismissLiveDoubtAlert() {
        _liveDoubtAlert.value = null
    }

    private fun calculateRealtimeUncertainty(
        text: String,
        sensitivity: Float = AppPreferencesManager.speechDetectionSensitivity.value
    ): Float {
        val lower = text.lowercase()
        var score = 0.12f
        val strongDoubtMarkers = listOf(
            "don't understand", "do not understand", "confused", "how does", "how do",
            "why does", "why do", "what does this mean", "explain this again",
            "not sure", "lost here", "doesn't make sense", "what is the difference",
            "how do they actually", "could you explain"
        )
        val moderateDoubtMarkers = listOf(
            "how", "why", "what", "which", "where", "can you", "is it possible",
            "does it", "is that", "?", "maybe", "i think", "wondering", "suppose", "wait"
        )
        val subtleTechMarkers = listOf(
            "unsure", "fuzzy", "difference", "remind me", "stuck on", "not clear"
        )

        for (marker in strongDoubtMarkers) {
            if (lower.contains(marker)) {
                score += 0.55f
                break
            }
        }
        for (marker in moderateDoubtMarkers) {
            if (lower.contains(marker)) {
                score += 0.18f
            }
        }
        if (sensitivity >= 0.75f &&
            subtleTechMarkers.any { lower.contains(it) } &&
            !OfflineKnowledgeBase.isPrivateOrPersonalConversation(text)
        ) {
            score += 0.15f
        }
        return score.coerceIn(0.08f, 0.95f)
    }

    fun updateAudioRms(rms: Float) {
        _audioRms.value = rms.coerceIn(0f, 10f)
    }

    fun setStatusMessage(msg: String?) {
        _statusMessage.value = msg
    }

    fun selectDoubtForDetail(doubt: DoubtItem?) {
        _selectedDoubtForDetail.value = doubt
    }

    fun selectDoubtById(doubtId: Long, context: Context) {
        scope.launch(Dispatchers.IO) {
            val repo = getRepository(context)
            val item = repo.getDoubtById(doubtId)
            if (item != null) {
                _selectedDoubtForDetail.value = item
            }
        }
    }

    fun startListening(context: Context) {
        val appCtx = context.applicationContext
        resumeWakeStandbyJob?.cancel()
        initRepository(appCtx)
        AppPreferencesManager.ensureInitialized(appCtx)
        if (!OperatingModeController.canStartAmbientListening()) {
            _statusMessage.value = "Participant consent required before starting live listening in ${OperatingModeController.activeMode.value.displayName}."
            return
        }
        if (_activeSessionId.value == null) {
            resetSessionMetrics()
        }
        val wasAnswerMic = _answerMicActive.value
        _answerMicActive.value = false
        _answerLiveTranscript.value = ""
        _answerAudioRms.value = 0f
        _activeMicSection.value = VoiceTargetSection.LIVE_SENSE
        AppPreferencesManager.setPreferredVoiceSection(appCtx, VoiceTargetSection.LIVE_SENSE)
        AppPreferencesManager.setActiveListeningSessionMode(appCtx, ActiveListeningSessionMode.LIVE_SENSE)
        if (!wasAnswerMic && !_wakeStandbyActive.value && _listeningState.value != ListeningState.LISTENING) {
            WakeSoundEffectPlayer.playStartListeningCue(appCtx)
        }
        val serviceIntent = Intent(appCtx, DoubtSenseListeningService::class.java).apply {
            action = DoubtSenseListeningService.ACTION_START
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            appCtx.startForegroundService(serviceIntent)
        } else {
            appCtx.startService(serviceIntent)
        }
    }

    private fun resetSessionMetrics() {
        activeSessionStartTime = System.currentTimeMillis()
        sessionIntensitySamples.clear()
        sessionDoubtCount = 0
        sessionCategory = "General"
        sessionTitle = "Live Conversation Session"
    }

    fun pauseListening(context: Context) {
        val serviceIntent = Intent(context, DoubtSenseListeningService::class.java).apply {
            action = NotificationHelper.ACTION_PAUSE
        }
        context.startService(serviceIntent)
    }

    fun resumeListening(context: Context) {
        val serviceIntent = Intent(context, DoubtSenseListeningService::class.java).apply {
            action = NotificationHelper.ACTION_RESUME
        }
        context.startService(serviceIntent)
    }

    fun stopListening(context: Context) {
        val appCtx = context.applicationContext
        AppPreferencesManager.ensureInitialized(appCtx)
        val wasAnswerActive = _answerMicActive.value
        _answerMicActive.value = false
        _answerLiveTranscript.value = ""
        _answerAudioRms.value = 0f
        _listeningState.value = ListeningState.IDLE
        _audioRms.value = 0f
        updateUncertainty(0f, "Microphone Idle")
        finalizeCurrentSession(appCtx)

        if (AppPreferencesManager.wakeWordEnabled.value && hasRecordAudioPermission(appCtx)) {
            if (wasAnswerActive) {
                WakeSoundEffectPlayer.playStopListeningCue(appCtx)
            }
            AppPreferencesManager.setActiveListeningSessionMode(appCtx, ActiveListeningSessionMode.WAKE_STANDBY)
            _wakeStandbyActive.value = true
            val standbyIntent = Intent(appCtx, DoubtSenseListeningService::class.java).apply {
                action = DoubtSenseListeningService.ACTION_START_WAKE_STANDBY
            }
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    appCtx.startForegroundService(standbyIntent)
                } else {
                    appCtx.startService(standbyIntent)
                }
            }
            val nick = AppPreferencesManager.wakeNickname.value
            val section = AppPreferencesManager.preferredVoiceSection.value.label
            _statusMessage.value = "Wake standby ($section) active — say \"$nick\" anytime to turn on DoubtSense."
        } else {
            val wasWakeActive = _wakeStandbyActive.value
            AppPreferencesManager.setActiveListeningSessionMode(appCtx, ActiveListeningSessionMode.NONE)
            _wakeStandbyActive.value = false
            val serviceIntent = Intent(appCtx, DoubtSenseListeningService::class.java).apply {
                action = NotificationHelper.ACTION_STOP
            }
            runCatching { appCtx.startService(serviceIntent) }
            if (wasWakeActive || wasAnswerActive) {
                WakeSoundEffectPlayer.playStopListeningCue(appCtx)
            }
        }
    }

    fun startAnswerSectionListening(context: Context, playStartCue: Boolean = true): Boolean {
        val appCtx = context.applicationContext
        resumeWakeStandbyJob?.cancel()
        initRepository(appCtx)
        AppPreferencesManager.ensureInitialized(appCtx)
        if (!hasRecordAudioPermission(appCtx)) {
            _answerMicActive.value = false
            _statusMessage.value = "Microphone permission is required for Answer lock-screen mic."
            return false
        }
        val wasActive = _answerMicActive.value
        _listeningState.value = ListeningState.IDLE
        _audioRms.value = 0f
        _activeMicSection.value = VoiceTargetSection.ANSWERS
        AppPreferencesManager.setPreferredVoiceSection(appCtx, VoiceTargetSection.ANSWERS)
        AppPreferencesManager.setActiveListeningSessionMode(appCtx, ActiveListeningSessionMode.ANSWERS)
        _answerMicActive.value = true
        if (!wasActive && playStartCue) {
            WakeSoundEffectPlayer.playStartListeningCue(appCtx)
        }
        val serviceIntent = Intent(appCtx, DoubtSenseListeningService::class.java).apply {
            action = DoubtSenseListeningService.ACTION_START_ANSWER_LISTENING
        }
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                appCtx.startForegroundService(serviceIntent)
            } else {
                appCtx.startService(serviceIntent)
            }
        }
        _statusMessage.value = "Answers mic active (works even when locked)."
        return true
    }

    fun stopAnswerSectionListening(context: Context, playStopCue: Boolean = true) {
        val appCtx = context.applicationContext
        val wasActive = _answerMicActive.value
        _answerMicActive.value = false
        _answerLiveTranscript.value = ""
        _answerAudioRms.value = 0f
        if (wasActive && playStopCue) {
            WakeSoundEffectPlayer.playStopListeningCue(appCtx)
        }
        if (AppPreferencesManager.wakeWordEnabled.value && hasRecordAudioPermission(appCtx)) {
            AppPreferencesManager.setActiveListeningSessionMode(appCtx, ActiveListeningSessionMode.WAKE_STANDBY)
            _wakeStandbyActive.value = true
            val standbyIntent = Intent(appCtx, DoubtSenseListeningService::class.java).apply {
                action = DoubtSenseListeningService.ACTION_START_WAKE_STANDBY
            }
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    appCtx.startForegroundService(standbyIntent)
                } else {
                    appCtx.startService(standbyIntent)
                }
            }
        } else {
            AppPreferencesManager.setActiveListeningSessionMode(appCtx, ActiveListeningSessionMode.NONE)
            val stopIntent = Intent(appCtx, DoubtSenseListeningService::class.java).apply {
                action = DoubtSenseListeningService.ACTION_STOP_ANSWER_LISTENING
            }
            runCatching { appCtx.startService(stopIntent) }
        }
        if (wasActive) {
            _statusMessage.value = "Answers lock-screen mic stopped."
        }
    }

    fun switchActiveVoiceSection(
        context: Context,
        section: VoiceTargetSection,
        startMicNow: Boolean = false,
        navigateToSection: Boolean = true
    ) {
        val appCtx = context.applicationContext
        AppPreferencesManager.ensureInitialized(appCtx)
        AppPreferencesManager.setPreferredVoiceSection(appCtx, section)
        _activeMicSection.value = section

        if (navigateToSection) {
            val navTarget = if (section == VoiceTargetSection.ANSWERS) {
                VoiceRouteTarget.ANSWERS
            } else {
                VoiceRouteTarget.LIVE_SENSE
            }
            _pendingNavigationRequest.value = VoiceNavigationRequest(
                id = requestIdGenerator.getAndIncrement(),
                target = navTarget
            )
        }

        val shouldStart = startMicNow || _answerMicActive.value || _listeningState.value == ListeningState.LISTENING
        if (shouldStart && hasRecordAudioPermission(appCtx)) {
            when (section) {
                VoiceTargetSection.ANSWERS -> startAnswerSectionListening(appCtx)
                VoiceTargetSection.LIVE_SENSE -> startListening(appCtx)
            }
        } else if (AppPreferencesManager.wakeWordEnabled.value && _wakeStandbyActive.value) {
            // Refresh standby notification to reflect new target section
            startWakeWordStandby(appCtx, playStartCue = false)
        }
    }

    internal fun onAnswerListeningServiceStarted() {
        _answerMicActive.value = true
        _activeMicSection.value = VoiceTargetSection.ANSWERS
    }

    fun updateAnswerLiveTranscript(text: String) {
        _answerLiveTranscript.value = text
    }

    fun updateAnswerAudioRms(rms: Float) {
        _answerAudioRms.value = rms.coerceIn(0f, 10f)
    }

    fun consumePendingAnswerQuery(requestId: Long) {
        if (_pendingAnswerQuery.value?.id == requestId) {
            _pendingAnswerQuery.value = null
            pendingAnswerFallbackJob?.cancel()
            pendingAnswerFallbackJob = null
        }
    }

    fun consumePendingNavigation(requestId: Long) {
        if (_pendingNavigationRequest.value?.id == requestId) {
            _pendingNavigationRequest.value = null
        }
    }

    fun isDeviceLocked(context: Context): Boolean {
        val appCtx = context.applicationContext
        val keyguard = appCtx.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        val power = appCtx.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val keyguardLocked = runCatching { keyguard?.isKeyguardLocked == true }.getOrDefault(false)
        val screenOff = runCatching { power?.isInteractive == false }.getOrDefault(false)
        return keyguardLocked || screenOff
    }

    @Suppress("DEPRECATION")
    fun wakeScreenIfLocked(context: Context) {
        if (!AppPreferencesManager.lockScreenAccessEnabled.value) return
        val appCtx = context.applicationContext
        runCatching {
            val power = appCtx.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
            if (!power.isInteractive) {
                val wakeLock = power.newWakeLock(
                    PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP,
                    "DoubtSense:LockScreenWake"
                )
                wakeLock.acquire(4_000L)
            }
        }
    }

    fun startWakeWordStandby(context: Context, playStartCue: Boolean = true) {
        val appCtx = context.applicationContext
        initRepository(appCtx)
        AppPreferencesManager.ensureInitialized(appCtx)
        if (!hasRecordAudioPermission(appCtx)) {
            _wakeStandbyActive.value = false
            return
        }
        val wasActive = _wakeStandbyActive.value
        _wakeStandbyActive.value = true
        _activeMicSection.value = AppPreferencesManager.preferredVoiceSection.value
        AppPreferencesManager.setActiveListeningSessionMode(appCtx, ActiveListeningSessionMode.WAKE_STANDBY)
        if (!wasActive && playStartCue) {
            WakeSoundEffectPlayer.playStartListeningCue(appCtx)
        }
        val serviceIntent = Intent(appCtx, DoubtSenseListeningService::class.java).apply {
            action = DoubtSenseListeningService.ACTION_START_WAKE_STANDBY
        }
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                appCtx.startForegroundService(serviceIntent)
            } else {
                appCtx.startService(serviceIntent)
            }
        }
        val nick = AppPreferencesManager.wakeNickname.value
        val section = AppPreferencesManager.preferredVoiceSection.value.label
        _statusMessage.value = "Wake standby ($section) active — say \"$nick\" anytime to turn on DoubtSense."
    }

    fun stopWakeWordStandby(context: Context, playStopCue: Boolean = true) {
        val appCtx = context.applicationContext
        val wasActive = _wakeStandbyActive.value
        _wakeStandbyActive.value = false
        if (wasActive && playStopCue) {
            WakeSoundEffectPlayer.playStopListeningCue(appCtx)
        }
        if (!_answerMicActive.value && _listeningState.value == ListeningState.IDLE) {
            AppPreferencesManager.setActiveListeningSessionMode(appCtx, ActiveListeningSessionMode.NONE)
            val serviceIntent = Intent(appCtx, DoubtSenseListeningService::class.java).apply {
                action = DoubtSenseListeningService.ACTION_STOP_WAKE_STANDBY
            }
            runCatching { appCtx.startService(serviceIntent) }
        }
        if (wasActive) {
            _statusMessage.value = "Wake-word standby stopped."
        }
    }

    fun dismissWakeActivationBanner() {
        _wakeActivationBanner.value = null
    }

    fun resetWakeCooldownForTesting() {
        lastWakeTriggerAtMillis = 0L
    }

    internal fun setWakeStandbyActiveFromService(active: Boolean) {
        _wakeStandbyActive.value = active
    }

    internal fun onLiveSenseStickyRestored(context: Context) {
        val appCtx = context.applicationContext
        AppPreferencesManager.ensureInitialized(appCtx)
        initRepository(appCtx)
        _answerMicActive.value = false
        _activeMicSection.value = VoiceTargetSection.LIVE_SENSE
        _listeningState.value = ListeningState.LISTENING
        _statusMessage.value = "Live Sense foreground listening active — works when minimized or locked."
    }

    internal fun onNotificationStoppedByService(context: Context) {
        val appCtx = context.applicationContext
        AppPreferencesManager.setActiveListeningSessionMode(appCtx, ActiveListeningSessionMode.NONE)
        _wakeStandbyActive.value = false
        _answerMicActive.value = false
        _answerLiveTranscript.value = ""
        _answerAudioRms.value = 0f
        _listeningState.value = ListeningState.IDLE
        _audioRms.value = 0f
        updateUncertainty(0f, "Microphone Idle")
        finalizeCurrentSession(appCtx)
        _statusMessage.value = "Listening stopped."
    }

    internal fun onWakeStandbyStickyRestored(context: Context) {
        val appCtx = context.applicationContext
        AppPreferencesManager.ensureInitialized(appCtx)
        initRepository(appCtx)
        _wakeStandbyActive.value = true
        _activeMicSection.value = AppPreferencesManager.preferredVoiceSection.value
        val nick = AppPreferencesManager.wakeNickname.value
        val section = AppPreferencesManager.preferredVoiceSection.value.label
        _statusMessage.value = "Wake standby ($section) active — say \"$nick\" anytime."
    }

    internal fun onTaskRemovedKeepStandby(context: Context) {
        val appCtx = context.applicationContext
        uiInForeground = false
        if (AppPreferencesManager.wakeWordEnabled.value && hasRecordAudioPermission(appCtx)) {
            _wakeStandbyActive.value = true
        }
    }

    fun resumeWakeStandbyAfterBoot(context: Context): Boolean {
        val appCtx = context.applicationContext
        AppPreferencesManager.ensureInitialized(appCtx)
        initRepository(appCtx)
        if (!AppPreferencesManager.wakeWordEnabled.value || !hasRecordAudioPermission(appCtx)) {
            return false
        }
        val started = runCatching {
            val serviceIntent = Intent(appCtx, DoubtSenseListeningService::class.java).apply {
                action = DoubtSenseListeningService.ACTION_START_WAKE_STANDBY
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                appCtx.startForegroundService(serviceIntent)
            } else {
                appCtx.startService(serviceIntent)
            }
            true
        }.getOrDefault(false)

        return if (started) {
            _wakeStandbyActive.value = true
            _activeMicSection.value = AppPreferencesManager.preferredVoiceSection.value
            true
        } else {
            _wakeStandbyActive.value = false
            NotificationHelper.showWakeResumePromptNotification(
                context = appCtx,
                nickname = AppPreferencesManager.wakeNickname.value
            )
            false
        }
    }

    internal fun startServiceWakeFollowUp(context: Context, section: VoiceTargetSection) {
        val appCtx = context.applicationContext
        initRepository(appCtx)
        val serviceIntent = Intent(appCtx, DoubtSenseListeningService::class.java).apply {
            action = DoubtSenseListeningService.ACTION_START_WAKE_FOLLOWUP
            putExtra(DoubtSenseListeningService.EXTRA_TARGET_SECTION, section.name)
        }
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                appCtx.startForegroundService(serviceIntent)
            } else {
                appCtx.startService(serviceIntent)
            }
        }.onFailure { err ->
            Log.w(TAG, "Follow-up FGS start fell back to in-process capture: ${err.message}")
            startChatVoiceInput(appCtx, forWakeFollowUp = true)
        }
    }

    internal fun handleWakeFollowUpUtterance(
        utterance: String,
        context: Context,
        section: VoiceTargetSection = AppPreferencesManager.preferredVoiceSection.value
    ): Boolean {
        val appCtx = context.applicationContext
        AppPreferencesManager.ensureInitialized(appCtx)
        val raw = utterance.trim()
        if (raw.isBlank()) return false

        val afterWakeStrip = if (AppPreferencesManager.wakeWordEnabled.value) {
            val match = AppPreferencesManager.detectConfiguredWake(raw)
            if (match.matched) match.inlineCommand else raw
        } else {
            raw
        }
        val cleaned = WakeWordDetector.stripBareWakeFiller(afterWakeStrip)
        if (cleaned.isBlank()) {
            _statusMessage.value = "Awakened — go ahead and ask your doubt aloud..."
            return false
        }

        val cmd = VoiceCommandProcessor.parseCommand(cleaned)
        if (cmd != null) {
            executeVoiceCommand(cmd, appCtx, fromWakeWord = true)
            return true
        }

        if (section == VoiceTargetSection.ANSWERS) {
            onAnswerSectionUtteranceFinalized(cleaned, appCtx)
        } else {
            onUtteranceFinalized(cleaned, appCtx, isExplicitQuery = true)
        }
        return true
    }

    internal fun onWakePausedByService(context: Context? = null) {
        val wasActive = _wakeStandbyActive.value || _answerMicActive.value
        _wakeStandbyActive.value = false
        _answerMicActive.value = false
        _answerLiveTranscript.value = ""
        _answerAudioRms.value = 0f
        if (wasActive) {
            WakeSoundEffectPlayer.playStopListeningCue(context)
        }
    }

    internal fun onWakeResumedByService(context: Context? = null, section: VoiceTargetSection? = null) {
        val wasWake = _wakeStandbyActive.value
        val wasAnswer = _answerMicActive.value
        if (section == VoiceTargetSection.ANSWERS) {
            _answerMicActive.value = true
            _activeMicSection.value = VoiceTargetSection.ANSWERS
            if (!wasAnswer) {
                WakeSoundEffectPlayer.playStartListeningCue(context)
            }
        } else {
            _wakeStandbyActive.value = true
            if (!wasWake) {
                WakeSoundEffectPlayer.playStartListeningCue(context)
            }
        }
    }

    internal fun onListeningServiceDestroyed(context: Context? = null) {
        val wasActive = _wakeStandbyActive.value || _answerMicActive.value
        _wakeStandbyActive.value = false
        _answerMicActive.value = false
        _answerLiveTranscript.value = ""
        _answerAudioRms.value = 0f
        if (wasActive) {
            WakeSoundEffectPlayer.playStopListeningCue(context)
        }
    }

    internal fun pauseWakeServiceForMicHandoff(context: Context) {
        val appCtx = context.applicationContext
        resumeWakeStandbyJob?.cancel()
        serviceMicHandoffHook?.invoke()
        val serviceIntent = Intent(appCtx, DoubtSenseListeningService::class.java).apply {
            action = DoubtSenseListeningService.ACTION_PAUSE_SILENT
        }
        runCatching { appCtx.startService(serviceIntent) }
    }

    internal fun resumeWakeStandbyIfIdle(context: Context?) {
        val appCtx = context?.applicationContext ?: return
        resumeWakeStandbyJob?.cancel()
        fun shouldResumeNow(): Boolean {
            val hasActiveSession = _listeningState.value == ListeningState.LISTENING ||
                (AppPreferencesManager.wakeWordEnabled.value && _wakeStandbyActive.value) ||
                _answerMicActive.value
            return hasActiveSession &&
                !_isAnalyzing.value &&
                !_handsFreeVoiceMode.value &&
                _chatVoiceInputState.value !is ChatVoiceInputState.Recording &&
                _chatVoiceInputState.value !is ChatVoiceInputState.Transcribing &&
                hasRecordAudioPermission(appCtx)
        }
        fun dispatchResume() {
            if (shouldResumeNow()) {
                val serviceIntent = Intent(appCtx, DoubtSenseListeningService::class.java).apply {
                    action = DoubtSenseListeningService.ACTION_RESUME_SILENT
                }
                runCatching { appCtx.startService(serviceIntent) }
            }
        }
        if (TtsManager.isSpeaking.value || TtsManager.isPaused.value) {
            resumeWakeStandbyJob = scope.launch {
                var waits = 0
                while ((TtsManager.isSpeaking.value || TtsManager.isPaused.value) && waits < 120) {
                    delay(350L)
                    waits++
                }
                dispatchResume()
            }
        } else {
            dispatchResume()
        }
    }

    /**
     * Checks a spoken transcript against the user's configured app nickname.
     * Returns true if the wake nickname matched and activation was dispatched.
     */
    fun checkAndHandleWakeUtterance(
        utterance: String,
        context: Context,
        isPartial: Boolean = false
    ): Boolean {
        return checkAndHandleWakeUtteranceCandidates(
            candidates = listOf(utterance),
            context = context,
            isPartial = isPartial
        )
    }

    /**
     * Evaluates all SpeechRecognizer hypotheses against the configured app nickname.
     * Returns true if any hypothesis matched and activation was dispatched.
     */
    fun checkAndHandleWakeUtteranceCandidates(
        candidates: List<String>,
        context: Context,
        isPartial: Boolean = false
    ): Boolean {
        if (!AppPreferencesManager.wakeWordEnabled.value) return false
        val cleanCandidates = candidates.map { it.trim() }.filter { it.isNotBlank() }
        if (cleanCandidates.isEmpty()) return false
        val policy = refreshWakePowerPolicy(context)
        if (isPartial && !policy.scanPartialResults) {
            return false
        }
        val match = AppPreferencesManager.detectConfiguredWakeInCandidates(
            candidates = cleanCandidates,
            sensitivity = policy.effectiveSensitivity
        ) ?: return false

        // For partial streaming speech, only fast-trigger when the user spoke the bare wake phrase;
        // if they are continuing into a full question ("Hey Nova, why does..."), wait for final results.
        if (isPartial && match.inlineCommand.isNotBlank()) {
            return false
        }

        val now = System.currentTimeMillis()
        lastSpeechActivityMillis = now
        if (now - lastWakeTriggerAtMillis < 2500L) {
            return true
        }
        lastWakeTriggerAtMillis = now
        onWakeNicknameTriggered(context, match)
        return true
    }

    /**
     * Triggers wake activation for a spoken phrase (or defaults to "Hey <configuredNickname>").
     */
    fun triggerWakeByNickname(context: Context, spokenPhrase: String? = null): WakeWordMatch {
        AppPreferencesManager.ensureInitialized(context)
        val nickname = AppPreferencesManager.wakeNickname.value
        val phrase = spokenPhrase?.takeIf { it.isNotBlank() } ?: "Hey $nickname"
        val match = AppPreferencesManager.detectConfiguredWake(phrase).let { detected ->
            if (detected.matched) detected
            else WakeWordMatch(matched = true, nicknameUsed = nickname, inlineCommand = "", rawTranscript = phrase)
        }
        lastWakeTriggerAtMillis = System.currentTimeMillis()
        onWakeNicknameTriggered(context, match)
        return match
    }

    fun onWakeNicknameTriggered(context: Context, match: WakeWordMatch) {
        val appCtx = context.applicationContext
        AppPreferencesManager.ensureInitialized(appCtx)
        TtsManager.stop()
        WakeSoundEffectPlayer.playWakeActivatedCue(appCtx)

        val defaultSection = if (_answerMicActive.value) {
            VoiceTargetSection.ANSWERS
        } else {
            AppPreferencesManager.preferredVoiceSection.value
        }
        val resolution = resolveWakeInlineQueryAndSection(
            inlineRaw = match.inlineCommand,
            defaultSection = defaultSection
        )
        val targetSection = resolution.targetSection
        val resolvedQuery = resolution.query
        val parsedCommand = resolution.parsedCommand
        val rawCommandForLaunch = if (parsedCommand != null || resolvedQuery.isBlank()) {
            WakeWordDetector.stripBareWakeFiller(match.inlineCommand)
        } else {
            match.inlineCommand
        }

        val isSilentStopCommand = parsedCommand == VoiceCommand.STOP_LISTENING ||
            parsedCommand == VoiceCommand.STOP_SPEAKING
        val lockedOrScreenOff = isDeviceLocked(appCtx)
        val allowLockWake = AppPreferencesManager.lockScreenAccessEnabled.value
        if (!isSilentStopCommand && lockedOrScreenOff && allowLockWake) {
            wakeScreenIfLocked(appCtx)
        }

        val launchIntent = Intent(appCtx, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MainActivity.EXTRA_WAKE_WORD_TRIGGERED, true)
            putExtra(MainActivity.EXTRA_WAKE_NICKNAME, match.nicknameUsed)
            putExtra(MainActivity.EXTRA_WAKE_INLINE_QUERY, resolvedQuery)
            putExtra(MainActivity.EXTRA_WAKE_TARGET_SECTION, targetSection.name)
            putExtra(MainActivity.EXTRA_WAKE_FROM_LOCKED, lockedOrScreenOff)
        }

        // Bring DoubtSense to the foreground when permitted (including over lock screen when enabled)
        val shouldAttemptActivityLaunch = !isSilentStopCommand && (!lockedOrScreenOff || allowLockWake)
        val launchedViaPendingIntent = if (shouldAttemptActivityLaunch) {
            runCatching {
                @Suppress("DEPRECATION")
                val pendingIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    val options = ActivityOptions.makeBasic().apply {
                        setPendingIntentCreatorBackgroundActivityStartMode(
                            ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED
                        )
                    }
                    PendingIntent.getActivity(
                        appCtx,
                        NotificationHelper.NOTIFICATION_WAKE_WORD_ID,
                        launchIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                        options.toBundle()
                    )
                } else {
                    PendingIntent.getActivity(
                        appCtx,
                        NotificationHelper.NOTIFICATION_WAKE_WORD_ID,
                        launchIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    @Suppress("DEPRECATION")
                    val sendOptions = ActivityOptions.makeBasic().apply {
                        setPendingIntentBackgroundActivityStartMode(
                            ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED
                        )
                    }
                    pendingIntent.send(appCtx, 0, null, null, null, null, sendOptions.toBundle())
                } else {
                    pendingIntent.send()
                }
                true
            }.getOrDefault(false)
        } else {
            false
        }

        if (shouldAttemptActivityLaunch && !launchedViaPendingIntent) {
            runCatching { appCtx.startActivity(launchIntent) }
        }

        if (!isSilentStopCommand) {
            val notificationInlineSummary = resolvedQuery.ifBlank {
                parsedCommand?.description.orEmpty()
            }
            NotificationHelper.showWakeWordActivatedNotification(
                context = appCtx,
                nickname = match.nicknameUsed,
                inlineCommand = notificationInlineSummary,
                launchIntent = launchIntent,
                targetSection = targetSection,
                useFullScreenIntent = lockedOrScreenOff && allowLockWake
            )
        }

        handleWakeLaunchInApp(
            context = appCtx,
            inlineCommand = resolvedQuery,
            nickname = match.nicknameUsed,
            targetSection = targetSection,
            rawInlineCommand = rawCommandForLaunch,
            fromLockScreen = lockedOrScreenOff,
            forceSpeakAloud = resolution.speakAloudImmediately
        )
    }

    private fun schedulePendingAnswerFallbackIfUnconsumed(
        appCtx: Context,
        request: WakeAnswerQueryRequest
    ) {
        pendingAnswerFallbackJob?.cancel()
        pendingAnswerFallbackJob = scope.launch {
            delay(1_200L)
            if (_pendingAnswerQuery.value?.id != request.id) return@launch
            _pendingAnswerQuery.value = null
            try {
                val mergedContext = _conversationHistory.value.takeLast(4)
                val result = chatAnswerEngine.generateStreamingAnswer(
                    query = request.query,
                    conversationContext = mergedContext,
                    factCheckingMode = _factCheckingMode.value,
                    capturedViaVoice = request.capturedViaVoice,
                    responseLanguage = AppPreferencesManager.aiResponseLanguage.value,
                    explanationDepth = AppPreferencesManager.explanationDepth.value,
                    aiPersonaPrompt = AppPreferencesManager.activePersonaInstruction(),
                    onPartialText = {}
                )
                val (rowId, savedItem) = withContext(Dispatchers.IO) {
                    val repo = getRepository(appCtx)
                    val sessionId = repo.saveSession(
                        ConversationSession(
                            startTime = result.timestamp,
                            endTime = System.currentTimeMillis(),
                            title = result.topic,
                            category = result.subject,
                            customTag = result.customTag,
                            transcriptJson = ConversationSession.encodeTranscriptTurns(
                                listOf("Question: ${result.query}", "Answer: ${result.quickAnswer}")
                            ),
                            transcriptPreview = result.query,
                            averageDoubtIntensity = result.confidence,
                            peakDoubtIntensity = result.confidence,
                            doubtCount = 1,
                            summary = result.quickAnswer.take(120)
                        )
                    )
                    val item = result.toDoubtItem(conversationalContext = "Wake Voice Query")
                        .copy(sessionId = sessionId)
                    val insertedId = repo.saveDoubt(item)
                    val saved = item.copy(id = insertedId)
                    OfflineResponseCache.cacheResult(appCtx, result.copy(doubtId = insertedId))
                    insertedId to saved
                }
                _latestDetectedDoubt.value = savedItem
                _statusMessage.value = "Answered \"${savedItem.topic}\": ${savedItem.quickAnswer}"
                val locked = isDeviceLocked(appCtx)
                val isMinimizedOrLocked = locked || !uiInForeground
                if (AppPreferencesManager.notifySummaries.value) {
                    if (isMinimizedOrLocked) {
                        NotificationHelper.showLockScreenDoubtPromptNotification(
                            context = appCtx,
                            doubtId = rowId,
                            topic = savedItem.topic,
                            quickAnswer = savedItem.quickAnswer,
                            doubtSnippet = savedItem.doubtSnippet,
                            isDeviceLocked = locked
                        )
                    } else {
                        NotificationHelper.showDoubtAnswerNotification(
                            context = appCtx,
                            doubtId = rowId,
                            topic = savedItem.topic,
                            quickAnswer = savedItem.quickAnswer,
                            doubtSnippet = savedItem.doubtSnippet
                        )
                    }
                }
                VibrationHelper.vibrateDoubtDetected(appCtx)
                if (request.forceSpeakAloud || (!isMinimizedOrLocked && _autoReadAloud.value)) {
                    TtsManager.speakAnswer(
                        appCtx,
                        "${savedItem.topic}. ${savedItem.quickAnswer}",
                        rowId
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Background fallback AnswerEngine query failed", e)
                _statusMessage.value = "Could not answer voice question: ${e.localizedMessage ?: "Error"}"
            } finally {
                if ((AppPreferencesManager.wakeWordEnabled.value && _wakeStandbyActive.value) ||
                    _answerMicActive.value ||
                    _listeningState.value == ListeningState.LISTENING
                ) {
                    resumeWakeStandbyIfIdle(appCtx)
                }
            }
        }
    }

    fun handleWakeLaunchInApp(
        context: Context,
        inlineCommand: String,
        nickname: String,
        targetSection: VoiceTargetSection = AppPreferencesManager.preferredVoiceSection.value,
        rawInlineCommand: String = inlineCommand,
        fromLockScreen: Boolean = isDeviceLocked(context),
        forceSpeakAloud: Boolean = false
    ) {
        val appCtx = context.applicationContext
        val cleanNick = nickname.ifBlank { AppPreferencesManager.wakeNickname.value }
        val cleanCommand = WakeWordDetector.stripBareWakeFiller(inlineCommand)

        // Execute voice commands & spoken comments when called with the nickname (e.g. "Hey Nova, dark mode" or "Hey Nova, switch on")
        val directCmd = VoiceCommandProcessor.parseCommand(rawInlineCommand.trim())
        if (directCmd != null &&
            directCmd != VoiceCommand.OPEN_ANSWERS &&
            directCmd != VoiceCommand.OPEN_LIVE_SENSE
        ) {
            val resolvedCmdSection = if (directCmd == VoiceCommand.SWITCH_ON_APP) {
                AppPreferencesManager.preferredVoiceSection.value
            } else {
                targetSection
            }
            _wakeActivationBanner.value = WakeActivationState(
                nickname = cleanNick,
                inlineCommand = rawInlineCommand.trim(),
                targetSection = resolvedCmdSection,
                fromLockScreen = fromLockScreen
            )
            executeVoiceCommand(directCmd, appCtx, fromWakeWord = true)
            return
        }

        if (directCmd == VoiceCommand.OPEN_ANSWERS || targetSection == VoiceTargetSection.ANSWERS) {
            AppPreferencesManager.setPreferredVoiceSection(appCtx, VoiceTargetSection.ANSWERS)
            _activeMicSection.value = VoiceTargetSection.ANSWERS
        } else if (directCmd == VoiceCommand.OPEN_LIVE_SENSE) {
            AppPreferencesManager.setPreferredVoiceSection(appCtx, VoiceTargetSection.LIVE_SENSE)
            _activeMicSection.value = VoiceTargetSection.LIVE_SENSE
        }

        val resolvedSection = if (directCmd == VoiceCommand.OPEN_ANSWERS || targetSection == VoiceTargetSection.ANSWERS) {
            VoiceTargetSection.ANSWERS
        } else {
            VoiceTargetSection.LIVE_SENSE
        }

        _wakeActivationBanner.value = WakeActivationState(
            nickname = cleanNick,
            inlineCommand = cleanCommand,
            targetSection = resolvedSection,
            fromLockScreen = fromLockScreen
        )

        _pendingNavigationRequest.value = VoiceNavigationRequest(
            id = requestIdGenerator.getAndIncrement(),
            target = if (resolvedSection == VoiceTargetSection.ANSWERS) {
                VoiceRouteTarget.ANSWERS
            } else {
                VoiceRouteTarget.LIVE_SENSE
            }
        )

        if (resolvedSection == VoiceTargetSection.ANSWERS) {
            if (cleanCommand.isNotBlank()) {
                if (_wakeStandbyActive.value) {
                    pauseWakeServiceForMicHandoff(appCtx)
                }
                _statusMessage.value = "Awakened \"$cleanNick\" in Answers • Asking: \"$cleanCommand\""
                val req = WakeAnswerQueryRequest(
                    id = requestIdGenerator.getAndIncrement(),
                    query = cleanCommand,
                    capturedViaVoice = true,
                    fromWakeWord = true,
                    fromLockScreen = fromLockScreen,
                    forceSpeakAloud = forceSpeakAloud
                )
                _pendingAnswerQuery.value = req
                schedulePendingAnswerFallbackIfUnconsumed(appCtx, req)
            } else {
                _statusMessage.value = "Awakened \"$cleanNick\" in Answers — listening for your doubt..."
                if ((directCmd == VoiceCommand.OPEN_ANSWERS || AppPreferencesManager.wakeWordAutoLaunchVoice.value) &&
                    hasRecordAudioPermission(appCtx)
                ) {
                    startAnswerSectionListening(appCtx, playStartCue = false)
                }
            }
        } else {
            if (directCmd == VoiceCommand.OPEN_LIVE_SENSE) {
                switchActiveVoiceSection(appCtx, VoiceTargetSection.LIVE_SENSE, startMicNow = true)
                _statusMessage.value = "Switched on Live Sense via \"$cleanNick\""
            } else if (cleanCommand.isNotBlank()) {
                if (_wakeStandbyActive.value) {
                    pauseWakeServiceForMicHandoff(appCtx)
                }
                _statusMessage.value = "Awakened by \"$cleanNick\" • Answering: \"$cleanCommand\""
                onUtteranceFinalized(
                    utterance = cleanCommand,
                    context = appCtx,
                    isExplicitQuery = true,
                    forceSpeakAloud = forceSpeakAloud
                )
            } else {
                _statusMessage.value = "Awakened by \"$cleanNick\" — listening for your question..."
                if (AppPreferencesManager.wakeWordAutoLaunchVoice.value && hasRecordAudioPermission(appCtx)) {
                    val useHeadlessServiceCapture = (fromLockScreen && AppPreferencesManager.lockScreenAccessEnabled.value) ||
                        (!uiInForeground && _wakeStandbyActive.value)
                    if (useHeadlessServiceCapture) {
                        startServiceWakeFollowUp(appCtx, resolvedSection)
                    } else {
                        pauseWakeServiceForMicHandoff(appCtx)
                        startChatVoiceInput(appCtx, forWakeFollowUp = true)
                    }
                }
            }
        }
    }

    fun onAnswerSectionUtteranceFinalized(
        utterance: String,
        context: Context,
        forceSpeakAloud: Boolean = false
    ) {
        val rawClean = utterance.trim()
        if (rawClean.isBlank()) return
        val appCtx = context.applicationContext

        val clean = run {
            val wakeMatch = AppPreferencesManager.detectConfiguredWake(rawClean)
            if (wakeMatch.matched) {
                val stripped = WakeWordDetector.stripBareWakeFiller(wakeMatch.inlineCommand)
                if (stripped.isBlank()) {
                    _statusMessage.value = "Listening in Answers — speak your doubt aloud..."
                    return
                }
                stripped
            } else {
                WakeWordDetector.stripBareWakeFiller(rawClean).ifBlank { return }
            }
        }

        val directive = VoiceCommandProcessor.parseSectionQueryDirective(clean)
        if (directive != null) {
            if (directive.section == VoiceTargetSection.LIVE_SENSE) {
                switchActiveVoiceSection(appCtx, VoiceTargetSection.LIVE_SENSE, startMicNow = true)
                onUtteranceFinalized(
                    utterance = directive.query,
                    context = appCtx,
                    isExplicitQuery = true,
                    forceSpeakAloud = directive.speakAloudImmediately || forceSpeakAloud
                )
            } else {
                val req = WakeAnswerQueryRequest(
                    id = requestIdGenerator.getAndIncrement(),
                    query = directive.query,
                    capturedViaVoice = true,
                    fromWakeWord = false,
                    fromLockScreen = isDeviceLocked(appCtx),
                    forceSpeakAloud = directive.speakAloudImmediately || forceSpeakAloud
                )
                _pendingAnswerQuery.value = req
                schedulePendingAnswerFallbackIfUnconsumed(appCtx, req)
            }
            return
        }

        val cmd = VoiceCommandProcessor.parseCommand(clean)
        if (cmd != null && executeVoiceCommand(cmd, appCtx, fromWakeWord = false)) {
            return
        }

        val locked = isDeviceLocked(appCtx)
        if (locked && AppPreferencesManager.lockScreenAccessEnabled.value) {
            wakeScreenIfLocked(appCtx)
            val launchIntent = Intent(appCtx, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(MainActivity.EXTRA_WAKE_WORD_TRIGGERED, true)
                putExtra(MainActivity.EXTRA_WAKE_TARGET_SECTION, VoiceTargetSection.ANSWERS.name)
                putExtra(MainActivity.EXTRA_WAKE_INLINE_QUERY, clean)
                putExtra(MainActivity.EXTRA_WAKE_FROM_LOCKED, true)
            }
            runCatching { appCtx.startActivity(launchIntent) }
        }

        val req = WakeAnswerQueryRequest(
            id = requestIdGenerator.getAndIncrement(),
            query = clean,
            capturedViaVoice = true,
            fromWakeWord = false,
            fromLockScreen = locked,
            forceSpeakAloud = forceSpeakAloud
        )
        _pendingAnswerQuery.value = req
        schedulePendingAnswerFallbackIfUnconsumed(appCtx, req)
    }

    fun executeVoiceCommand(
        command: VoiceCommand,
        context: Context,
        fromWakeWord: Boolean = false
    ): Boolean {
        val appCtx = context.applicationContext
        AppPreferencesManager.ensureInitialized(appCtx)
        when (command) {
            VoiceCommand.SWITCH_TO_DARK_MODE -> AppPreferencesManager.setThemeMode(appCtx, ThemeMode.DARK)
            VoiceCommand.SWITCH_TO_LIGHT_MODE -> AppPreferencesManager.setThemeMode(appCtx, ThemeMode.LIGHT)
            VoiceCommand.SWITCH_TO_HIGH_CONTRAST -> AppPreferencesManager.setThemeMode(appCtx, ThemeMode.HIGH_CONTRAST)
            VoiceCommand.CLEAR_LIST -> clearTranscript()
            VoiceCommand.EXPORT_HISTORY -> {
                _statusMessage.value = "Exporting conversation & doubt history..."
                scope.launch(Dispatchers.IO) {
                    val repo = getRepository(appCtx)
                    val dbSessions = repo.getAllSessionsOnce()
                    val dbDoubts = repo.getAllDoubtsOnce()
                    val exportSessions = dbSessions.ifEmpty {
                        listOfNotNull(getLiveSessionAnalysisSnapshot())
                    }
                    val exportDoubts = dbDoubts.ifEmpty {
                        listOfNotNull(_latestDetectedDoubt.value)
                    }
                    withContext(Dispatchers.Main) {
                        if (exportSessions.isNotEmpty() || exportDoubts.isNotEmpty()) {
                            ShareHelper.exportHistoryWithSessionAnalysis(
                                context = appCtx,
                                sessions = exportSessions,
                                doubts = exportDoubts,
                                format = ExportDocumentFormat.PDF
                            )
                            _statusMessage.value = "Exported ${exportSessions.size} session(s) and ${exportDoubts.size} doubt(s)"
                        } else {
                            _statusMessage.value = "No saved history to export yet"
                        }
                    }
                }
                return true
            }
            VoiceCommand.SWITCH_ON_APP -> {
                val target = AppPreferencesManager.preferredVoiceSection.value
                switchActiveVoiceSection(appCtx, target, startMicNow = true)
            }
            VoiceCommand.OPEN_LIVE_SENSE -> switchActiveVoiceSection(appCtx, VoiceTargetSection.LIVE_SENSE, startMicNow = true)
            VoiceCommand.OPEN_ANSWERS -> switchActiveVoiceSection(appCtx, VoiceTargetSection.ANSWERS, startMicNow = true)
            VoiceCommand.OPEN_HISTORY -> {
                _pendingNavigationRequest.value = VoiceNavigationRequest(
                    id = requestIdGenerator.getAndIncrement(),
                    target = VoiceRouteTarget.HISTORY
                )
            }
            VoiceCommand.OPEN_SETTINGS -> {
                _pendingNavigationRequest.value = VoiceNavigationRequest(
                    id = requestIdGenerator.getAndIncrement(),
                    target = VoiceRouteTarget.SETTINGS
                )
            }
            VoiceCommand.STOP_LISTENING -> {
                if (_answerMicActive.value) {
                    stopAnswerSectionListening(appCtx)
                } else if (_listeningState.value != ListeningState.IDLE) {
                    stopListening(appCtx)
                } else {
                    stopWakeWordStandby(appCtx)
                }
            }
            VoiceCommand.READ_LAST_ANSWER -> {
                val currentLatest = _latestDetectedDoubt.value
                if (currentLatest != null) {
                    TtsManager.speakAnswer(
                        appCtx,
                        "${currentLatest.topic}. ${currentLatest.quickAnswer}",
                        currentLatest.id
                    )
                    _statusMessage.value = "Reading aloud: ${currentLatest.topic}"
                } else {
                    scope.launch(Dispatchers.IO) {
                        val savedLatest = runCatching { getRepository(appCtx).getAllDoubtsOnce().firstOrNull() }.getOrNull()
                        withContext(Dispatchers.Main) {
                            if (savedLatest != null) {
                                _latestDetectedDoubt.value = savedLatest
                                TtsManager.speakAnswer(
                                    appCtx,
                                    "${savedLatest.topic}. ${savedLatest.quickAnswer}",
                                    savedLatest.id
                                )
                                _statusMessage.value = "Reading aloud: ${savedLatest.topic}"
                            } else {
                                _statusMessage.value = "No saved doubt answer available to read aloud yet."
                            }
                        }
                    }
                    return true
                }
            }
            VoiceCommand.STOP_SPEAKING -> {
                TtsManager.stop()
            }
            VoiceCommand.ENABLE_AUTO_READ -> {
                setAutoReadAloud(true)
            }
            VoiceCommand.DISABLE_AUTO_READ -> {
                setAutoReadAloud(false)
                TtsManager.stop()
            }
            VoiceCommand.ENABLE_FACT_CHECK -> {
                setFactCheckingMode(true)
            }
            VoiceCommand.DISABLE_FACT_CHECK -> {
                setFactCheckingMode(false)
            }
            VoiceCommand.MODE_PERSONAL -> {
                selectOperatingMode(appCtx, OperatingMode.PERSONAL_LEARNING)
            }
            VoiceCommand.MODE_UNIVERSAL -> {
                selectOperatingMode(appCtx, OperatingMode.UNIVERSAL_CONVERSATION)
            }
            VoiceCommand.MODE_CLASSROOM -> {
                selectOperatingMode(appCtx, OperatingMode.CLASSROOM_INTELLIGENCE)
            }
            VoiceCommand.SENSITIVITY_HIGH -> {
                AppPreferencesManager.setSpeechSensitivityPreset(appCtx, SpeechSensitivityPreset.HIGH)
                refreshWakePowerPolicy(appCtx)
            }
            VoiceCommand.SENSITIVITY_BALANCED -> {
                AppPreferencesManager.setSpeechSensitivityPreset(appCtx, SpeechSensitivityPreset.BALANCED)
                refreshWakePowerPolicy(appCtx)
            }
            VoiceCommand.SENSITIVITY_FOCUSED -> {
                AppPreferencesManager.setSpeechSensitivityPreset(appCtx, SpeechSensitivityPreset.FOCUSED)
                refreshWakePowerPolicy(appCtx)
            }
        }
        if (command == VoiceCommand.SWITCH_ON_APP ||
            command == VoiceCommand.OPEN_LIVE_SENSE ||
            command == VoiceCommand.OPEN_ANSWERS
        ) {
            if (_listeningState.value == ListeningState.IDLE && !_answerMicActive.value) {
                return true
            }
        }
        _statusMessage.value = "Voice command executed: ${command.description}"
        return true
    }

    fun hasRecordAudioPermission(context: Context): Boolean {
        return ContextCompat.checkSelfPermission(
            context.applicationContext,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun refreshChatMicPermissionState(context: Context) {
        if (hasRecordAudioPermission(context) && _chatVoiceInputState.value is ChatVoiceInputState.PermissionDenied) {
            _chatVoiceInputState.value = ChatVoiceInputState.Idle
        }
    }

    fun onChatMicPermissionResult(
        granted: Boolean,
        shouldShowRationale: Boolean,
        context: Context,
        startImmediately: Boolean = true
    ) {
        chatCaptureAppContext = context.applicationContext
        if (granted) {
            _chatVoiceInputState.value = ChatVoiceInputState.Idle
            if (startImmediately) {
                startChatVoiceInput(context)
            }
        } else {
            _handsFreeVoiceMode.value = false
            val permanentlyDenied = !shouldShowRationale
            _chatVoiceInputState.value = ChatVoiceInputState.PermissionDenied(permanentlyDenied = permanentlyDenied)
            _statusMessage.value = if (permanentlyDenied) {
                "Microphone permission is turned off. Open App Settings to enable hands-free voice questions."
            } else {
                "Microphone permission is needed to record voice-to-text questions in chat."
            }
        }
    }

    fun dismissChatMicBanner() {
        val current = _chatVoiceInputState.value
        if (current is ChatVoiceInputState.PermissionDenied || current is ChatVoiceInputState.Error) {
            _chatVoiceInputState.value = ChatVoiceInputState.Idle
        }
    }

    fun setHandsFreeVoiceMode(enabled: Boolean, context: Context? = null) {
        _handsFreeVoiceMode.value = enabled
        val current = _chatVoiceInputState.value
        if (!enabled) {
            handsFreeRearmJob?.cancel()
            if (current is ChatVoiceInputState.Recording) {
                _chatVoiceInputState.value = current.copy(handsFreeContinuous = false)
            }
        } else {
            if (current is ChatVoiceInputState.Recording) {
                _chatVoiceInputState.value = current.copy(handsFreeContinuous = true)
            } else if (context != null && current !is ChatVoiceInputState.Transcribing) {
                startChatVoiceInput(context)
            }
        }
    }

    private fun getOrCreateChatVoiceCaptureManager(context: Context): LiveVoiceCaptureManager {
        val existing = chatVoiceCaptureManager
        if (existing != null) return existing
        return LiveVoiceCaptureManager(context.applicationContext, chatCaptureListener).also {
            chatVoiceCaptureManager = it
        }
    }

    fun startChatVoiceInput(context: Context, forWakeFollowUp: Boolean = false) {
        val appCtx = context.applicationContext
        chatCaptureAppContext = appCtx
        initRepository(appCtx)
        handsFreeRearmJob?.cancel()
        resumeWakeStandbyJob?.cancel()

        if (!hasRecordAudioPermission(appCtx)) {
            _handsFreeVoiceMode.value = false
            _chatVoiceInputState.value = ChatVoiceInputState.PermissionDenied(permanentlyDenied = false)
            return
        }

        TtsManager.stop()
        if (_listeningState.value == ListeningState.LISTENING) {
            pauseListening(appCtx)
        } else if (_wakeStandbyActive.value || AppPreferencesManager.wakeWordEnabled.value) {
            pauseWakeServiceForMicHandoff(appCtx)
        }

        getOrCreateChatVoiceCaptureManager(appCtx).startCapture(
            preferDirectAudio = false,
            autoStopOnSilence = true,
            forWakeFollowUp = forWakeFollowUp
        )
    }

    /**
     * Captures raw microphone audio via AudioRecord (16kHz PCM -> WAV) and sends the
     * recorded WAV payload to the speech-to-text API endpoint upon stop.
     */
    fun startDirectAudioRecording(context: Context) {
        val appCtx = context.applicationContext
        chatCaptureAppContext = appCtx
        initRepository(appCtx)
        handsFreeRearmJob?.cancel()
        resumeWakeStandbyJob?.cancel()

        if (!hasRecordAudioPermission(appCtx)) {
            _handsFreeVoiceMode.value = false
            _chatVoiceInputState.value = ChatVoiceInputState.PermissionDenied(permanentlyDenied = false)
            return
        }

        TtsManager.stop()
        if (_listeningState.value == ListeningState.LISTENING) {
            pauseListening(appCtx)
        } else if (_wakeStandbyActive.value || AppPreferencesManager.wakeWordEnabled.value) {
            pauseWakeServiceForMicHandoff(appCtx)
        }

        getOrCreateChatVoiceCaptureManager(appCtx).startCapture(
            preferDirectAudio = true,
            autoStopOnSilence = false
        )
    }

    fun stopChatVoiceInput() {
        handsFreeRearmJob?.cancel()
        val current = _chatVoiceInputState.value
        if (current is ChatVoiceInputState.Recording) {
            val manager = chatVoiceCaptureManager
            if (manager != null) {
                manager.stopCaptureAndSubmit()
            } else if (current.partialTranscript.isNotBlank()) {
                chatCaptureListener.onFinalTranscriptReady(current.partialTranscript)
            } else {
                _chatVoiceInputState.value = ChatVoiceInputState.Idle
                resumeWakeStandbyIfIdle(chatCaptureAppContext)
            }
        }
    }

    fun cancelChatVoiceInput() {
        handsFreeRearmJob?.cancel()
        chatTranscriptionJob?.cancel()
        chatVoiceCaptureManager?.cancelCapture()
        _chatVoiceInputState.value = ChatVoiceInputState.Idle
        _liveTranscript.value = ""
        _liveTranscriptHighlight.value = ChatTurnHighlightState.NEUTRAL
        _audioRms.value = 0f
        resumeWakeStandbyIfIdle(chatCaptureAppContext)
    }

    fun clearTranscript() {
        handsFreeRearmJob?.cancel()
        resumeWakeStandbyJob?.cancel()
        pendingAnswerFallbackJob?.cancel()
        pendingAnswerFallbackJob = null
        chatTranscriptionJob?.cancel()
        chatVoiceCaptureManager?.cancelCapture()
        _handsFreeVoiceMode.value = false
        _chatVoiceInputState.value = ChatVoiceInputState.Idle
        _liveTranscript.value = ""
        _conversationHistory.value = emptyList()
        _liveChatTurns.value = emptyList()
        _liveTranscriptHighlight.value = ChatTurnHighlightState.NEUTRAL
        _liveDoubtAlert.value = null
        _latestDetectedDoubt.value = null
        _latestClassification.value = null
        _latestLearningGap.value = null
        _latestAgentDecision.value = null
        _latestInterventionId.value = null
        _latestInterventionHelpful.value = null
        _activeUnderstandingPrompt.value = null
        _latestAssessmentEvaluation.value = null
        _threadDoubts.value = emptyList()
        _activeSessionId.value = null
        _pendingAnswerQuery.value = null
        _pendingNavigationRequest.value = null
        HybridDoubtClassifier.clearDeduplicationHistory()
        resetSessionMetrics()
        updateUncertainty(0f, "Idle / Clear")
    }

    suspend fun clearAllIntelligenceAndPrivacyData(context: Context) {
        val appCtx = context.applicationContext
        withContext(Dispatchers.IO) {
            val db = DoubtDatabase.getInstance(appCtx)
            db.classroomDao().clearAllAggregatedDoubts()
            db.classroomDao().clearAllClassroomSessions()
            db.assessmentDao().clearAllResults()
            db.interventionDao().clearAllInterventions()
            db.learningProfileDao().clearAllEvidence()
            db.learningProfileDao().clearAllMastery()
            OfflineResponseCache.clearCache(appCtx)
        }
        withContext(Dispatchers.Main) {
            _latestLearningGap.value = null
            _latestAgentDecision.value = null
            _latestInterventionId.value = null
            _latestInterventionHelpful.value = null
            _activeUnderstandingPrompt.value = null
            _latestAssessmentEvaluation.value = null
            _statusMessage.value = "Cleared classroom & personal learning analytics data."
        }
    }

    /**
     * Returns 3 targeted clarification questions for a given [DoubtItem], reusing cached
     * AI-generated questions from the thread when available.
     */
    fun getClarificationQuestionsForDoubt(doubt: DoubtItem): List<String> {
        _threadDoubts.value
            .firstOrNull { it.doubt.id == doubt.id && it.clarificationQuestions.size == 3 }
            ?.let { return it.clarificationQuestions }
        _liveDoubtAlert.value
            ?.takeIf { it.doubtId == doubt.id && it.clarificationQuestions.size == 3 }
            ?.let { return it.clarificationQuestions }
        val concepts = doubt.importantConcepts
            .split(",")
            .map { it.trim() }
            .filter { it.isNotBlank() }
        return ContextAnalysisService.buildThreeClarificationQuestions(
            topic = doubt.topic,
            subject = doubt.subject,
            query = doubt.doubtSnippet,
            intent = doubt.intent,
            importantConcepts = concepts,
            clarificationQuestion = doubt.clarificationQuestion,
            isAmbiguous = doubt.isAmbiguous
        )
    }

    /**
     * Immediately asks one of the AI-suggested clarification questions in the active chat thread
     * while preserving prior conversation context.
     */
    fun askClarificationQuestionInChat(
        question: String,
        sourceDoubt: DoubtItem? = _latestDetectedDoubt.value,
        context: Context
    ) {
        val cleanQuestion = question.trim()
        if (cleanQuestion.isBlank()) return
        if (_conversationHistory.value.isEmpty() && sourceDoubt != null && sourceDoubt.doubtSnippet.isNotBlank()) {
            val seed = sourceDoubt.doubtSnippet.trim()
            _conversationHistory.value = listOf(seed)
            val seedTurnId = turnIdGenerator.getAndIncrement()
            val seedSegments = DoubtSegmentHighlighter.extractFlaggedSegments(
                inputText = seed,
                doubtSnippet = sourceDoubt.doubtSnippet,
                keyConcepts = sourceDoubt.importantConcepts
            )
            val seedClarifications = getClarificationQuestionsForDoubt(sourceDoubt)
            _liveChatTurns.value = listOf(
                LiveChatTurn(
                    id = seedTurnId,
                    text = seed,
                    timestamp = sourceDoubt.timestamp,
                    uncertaintyScore = sourceDoubt.confidenceScore,
                    highlightState = if (sourceDoubt.isAmbiguous) {
                        ChatTurnHighlightState.AMBIGUOUS_DOUBT
                    } else {
                        ChatTurnHighlightState.DOUBT_CONFIRMED
                    },
                    doubtId = sourceDoubt.id,
                    doubtTopic = sourceDoubt.topic,
                    subject = sourceDoubt.subject,
                    flaggedSegments = seedSegments,
                    clarificationQuestions = seedClarifications
                )
            )
            if (_threadDoubts.value.none { it.doubt.id == sourceDoubt.id }) {
                _threadDoubts.value = listOf(
                    ThreadDoubtEntry(
                        indexInThread = 1,
                        doubt = sourceDoubt,
                        turnId = seedTurnId,
                        flaggedSegments = seedSegments,
                        clarificationQuestions = seedClarifications
                    )
                )
            }
        }
        onUtteranceFinalized(cleanQuestion, context, isExplicitQuery = true)
    }

    /**
     * Loads a synced/saved ConversationSession and its linked doubts back into the Live Sense
     * chat timeline so users can continue conversations seamlessly across devices.
     */
    fun restoreSessionIntoLiveChat(
        session: ConversationSession,
        sessionDoubts: List<DoubtItem>
    ) {
        val turns = session.getTranscriptTurns()
        _activeSessionId.value = session.id.takeIf { it > 0L }
        activeSessionStartTime = session.startTime.takeIf { it > 0L } ?: System.currentTimeMillis()
        sessionTitle = session.title.ifBlank { "Conversation Session" }
        sessionCategory = session.category.ifBlank { "General" }
        sessionDoubtCount = session.doubtCount.coerceAtLeast(sessionDoubts.size)
        sessionIntensitySamples.clear()
        if (session.averageDoubtIntensity > 0f) {
            sessionIntensitySamples.add(session.averageDoubtIntensity.coerceIn(0f, 1f))
        }
        if (session.peakDoubtIntensity > 0f) {
            sessionIntensitySamples.add(session.peakDoubtIntensity.coerceIn(0f, 1f))
        }

        val restoredThreadEntries = mutableListOf<ThreadDoubtEntry>()
        val seenDoubtIds = mutableSetOf<Long>()

        _conversationHistory.value = turns.takeLast(25)
        _liveChatTurns.value = turns.takeLast(25).map { text ->
            val matchedDoubt = sessionDoubts.firstOrNull { doubt ->
                doubt.doubtSnippet.equals(text, ignoreCase = true) ||
                    text.contains(doubt.doubtSnippet, ignoreCase = true)
            }
            val score = matchedDoubt?.confidenceScore ?: calculateRealtimeUncertainty(text)
            val highlight = when {
                matchedDoubt != null && matchedDoubt.isAmbiguous -> ChatTurnHighlightState.AMBIGUOUS_DOUBT
                matchedDoubt != null -> ChatTurnHighlightState.DOUBT_CONFIRMED
                score >= 0.45f -> ChatTurnHighlightState.UNCERTAIN_LIVE
                else -> ChatTurnHighlightState.NEUTRAL
            }
            val segments = if (matchedDoubt != null) {
                DoubtSegmentHighlighter.extractFlaggedSegments(
                    inputText = text,
                    doubtSnippet = matchedDoubt.doubtSnippet,
                    keyConcepts = matchedDoubt.importantConcepts
                )
            } else {
                emptyList()
            }
            val clarifications = if (matchedDoubt != null) {
                getClarificationQuestionsForDoubt(matchedDoubt)
            } else {
                emptyList()
            }
            val newTurnId = turnIdGenerator.getAndIncrement()
            if (matchedDoubt != null && seenDoubtIds.add(matchedDoubt.id)) {
                restoredThreadEntries.add(
                    ThreadDoubtEntry(
                        indexInThread = restoredThreadEntries.size + 1,
                        doubt = matchedDoubt,
                        turnId = newTurnId,
                        flaggedSegments = segments,
                        clarificationQuestions = clarifications
                    )
                )
            }
            LiveChatTurn(
                id = newTurnId,
                text = text,
                timestamp = matchedDoubt?.timestamp ?: session.endTime,
                uncertaintyScore = score,
                highlightState = highlight,
                doubtId = matchedDoubt?.id,
                doubtTopic = matchedDoubt?.topic,
                subject = matchedDoubt?.subject,
                flaggedSegments = segments,
                clarificationQuestions = clarifications
            )
        }

        sessionDoubts.sortedBy { it.timestamp }.forEach { doubt ->
            if (seenDoubtIds.add(doubt.id)) {
                restoredThreadEntries.add(
                    ThreadDoubtEntry(
                        indexInThread = restoredThreadEntries.size + 1,
                        doubt = doubt,
                        turnId = -1L,
                        flaggedSegments = DoubtSegmentHighlighter.extractFlaggedSegments(
                            inputText = doubt.doubtSnippet,
                            doubtSnippet = doubt.doubtSnippet,
                            keyConcepts = doubt.importantConcepts
                        ),
                        clarificationQuestions = getClarificationQuestionsForDoubt(doubt)
                    )
                )
            }
        }
        _threadDoubts.value = restoredThreadEntries

        val latest = sessionDoubts.maxByOrNull { it.timestamp }
        _latestDetectedDoubt.value = latest
        _liveDoubtAlert.value = null
        _statusMessage.value = "Loaded session \"${sessionTitle}\" (${turns.size} turns)"
    }

    /**
     * Builds a snapshot ConversationSession representing the active/recent live conversation
     * so live exports include full session analysis metrics (avg/peak intensity, duration, takeaway).
     */
    fun getLiveSessionAnalysisSnapshot(): ConversationSession? {
        val turns = _conversationHistory.value
        val latest = _latestDetectedDoubt.value
        if (turns.isEmpty() && latest == null && _activeSessionId.value == null) {
            return null
        }
        val now = System.currentTimeMillis()
        val avg = if (sessionIntensitySamples.isNotEmpty()) {
            sessionIntensitySamples.average().toFloat().coerceIn(0f, 1f)
        } else {
            latest?.confidenceScore ?: _uncertaintyIntensity.value.coerceIn(0f, 1f)
        }
        val peak = sessionIntensitySamples.maxOrNull()?.coerceIn(0f, 1f)
            ?: maxOf(avg, latest?.confidenceScore ?: 0f)
        return ConversationSession(
            id = _activeSessionId.value ?: 0L,
            startTime = activeSessionStartTime.takeIf { it > 0L } ?: (now - 60_000L),
            endTime = now,
            title = sessionTitle.ifBlank { latest?.topic ?: "Live Conversation Session" },
            category = sessionCategory.ifBlank { latest?.subject ?: "General" },
            customTag = latest?.customTag?.ifBlank { "Study" } ?: "Study",
            transcriptJson = ConversationSession.encodeTranscriptTurns(turns),
            transcriptPreview = turns.lastOrNull() ?: latest?.doubtSnippet.orEmpty(),
            averageDoubtIntensity = avg,
            peakDoubtIntensity = peak,
            doubtCount = sessionDoubtCount.coerceAtLeast(if (latest != null) 1 else 0),
            summary = latest?.notificationSummary.orEmpty()
        )
    }

    private fun finalizeCurrentSession(context: Context) {
        val currentId = _activeSessionId.value ?: return
        val turns = _conversationHistory.value
        scope.launch(Dispatchers.IO) {
            try {
                val repo = getRepository(context)
                val existing = repo.getSessionById(currentId)
                if (existing != null) {
                    val avg = if (sessionIntensitySamples.isNotEmpty()) {
                        sessionIntensitySamples.average().toFloat().coerceIn(0f, 1f)
                    } else existing.averageDoubtIntensity
                    val peak = sessionIntensitySamples.maxOrNull()?.coerceIn(0f, 1f) ?: existing.peakDoubtIntensity
                    repo.updateSession(
                        existing.copy(
                            endTime = System.currentTimeMillis(),
                            title = sessionTitle,
                            category = sessionCategory,
                            transcriptJson = ConversationSession.encodeTranscriptTurns(turns),
                            transcriptPreview = turns.lastOrNull() ?: existing.transcriptPreview,
                            averageDoubtIntensity = avg,
                            peakDoubtIntensity = peak,
                            doubtCount = sessionDoubtCount
                        )
                    )
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to finalize session", e)
            } finally {
                _activeSessionId.value = null
            }
        }
    }

    /**
     * Called when a speech utterance is finalized by the SpeechRecognizer or manual input.
     */
    fun onUtteranceFinalized(
        utterance: String,
        context: Context,
        isExplicitQuery: Boolean = false,
        forceSpeakAloud: Boolean = false
    ) {
        val cleanText = utterance.trim()
        if (cleanText.isBlank()) return

        if (activeSessionStartTime == 0L) {
            resetSessionMetrics()
        }

        val currentHistory = _conversationHistory.value.toMutableList()
        currentHistory.add(cleanText)
        if (currentHistory.size > 25) {
            currentHistory.removeAt(0)
        }
        _conversationHistory.value = currentHistory
        _liveTranscript.value = ""
        _liveTranscriptHighlight.value = ChatTurnHighlightState.NEUTRAL

        val utteranceIntensity = if (isExplicitQuery) {
            calculateRealtimeUncertainty(cleanText).coerceAtLeast(0.65f)
        } else {
            calculateRealtimeUncertainty(cleanText)
        }
        sessionIntensitySamples.add(utteranceIntensity)
        updateUncertainty(utteranceIntensity)

        val turnId = turnIdGenerator.getAndIncrement()
        val preliminaryState = if (isExplicitQuery || utteranceIntensity >= AppPreferencesManager.doubtHighlightThreshold()) {
            ChatTurnHighlightState.UNCERTAIN_LIVE
        } else {
            ChatTurnHighlightState.NEUTRAL
        }
        val updatedTurns = _liveChatTurns.value.toMutableList()
        updatedTurns.add(
            LiveChatTurn(
                id = turnId,
                text = cleanText,
                uncertaintyScore = utteranceIntensity,
                highlightState = preliminaryState
            )
        )
        if (updatedTurns.size > 25) {
            updatedTurns.removeAt(0)
        }
        _liveChatTurns.value = updatedTurns

        processSpeechForDoubt(cleanText, currentHistory, context, isExplicitQuery, turnId, forceSpeakAloud)
    }

    private fun updateChatTurnHighlight(
        turnId: Long,
        highlightState: ChatTurnHighlightState,
        uncertaintyScore: Float,
        doubtId: Long? = null,
        doubtTopic: String? = null,
        subject: String? = null,
        flaggedSegments: List<String> = emptyList(),
        clarificationQuestions: List<String> = emptyList()
    ) {
        _liveChatTurns.value = _liveChatTurns.value.map { turn ->
            if (turn.id == turnId) {
                turn.copy(
                    highlightState = highlightState,
                    uncertaintyScore = uncertaintyScore,
                    doubtId = doubtId,
                    doubtTopic = doubtTopic,
                    subject = subject,
                    flaggedSegments = flaggedSegments,
                    clarificationQuestions = clarificationQuestions
                )
            } else {
                turn
            }
        }
    }

    private fun processSpeechForDoubt(
        latestSpeech: String,
        contextTurns: List<String>,
        context: Context,
        isExplicitQuery: Boolean = false,
        turnId: Long = -1L,
        forceSpeakAloud: Boolean = false
    ) {
        scope.launch {
            _isAnalyzing.value = true
            val prevState = _listeningState.value
            _listeningState.value = ListeningState.PROCESSING
            _statusMessage.value = "Finding verified answer with Gemini AI & Google Search..."
            updateUncertainty(0.82f, "AI Analyzing Uncertainty...")

            try {
                val repo = getRepository(context)

                // Ensure an active Room ConversationSession exists for this live transcript
                var currentSessionId = _activeSessionId.value
                if (currentSessionId == null) {
                    val avg = if (sessionIntensitySamples.isNotEmpty()) {
                        sessionIntensitySamples.average().toFloat().coerceIn(0f, 1f)
                    } else 0.15f
                    val initialSession = ConversationSession(
                        startTime = activeSessionStartTime.takeIf { it > 0L } ?: System.currentTimeMillis(),
                        endTime = System.currentTimeMillis(),
                        title = sessionTitle,
                        category = sessionCategory,
                        transcriptJson = ConversationSession.encodeTranscriptTurns(contextTurns),
                        transcriptPreview = latestSpeech,
                        averageDoubtIntensity = avg,
                        peakDoubtIntensity = sessionIntensitySamples.maxOrNull() ?: avg,
                        doubtCount = sessionDoubtCount
                    )
                    currentSessionId = repo.saveSession(initialSession)
                    _activeSessionId.value = currentSessionId
                }

                if (!isExplicitQuery && HybridDoubtClassifier.isDuplicateFragment(latestSpeech)) {
                    if (turnId > 0L) {
                        updateChatTurnHighlight(
                            turnId = turnId,
                            highlightState = ChatTurnHighlightState.NEUTRAL,
                            uncertaintyScore = 0.1f
                        )
                    }
                    _statusMessage.value = "Skipped duplicate transcript fragment."
                    updateUncertainty(0.1f, "Duplicate Fragment Skipped")
                    return@launch
                }

                // Trigger ContextAnalysisService to analyze transcript segments for subjects, topics, and verified answer
                val result = contextAnalysisService.analyzeTranscriptSegment(
                    transcriptSegment = latestSpeech,
                    surroundingContext = contextTurns,
                    factCheckingMode = _factCheckingMode.value,
                    isExplicitDoubtQuery = isExplicitQuery,
                    responseLanguage = AppPreferencesManager.aiResponseLanguage.value,
                    explanationDepth = AppPreferencesManager.explanationDepth.value,
                    context = context
                )
                HybridDoubtClassifier.recordProcessedFragment(latestSpeech, wasDoubt = result.isDoubt)
                val resolvedClassification = result.classification ?: HybridDoubtClassifier.buildClassification(
                    segment = latestSpeech,
                    surroundingContext = contextTurns,
                    analysisResult = result,
                    isExplicitQuery = isExplicitQuery,
                    detectedLanguage = AppPreferencesManager.aiResponseLanguage.value
                )
                _latestClassification.value = resolvedClassification
                if (result.isDoubt) {
                    val intensity = result.confidence.coerceIn(0.65f, 0.98f)
                    sessionIntensitySamples.add(intensity)
                    sessionDoubtCount++
                    if (result.subject.isNotBlank()) {
                        sessionCategory = result.subject
                    }
                    if (result.topic.isNotBlank()) {
                        sessionTitle = result.topic
                    }

                    val doubtItem = result.toDoubtItem(contextTurns.takeLast(6).joinToString(" | "))
                        .copy(sessionId = currentSessionId)
                    val id = repo.saveDoubt(doubtItem)
                    val savedItem = doubtItem.copy(id = id)
                    OfflineResponseCache.cacheResult(context, AnswerEngineResult.fromDoubtItem(savedItem))

                    val db = DoubtDatabase.getInstance(context.applicationContext)
                    var detectedGap: LearningGapRecommendation? = null
                    if (OperatingModeController.getCapabilities().trackPersonalLearnerProfile) {
                        detectedGap = LearningGapDetector.recordDoubtAndDetectGap(
                            classification = resolvedClassification,
                            doubtId = id,
                            sessionId = currentSessionId,
                            conceptDao = db.conceptDao(),
                            learningProfileDao = db.learningProfileDao()
                        )
                        if (detectedGap != null) {
                            _latestLearningGap.value = detectedGap
                        }
                    }

                    val targetConceptId = detectedGap?.targetConceptId ?: com.example.ai.KnowledgeGraphManager.matchConceptIds(
                        queryOrTopic = "${resolvedClassification.mainConcept} ${resolvedClassification.topic}",
                        extraConcepts = resolvedClassification.possiblePrerequisiteConcepts
                    ).firstOrNull().orEmpty()
                    val conceptMastery = if (targetConceptId.isNotBlank()) {
                        db.learningProfileDao().getMasteryForConcept(targetConceptId)
                    } else null
                    val deviceLocked = isDeviceLocked(context)
                    val agentDecision = AdaptiveLearningAgent.decideIntervention(
                        classification = resolvedClassification,
                        operatingMode = OperatingModeController.activeMode.value,
                        learningGap = detectedGap,
                        conceptMastery = conceptMastery,
                        isDeviceLocked = deviceLocked,
                        userExplicitlyRequested = isExplicitQuery,
                        priorUnverifiedDoubtsCount = sessionDoubtCount
                    )
                    val executedIntervention = AgentExecutionManager.executeAndRecord(
                        decision = agentDecision,
                        doubtId = id,
                        sessionId = currentSessionId,
                        interventionDao = db.interventionDao()
                    )
                    _latestAgentDecision.value = executedIntervention.decision
                    _latestInterventionId.value = executedIntervention.persistedRowId
                    _latestInterventionHelpful.value = null
                        if (executedIntervention.decision.selectedAction == AgentAction.TRIGGER_UNDERSTANDING_CHECK &&
                        OperatingModeController.activeMode.value == OperatingMode.PERSONAL_LEARNING
                    ) {
                        _latestAssessmentEvaluation.value = null
                        _activeUnderstandingPrompt.value = AssessmentQuestionGenerator.generateQuestion(
                            conceptId = targetConceptId.ifBlank { LearningGapDetector.normalizeSlug(savedItem.topic) },
                            conceptTitle = resolvedClassification.mainConcept.ifBlank { savedItem.topic },
                            subject = savedItem.subject,
                            fallbackKeywords = result.importantConcepts
                        )
                    }

                    if (OperatingModeController.activeMode.value == OperatingMode.CLASSROOM_INTELLIGENCE &&
                        OperatingModeController.classroomConsentGranted.value
                    ) {
                        withContext(Dispatchers.IO) {
                            val classroomDao = db.classroomDao()
                            val classroomRepo = ClassroomRepository(classroomDao)
                            val existingClassroom = classroomDao.getLatestClassroomSessionOnce()
                            val targetClassroomId = if (existingClassroom != null && existingClassroom.isActive) {
                                existingClassroom.id
                            } else {
                                classroomRepo.startSession(
                                    title = sessionTitle.ifBlank { "Classroom Intelligence Session" },
                                    subject = savedItem.subject.ifBlank { "General Academic" },
                                    consentConfirmed = true
                                )
                            }
                            ClassroomInsightEngine.recordAnonymisedSignal(
                                classroomSessionId = targetClassroomId,
                                classification = resolvedClassification,
                                classroomDao = classroomDao
                            )
                        }
                    }

                    // Update active ConversationSession metrics in Room
                    val avgIntensity = sessionIntensitySamples.average().toFloat().coerceIn(0f, 1f)
                    val peakIntensity = sessionIntensitySamples.maxOrNull()?.coerceIn(0f, 1f) ?: intensity
                    repo.getSessionById(currentSessionId)?.let { existingSession ->
                        repo.updateSession(
                            existingSession.copy(
                                endTime = System.currentTimeMillis(),
                                title = sessionTitle,
                                category = sessionCategory,
                                transcriptJson = ConversationSession.encodeTranscriptTurns(contextTurns),
                                transcriptPreview = latestSpeech,
                                averageDoubtIntensity = avgIntensity,
                                peakDoubtIntensity = peakIntensity,
                                doubtCount = sessionDoubtCount,
                                summary = savedItem.notificationSummary
                            )
                        )
                    }

                    val resolvedSegments = DoubtSegmentHighlighter.extractFlaggedSegments(
                        inputText = latestSpeech,
                        aiSegments = result.flaggedSegments,
                        doubtSnippet = result.doubtSnippet,
                        keyConcepts = savedItem.importantConcepts
                    )
                    val resolvedClarifications = result.clarificationQuestions.takeIf { it.size == 3 }
                        ?: ContextAnalysisService.buildThreeClarificationQuestions(
                            topic = savedItem.topic,
                            subject = savedItem.subject,
                            query = savedItem.doubtSnippet,
                            intent = savedItem.intent,
                            importantConcepts = result.importantConcepts,
                            clarificationQuestion = savedItem.clarificationQuestion,
                            smartReplies = result.smartReplies,
                            isAmbiguous = result.isAmbiguous
                        )

                    _latestDetectedDoubt.value = savedItem
                    if (turnId > 0L) {
                        updateChatTurnHighlight(
                            turnId = turnId,
                            highlightState = if (result.isAmbiguous) {
                                ChatTurnHighlightState.AMBIGUOUS_DOUBT
                            } else {
                                ChatTurnHighlightState.DOUBT_CONFIRMED
                            },
                            uncertaintyScore = intensity,
                            doubtId = id,
                            doubtTopic = savedItem.topic,
                            subject = savedItem.subject,
                            flaggedSegments = resolvedSegments,
                            clarificationQuestions = resolvedClarifications
                        )
                        _liveDoubtAlert.value = LiveDoubtVisualAlert(
                            turnId = turnId,
                            doubtId = id,
                            topic = savedItem.topic,
                            subject = savedItem.subject,
                            snippet = savedItem.doubtSnippet,
                            isAmbiguous = result.isAmbiguous,
                            confidence = intensity,
                            flaggedSegments = resolvedSegments,
                            clarificationQuestions = resolvedClarifications
                        )
                    }

                    val updatedThreadList = _threadDoubts.value.toMutableList()
                    updatedThreadList.add(
                        ThreadDoubtEntry(
                            indexInThread = updatedThreadList.size + 1,
                            doubt = savedItem,
                            turnId = turnId,
                            flaggedSegments = resolvedSegments,
                            clarificationQuestions = resolvedClarifications
                        )
                    )
                    _threadDoubts.value = updatedThreadList
                    _statusMessage.value = "💡 Doubt identified: ${savedItem.topic} (${savedItem.doubtType}) [${savedItem.subject}]"
                    updateUncertainty(
                        intensity,
                        if (result.isAmbiguous) "High Ambiguity & Doubt" else "Significant Doubt Detected"
                    )

                    val isMinimizedOrLocked = deviceLocked || !uiInForeground
                    if (AppPreferencesManager.notifySummaries.value) {
                        if (isMinimizedOrLocked) {
                            NotificationHelper.showLockScreenDoubtPromptNotification(
                                context = context,
                                doubtId = id,
                                topic = savedItem.topic,
                                quickAnswer = savedItem.quickAnswer,
                                doubtSnippet = savedItem.doubtSnippet,
                                isDeviceLocked = deviceLocked
                            )
                        } else {
                            NotificationHelper.showDoubtAnswerNotification(
                                context = context,
                                doubtId = id,
                                topic = savedItem.topic,
                                quickAnswer = savedItem.quickAnswer,
                                doubtSnippet = savedItem.doubtSnippet
                            )
                        }
                    }
                    VibrationHelper.vibrateDoubtDetected(context)

                    // When locked or minimized, ask the user via notification whether to display
                    // the answer or read aloud instead of speaking unsolicited, unless the user explicitly requested "read aloud".
                    if (forceSpeakAloud || (!isMinimizedOrLocked && _autoReadAloud.value && executedIntervention.decision.allowTtsAutoSpeak)) {
                        val spokenResponse = "${savedItem.topic}. ${savedItem.quickAnswer}"
                        TtsManager.speakAnswer(context, spokenResponse, id)
                    }
                } else {
                    if (turnId > 0L) {
                        updateChatTurnHighlight(
                            turnId = turnId,
                            highlightState = ChatTurnHighlightState.NEUTRAL,
                            uncertaintyScore = 0.12f
                        )
                    }
                    sessionIntensitySamples.add(0.12f)
                    val avgIntensity = sessionIntensitySamples.average().toFloat().coerceIn(0f, 1f)
                    val peakIntensity = sessionIntensitySamples.maxOrNull()?.coerceIn(0f, 1f) ?: 0.12f
                    repo.getSessionById(currentSessionId)?.let { existingSession ->
                        repo.updateSession(
                            existingSession.copy(
                                endTime = System.currentTimeMillis(),
                                transcriptJson = ConversationSession.encodeTranscriptTurns(contextTurns),
                                transcriptPreview = latestSpeech,
                                averageDoubtIntensity = avgIntensity,
                                peakDoubtIntensity = peakIntensity
                            )
                        )
                    }
                    _statusMessage.value = "Context analyzed. No doubt detected."
                    updateUncertainty(0.12f, "Clear Speech / No Doubt")
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed during context analysis pipeline", e)
                _statusMessage.value = "Analysis error: ${e.message}"
                updateUncertainty(0.35f, "Analysis Inconclusive")
            } finally {
                _isAnalyzing.value = false
                if (_listeningState.value == ListeningState.PROCESSING) {
                    _listeningState.value = if (prevState == ListeningState.PROCESSING) ListeningState.IDLE else prevState
                }
                if (isExplicitQuery && _handsFreeVoiceMode.value && hasRecordAudioPermission(context)) {
                    scheduleHandsFreeRearm(context)
                } else if ((AppPreferencesManager.wakeWordEnabled.value && _wakeStandbyActive.value) ||
                    _answerMicActive.value ||
                    _listeningState.value == ListeningState.LISTENING
                ) {
                    resumeWakeStandbyIfIdle(context)
                }
            }
        }
    }

    /**
     * Reads aloud a sensed doubt's answer in response to the user tapping "Read Aloud" on a
     * lock-screen notification, even while the device stays locked.
     */
    suspend fun readDoubtAloudFromNotification(
        context: Context,
        doubtId: Long,
        fallbackTopic: String = "",
        fallbackAnswer: String = ""
    ) {
        val appCtx = context.applicationContext
        val resolvedDoubt = if (doubtId > 0L) {
            runCatching { getRepository(appCtx).getDoubtById(doubtId) }.getOrNull()
                ?: _latestDetectedDoubt.value?.takeIf { it.id == doubtId }
        } else {
            _latestDetectedDoubt.value
        }

        val topic = resolvedDoubt?.topic?.takeIf { it.isNotBlank() } ?: fallbackTopic
        val answer = resolvedDoubt?.quickAnswer?.takeIf { it.isNotBlank() } ?: fallbackAnswer
        val spoken = listOf(topic, answer).filter { it.isNotBlank() }.joinToString(". ")
        if (spoken.isBlank()) return

        _statusMessage.value = "Reading answer aloud for: $topic"
        withContext(Dispatchers.Main) {
            TtsManager.speakAnswer(
                context = appCtx,
                text = spoken,
                doubtId = doubtId.takeIf { it > 0L },
                forceRestart = true
            )
        }
    }

    private fun scheduleHandsFreeRearm(context: Context) {
        val appCtx = context.applicationContext
        handsFreeRearmJob?.cancel()
        handsFreeRearmJob = scope.launch {
            delay(500L)
            var waits = 0
            while ((TtsManager.isSpeaking.value || TtsManager.isPaused.value) && waits < 120) {
                delay(350L)
                waits++
            }
            if (
                _handsFreeVoiceMode.value &&
                _chatVoiceInputState.value is ChatVoiceInputState.Idle &&
                !_isAnalyzing.value &&
                hasRecordAudioPermission(appCtx)
            ) {
                startChatVoiceInput(appCtx)
            }
        }
    }

    /**
     * Populates representative study conversation sessions in Room when requested by the user on an empty database.
     */
    fun seedSampleSessions(context: Context) {
        scope.launch(Dispatchers.IO) {
            val repo = getRepository(context)
            val now = System.currentTimeMillis()
            val day = 86_400_000L

            val sessionsData = listOf(
                Triple(
                    ConversationSession(
                        startTime = now - (3 * day),
                        endTime = now - (3 * day) + 600_000L,
                        title = "Random Forest Ensembles",
                        category = "Machine Learning",
                        customTag = "Work, Study",
                        transcriptJson = ConversationSession.encodeTranscriptTurns(
                            listOf(
                                "Person A: Random Forest trains multiple decision trees on bootstrapped subsets.",
                                "Person B: But how do they actually work together during prediction?"
                            )
                        ),
                        transcriptPreview = "Person B: But how do they actually work together during prediction?",
                        averageDoubtIntensity = 0.86f,
                        peakDoubtIntensity = 0.92f,
                        doubtCount = 1,
                        summary = "Explained bagging, majority voting, and feature randomness in Random Forests."
                    ),
                    DoubtItem(
                        timestamp = now - (3 * day) + 300_000L,
                        doubtSnippet = "But how do they actually work together during prediction?",
                        subject = "Machine Learning",
                        topic = "Random Forest: Ensemble Voting",
                        importantConcepts = "Decision Trees, Bagging, Majority Voting",
                        doubtType = "Working principle",
                        intent = "Understand how independent decision trees aggregate predictions",
                        quickAnswer = "Each decision tree makes an independent prediction, and the final output is chosen by majority vote (classification) or average (regression).",
                        detailedAnswer = "Random Forest combines hundreds of decorrelated decision trees trained via bootstrap aggregating (bagging). During inference, every tree evaluates the input sample and casts a vote; taking the majority or mean sharply reduces overfitting compared to a single tree.",
                        notificationSummary = "Random Forest: Trees vote independently and majority wins.",
                        conversationalContext = "Person A: Random Forest trains multiple decision trees | Person B: But how do they work together?",
                        confidenceScore = 0.86f,
                        customTag = "Work, Study"
                    ),
                    Unit
                ),
                Triple(
                    ConversationSession(
                        startTime = now - (2 * day),
                        endTime = now - (2 * day) + 450_000L,
                        title = "ATP Synthase & Proton Gradient",
                        category = "Biology",
                        customTag = "Study",
                        transcriptJson = ConversationSession.encodeTranscriptTurns(
                            listOf(
                                "Lecturer: The electron transport chain pumps protons into the intermembrane space.",
                                "Student: I don't understand how ATP synthase actually creates energy from the proton gradient."
                            )
                        ),
                        transcriptPreview = "Student: I don't understand how ATP synthase actually creates energy...",
                        averageDoubtIntensity = 0.78f,
                        peakDoubtIntensity = 0.85f,
                        doubtCount = 1,
                        summary = "Chemiosmosis drives rotational catalysis in ATP synthase."
                    ),
                    DoubtItem(
                        timestamp = now - (2 * day) + 250_000L,
                        doubtSnippet = "I don't understand how ATP synthase actually creates energy from the proton gradient.",
                        subject = "Biology",
                        topic = "Cellular Respiration: ATP Synthase",
                        importantConcepts = "Chemiosmosis, Proton Motive Force, F0F1 Rotor",
                        doubtType = "Mechanism",
                        intent = "Understand how proton flow powers mechanical phosphorylation of ADP",
                        quickAnswer = "Protons flow down their electrochemical gradient through ATP synthase like water through a turbine, spinning its rotor to bond ADP and phosphate into ATP.",
                        detailedAnswer = "In oxidative phosphorylation, protons accumulate in the intermembrane space, creating a proton-motive force. As H+ ions pass back into the mitochondrial matrix through the F0 channel of ATP synthase, they rotate the c-ring and central stalk, driving conformational changes in the F1 catalytic subunits that synthesize ATP from ADP and Pi.",
                        notificationSummary = "ATP Synthase: Proton flow spins a molecular rotor to form ATP.",
                        conversationalContext = "Proton gradient -> Chemiosmosis -> ATP Synthase",
                        confidenceScore = 0.78f,
                        customTag = "Study"
                    ),
                    Unit
                ),
                Triple(
                    ConversationSession(
                        startTime = now - day,
                        endTime = now - day + 500_000L,
                        title = "Quicksort vs Merge Sort Complexity",
                        category = "Computer Science",
                        customTag = "Work",
                        transcriptJson = ConversationSession.encodeTranscriptTurns(
                            listOf(
                                "Peer: Merge sort always takes O(n log n).",
                                "Me: Why can quicksort degrade to O(n squared) if both divide and conquer?"
                            )
                        ),
                        transcriptPreview = "Me: Why can quicksort degrade to O(n squared)?",
                        averageDoubtIntensity = 0.54f,
                        peakDoubtIntensity = 0.66f,
                        doubtCount = 1,
                        summary = "Worst-case unbalanced pivot selection causes quadratic partitions in Quicksort."
                    ),
                    DoubtItem(
                        timestamp = now - day + 220_000L,
                        doubtSnippet = "Why can quicksort degrade to O(n squared) if both divide and conquer?",
                        subject = "Computer Science",
                        topic = "Algorithms: Quicksort Worst-Case",
                        importantConcepts = "Pivot Selection, Partition Balance, Recursion Tree",
                        doubtType = "Comparison",
                        intent = "Understand why unbalanced pivots lead to O(n^2) depth",
                        quickAnswer = "Merge sort always splits the array in half, whereas a poor pivot in quicksort can split into 1 and n-1 elements, causing n recursive levels.",
                        detailedAnswer = "Merge sort guarantees balanced O(log n) recursion depth regardless of data order. Quicksort relies on its pivot; if the smallest or largest element is repeatedly picked (e.g., on already-sorted input with naive pivot choice), partitions become maximally skewed (0 and n-1), producing O(n^2) comparisons.",
                        notificationSummary = "Quicksort O(n^2): Skewed pivots create n-deep recursion.",
                        conversationalContext = "Comparing Merge Sort and Quicksort recursion depth",
                        confidenceScore = 0.54f,
                        customTag = "Work"
                    ),
                    Unit
                ),
                Triple(
                    ConversationSession(
                        startTime = now - 3_600_000L,
                        endTime = now - 3_200_000L,
                        title = "Thermodynamics & Buoyancy",
                        category = "Physics",
                        customTag = "Personal, Study",
                        transcriptJson = ConversationSession.encodeTranscriptTurns(
                            listOf(
                                "Speaker: Hot air balloons rely on heated air inside the envelope.",
                                "Listener: Wait, why does warm air actually rise?"
                            )
                        ),
                        transcriptPreview = "Listener: Wait, why does warm air actually rise?",
                        averageDoubtIntensity = 0.34f,
                        peakDoubtIntensity = 0.42f,
                        doubtCount = 1,
                        summary = "Thermal expansion decreases density, generating upward buoyant force."
                    ),
                    DoubtItem(
                        timestamp = now - 3_400_000L,
                        doubtSnippet = "Wait, why does warm air actually rise?",
                        subject = "Physics",
                        topic = "Thermodynamics: Convection",
                        importantConcepts = "Thermal Expansion, Density, Buoyancy",
                        doubtType = "Cause & Effect",
                        intent = "Understand why heated gas experiences upward lift",
                        quickAnswer = "Heating air increases molecular kinetic energy, expanding its volume and lowering its density so denser cooler air pushes it upward.",
                        detailedAnswer = "By the ideal gas law at constant atmospheric pressure, higher temperature lowers gas density. Surrounding cooler, denser air exerts greater upward buoyant pressure than the weight of the warm air parcel, lifting it via convection.",
                        notificationSummary = "Physics: Warm air is less dense and rises via buoyancy.",
                        conversationalContext = "Hot air balloon convection discussion",
                        confidenceScore = 0.34f
                    ),
                    Unit
                )
            )

            sessionsData.forEach { (session, doubt, _) ->
                val sessionId = repo.saveSession(session)
                repo.saveDoubt(doubt.copy(sessionId = sessionId))
            }
        }
    }

    /**
     * Submits a clarification response from the user and synthesizes a tailored answer.
     */
    fun submitClarification(
        doubt: DoubtItem,
        userClarification: String,
        style: String,
        context: Context
    ) {
        scope.launch {
            _isRefiningAnswer.value = true
            _statusMessage.value = "Generating personalized explanation for your clarification..."
            try {
                val isFactChecking = _factCheckingMode.value
                val personalizedAnswer = aiEngine.generatePersonalizedAnswer(
                    doubt = doubt,
                    userClarification = userClarification,
                    style = style,
                    factCheckingMode = isFactChecking,
                    aiPersonaPrompt = AppPreferencesManager.activePersonaInstruction()
                )

                val existingSources = doubt.getVerificationSources()
                val finalSources = if (isFactChecking && existingSources.isEmpty()) {
                    com.example.ai.ContextAnalysisService.defaultVerificationSourcesForTopic(
                        subject = doubt.subject,
                        topic = doubt.topic,
                        queryText = doubt.doubtSnippet
                    )
                } else {
                    existingSources
                }

                val updatedItem = doubt.copy(
                    detailedAnswer = personalizedAnswer,
                    userClarificationResponse = userClarification,
                    preferredStyle = style,
                    isResolvedWithClarification = true,
                    isAmbiguous = false,
                    isFactChecked = doubt.isFactChecked || isFactChecking,
                    verificationStatus = if (doubt.isFactChecked || isFactChecking) {
                        doubt.verificationStatus.ifBlank { "Verified via ${finalSources.size} External Source(s)" }
                    } else "",
                    verificationSourcesJson = DoubtItem.encodeVerificationSources(finalSources)
                )

                val repo = getRepository(context)
                repo.updateDoubt(updatedItem)

                _latestDetectedDoubt.value = updatedItem
                if (_selectedDoubtForDetail.value?.id == updatedItem.id) {
                    _selectedDoubtForDetail.value = updatedItem
                }
                _threadDoubts.value = _threadDoubts.value.map { entry ->
                    if (entry.doubt.id == updatedItem.id) {
                        entry.copy(doubt = updatedItem)
                    } else {
                        entry
                    }
                }
                _statusMessage.value = "✨ Answer tailored to: '$userClarification'"
            } catch (e: Exception) {
                Log.e(TAG, "Failed to submit clarification", e)
                _statusMessage.value = "Failed to refine answer: ${e.message}"
            } finally {
                _isRefiningAnswer.value = false
            }
        }
    }

    /**
     * Re-analyzes an existing doubt using Google Search grounding and Gemini AI
     * to upgrade or verify its quickAnswer, detailedAnswer, and external citations.
     */
    fun deepenAndVerifyDoubt(doubt: DoubtItem, context: Context) {
        scope.launch {
            _isRefiningAnswer.value = true
            _statusMessage.value = "Verifying & deepening answer for '${doubt.topic}' with Gemini AI & Google Search..."
            try {
                val contextTurns = doubt.conversationalContext
                    .split(" | ")
                    .map { it.trim() }
                    .filter { it.isNotBlank() }
                val freshResult = contextAnalysisService.analyzeTranscriptSegment(
                    transcriptSegment = doubt.doubtSnippet,
                    surroundingContext = contextTurns,
                    factCheckingMode = true,
                    isExplicitDoubtQuery = true,
                    context = context
                )
                val updated = doubt.copy(
                    quickAnswer = freshResult.quickAnswer.ifBlank { doubt.quickAnswer },
                    detailedAnswer = freshResult.detailedAnswer.ifBlank { doubt.detailedAnswer },
                    notificationSummary = freshResult.notificationSummary.ifBlank { doubt.notificationSummary },
                    referenceMaterials = freshResult.referenceMaterials.ifBlank { doubt.referenceMaterials },
                    isFactChecked = freshResult.isFactChecked || doubt.isFactChecked,
                    verificationStatus = freshResult.verificationStatus.ifBlank { doubt.verificationStatus },
                    verificationSourcesJson = if (freshResult.verificationSources.isNotEmpty()) {
                        DoubtItem.encodeVerificationSources(freshResult.verificationSources)
                    } else {
                        doubt.verificationSourcesJson
                    }
                )
                val repo = getRepository(context)
                repo.updateDoubt(updated)
                _latestDetectedDoubt.value = updated
                if (_selectedDoubtForDetail.value?.id == updated.id) {
                    _selectedDoubtForDetail.value = updated
                }
                val refreshedClarifications = freshResult.clarificationQuestions.takeIf { it.size == 3 }
                _threadDoubts.value = _threadDoubts.value.map { entry ->
                    if (entry.doubt.id == updated.id) {
                        entry.copy(
                            doubt = updated,
                            clarificationQuestions = refreshedClarifications ?: entry.clarificationQuestions
                        )
                    } else {
                        entry
                    }
                }
                _statusMessage.value = "✅ Verified & deepened answer for '${updated.topic}'"
                if (_autoReadAloud.value) {
                    TtsManager.speakAnswer(context, "${updated.topic}. ${updated.quickAnswer}", updated.id)
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to deepen and verify doubt", e)
                _statusMessage.value = "Could not deepen answer: ${e.message}"
            } finally {
                _isRefiningAnswer.value = false
            }
        }
    }
}
