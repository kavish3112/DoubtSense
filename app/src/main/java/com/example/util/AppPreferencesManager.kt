package com.example.util

import android.content.Context
import com.example.ai.ConversationAnalysisScope
import com.example.ai.OperatingMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray

enum class ThemeMode(val label: String) {
    DARK("Dark"),
    LIGHT("Light"),
    HIGH_CONTRAST("High Contrast")
}

enum class ListeningCaptureMode(val label: String) {
    PUSH_TO_TALK("Push-to-Talk"),
    CONTINUOUS_LISTENING("Continuous Listening")
}

enum class VoiceTargetSection(val label: String) {
    LIVE_SENSE("Live Sense"),
    ANSWERS("Answers")
}

enum class ActiveListeningSessionMode {
    NONE,
    LIVE_SENSE,
    ANSWERS,
    WAKE_STANDBY
}

enum class WakeSensitivityLevel(val label: String, val description: String) {
    HIGH("High", "Fast partial-speech wake, fuzzy phonetic match, and mid-sentence triggers"),
    BALANCED("Balanced", "Accurate greeting and compound nickname matching with moderate battery use"),
    LOW_POWER("Strict Saver", "Exact nickname / greeting match only with zero partial scanning")
}

enum class SpeechSensitivityPreset(
    val label: String,
    val levelValue: Float,
    val description: String
) {
    FOCUSED("Focused", 0.30f, "Triggers on explicit technical questions and clear hesitation while ignoring casual remarks"),
    BALANCED("Balanced", 0.60f, "Balances direct and indirect confusion signals while keeping private speech filtered"),
    HIGH("High", 0.90f, "Fastest pause capture and subtle confusion detection while protecting private conversations")
}

enum class AiPersonaPreset(
    val label: String,
    val tagline: String,
    val systemInstruction: String
) {
    ACADEMIC_TUTOR(
        label = "Academic Tutor",
        tagline = "Structured definitions, core principles & worked examples",
        systemInstruction = "Adopt an Academic Tutor persona: lead with the exact core principle or definition, follow with clear step-by-step mechanics, and ground the idea with a concise worked example."
    ),
    SOCRATIC_MENTOR(
        label = "Socratic Mentor",
        tagline = "Guiding intuition, assumptions & diagnostic questions",
        systemInstruction = "Adopt a Socratic Mentor persona: explain the key intuition clearly, highlight the underlying assumption or cause-and-effect link, and conclude with a thoughtful guiding question to deepen active recall."
    ),
    CONCISE_ENGINEER(
        label = "Concise Engineer",
        tagline = "Crisp technical points, complexity & practical trade-offs",
        systemInstruction = "Adopt a Concise Senior Engineer persona: skip filler, deliver tight technical explanations with exact mechanisms, time/space trade-offs or constraints, and critical edge cases."
    ),
    STUDY_BUDDY(
        label = "Study Buddy",
        tagline = "Warm everyday analogies & encouraging plain-language clarity",
        systemInstruction = "Adopt a friendly Study Buddy persona: use relatable everyday analogies, approachable plain language, and encouraging step-by-step explanations before introducing formal jargon."
    ),
    CUSTOM(
        label = "Custom Persona",
        tagline = "Define your own AI voice, teaching style & custom instructions",
        systemInstruction = ""
    )
}

data class LanguageOption(
    val displayName: String,
    val aiLanguageName: String,
    val sttLocaleTag: String,
    val shortCode: String
)

/**
 * Centralized persisted preferences manager for DoubtSense themes, speech/AI languages,
 * listening mode, speech detection sensitivity, custom AI personas, Power Saver wake sensitivity,
 * explanation depth, notifications, haptics, Battery Saver, Offline Mode, 30-day cleanup, and tags.
 */
object AppPreferencesManager {
    private const val PREFS_NAME = "doubtsense_prefs"

    private const val KEY_THEME_MODE = "theme_mode"
    private const val KEY_AI_LANGUAGE = "ai_response_language"
    private const val KEY_STT_LANGUAGE_TAG = "stt_language_tag"
    private const val KEY_TTS_SPEECH_RATE = "tts_speech_rate"
    private const val KEY_TTS_SPEECH_PITCH = "tts_speech_pitch"
    private const val KEY_LISTENING_MODE = "listening_capture_mode"
    private const val KEY_BATTERY_SAVER = "battery_saver_mode"
    private const val KEY_POWER_SAVER_WAKE = "power_saver_wake_mode"
    private const val KEY_WAKE_SENSITIVITY = "wake_sensitivity_level"
    private const val KEY_SPEECH_DETECTION_SENSITIVITY = "speech_detection_sensitivity"
    private const val KEY_AI_PERSONA_PRESET = "ai_persona_preset"
    private const val KEY_CUSTOM_PERSONA_NAME = "custom_persona_name"
    private const val KEY_CUSTOM_PERSONA_PROMPT = "custom_persona_prompt"
    private const val KEY_LOW_POWER_MODE = "low_power_listening_mode"
    private const val KEY_CLARIFICATION_MODE = "clarification_mode"
    private const val KEY_EXPLANATION_DEPTH = "explanation_depth"
    private const val KEY_NOTIFY_SUMMARIES = "notify_summaries_enabled"
    private const val KEY_VIBRATION_FEEDBACK = "vibration_feedback_enabled"
    private const val KEY_OFFLINE_MODE = "offline_mode"
    private const val KEY_AUTO_CLEANUP_30_DAYS = "auto_cleanup_30_days"
    private const val KEY_CUSTOM_TAGS = "custom_tags_json"
    private const val KEY_LAST_CLOUD_SYNC = "last_cloud_sync_timestamp"
    private const val KEY_AUTO_CLOUD_SYNC = "auto_cloud_sync_enabled"
    private const val KEY_WAKE_NICKNAME = "wake_nickname"
    private const val KEY_WAKE_NICKNAME_UPDATED_AT = "wake_nickname_updated_at"
    private const val KEY_CUSTOM_TRIGGER_KEYWORDS = "custom_trigger_keywords_json"
    private const val KEY_REQUIRE_WAKE_GREETING = "require_wake_greeting_prefix"
    private const val KEY_WAKE_WORD_ENABLED = "wake_word_enabled"
    private const val KEY_WAKE_AUTO_LAUNCH_VOICE = "wake_auto_launch_voice"
    private const val KEY_WAKE_SOUND_FEEDBACK = "wake_sound_feedback_enabled"
    private const val KEY_PREFERRED_VOICE_SECTION = "preferred_voice_section"
    private const val KEY_LOCK_SCREEN_ACCESS = "lock_screen_access_enabled"
    private const val KEY_OPERATING_MODE = "operating_mode"
    private const val KEY_CONVERSATION_SCOPE = "conversation_analysis_scope"
    private const val KEY_CLASSROOM_CONSENT = "classroom_consent_granted"
    private const val KEY_UNIVERSAL_CONSENT = "universal_consent_granted"
    private const val KEY_ACTIVE_LISTENING_SESSION = "active_listening_session_mode"

    const val DEFAULT_WAKE_NICKNAME = "Hey DoubtSense"
    const val MAX_CUSTOM_TRIGGER_KEYWORDS = 5
    const val DEFAULT_SPEECH_SENSITIVITY = 0.60f
    const val MIN_SPEECH_SENSITIVITY = 0.20f
    const val MAX_SPEECH_SENSITIVITY = 1.00f
    const val DEFAULT_CUSTOM_PERSONA_NAME = "My Custom Tutor"
    val SUGGESTED_WAKE_NICKNAMES = listOf("Hey DoubtSense", "Nova", "Jarvis", "Atlas", "Study Buddy")
    val EXPLANATION_DEPTH_OPTIONS = listOf("Concise", "Balanced", "In-Depth")

    val SUPPORTED_LANGUAGES = listOf(
        LanguageOption("English (US)", "English", "en-US", "EN"),
        LanguageOption("English (UK)", "English", "en-GB", "EN-GB"),
        LanguageOption("Spanish", "Spanish", "es-ES", "ES"),
        LanguageOption("French", "French", "fr-FR", "FR"),
        LanguageOption("German", "German", "de-DE", "DE"),
        LanguageOption("Hindi", "Hindi", "hi-IN", "HI"),
        LanguageOption("Japanese", "Japanese", "ja-JP", "JA"),
        LanguageOption("Chinese (Simplified)", "Chinese", "zh-CN", "ZH")
    )

    val DEFAULT_TAGS = listOf("Work", "Personal", "Study", "Education")

    private val _themeMode = MutableStateFlow(ThemeMode.DARK)
    val themeMode: StateFlow<ThemeMode> = _themeMode.asStateFlow()

    private val _aiResponseLanguage = MutableStateFlow("English")
    val aiResponseLanguage: StateFlow<String> = _aiResponseLanguage.asStateFlow()

    private val _sttLanguageTag = MutableStateFlow("en-US")
    val sttLanguageTag: StateFlow<String> = _sttLanguageTag.asStateFlow()

    private val _ttsSpeechRate = MutableStateFlow(1.0f)
    val ttsSpeechRate: StateFlow<Float> = _ttsSpeechRate.asStateFlow()

    private val _ttsSpeechPitch = MutableStateFlow(1.0f)
    val ttsSpeechPitch: StateFlow<Float> = _ttsSpeechPitch.asStateFlow()

    private val _listeningCaptureMode = MutableStateFlow(ListeningCaptureMode.PUSH_TO_TALK)
    val listeningCaptureMode: StateFlow<ListeningCaptureMode> = _listeningCaptureMode.asStateFlow()

    private val _batterySaverMode = MutableStateFlow(false)
    val batterySaverMode: StateFlow<Boolean> = _batterySaverMode.asStateFlow()

    private val _powerSaverMode = MutableStateFlow(false)
    val powerSaverMode: StateFlow<Boolean> = _powerSaverMode.asStateFlow()

    private val _wakeSensitivity = MutableStateFlow(WakeSensitivityLevel.BALANCED)
    val wakeSensitivity: StateFlow<WakeSensitivityLevel> = _wakeSensitivity.asStateFlow()

    private val _speechDetectionSensitivity = MutableStateFlow(DEFAULT_SPEECH_SENSITIVITY)
    val speechDetectionSensitivity: StateFlow<Float> = _speechDetectionSensitivity.asStateFlow()

    private val _aiPersona = MutableStateFlow(AiPersonaPreset.ACADEMIC_TUTOR)
    val aiPersona: StateFlow<AiPersonaPreset> = _aiPersona.asStateFlow()

    private val _customPersonaName = MutableStateFlow(DEFAULT_CUSTOM_PERSONA_NAME)
    val customPersonaName: StateFlow<String> = _customPersonaName.asStateFlow()

    private val _customPersonaPrompt = MutableStateFlow("")
    val customPersonaPrompt: StateFlow<String> = _customPersonaPrompt.asStateFlow()

    private val _lowPowerMode = MutableStateFlow(false)
    val lowPowerMode: StateFlow<Boolean> = _lowPowerMode.asStateFlow()

    private val _clarificationMode = MutableStateFlow("PRIVATE")
    val clarificationMode: StateFlow<String> = _clarificationMode.asStateFlow()

    private val _explanationDepth = MutableStateFlow("Balanced")
    val explanationDepth: StateFlow<String> = _explanationDepth.asStateFlow()

    private val _notifySummaries = MutableStateFlow(true)
    val notifySummaries: StateFlow<Boolean> = _notifySummaries.asStateFlow()

    private val _vibrationFeedback = MutableStateFlow(true)
    val vibrationFeedback: StateFlow<Boolean> = _vibrationFeedback.asStateFlow()

    private val _offlineMode = MutableStateFlow(false)
    val offlineMode: StateFlow<Boolean> = _offlineMode.asStateFlow()

    private val _autoCleanup30Days = MutableStateFlow(false)
    val autoCleanup30Days: StateFlow<Boolean> = _autoCleanup30Days.asStateFlow()

    private val _customTags = MutableStateFlow(DEFAULT_TAGS)
    val customTags: StateFlow<List<String>> = _customTags.asStateFlow()

    private val _lastCloudSyncTimestamp = MutableStateFlow(0L)
    val lastCloudSyncTimestamp: StateFlow<Long> = _lastCloudSyncTimestamp.asStateFlow()

    private val _autoCloudSyncEnabled = MutableStateFlow(true)
    val autoCloudSyncEnabled: StateFlow<Boolean> = _autoCloudSyncEnabled.asStateFlow()

    private val _wakeNickname = MutableStateFlow(DEFAULT_WAKE_NICKNAME)
    val wakeNickname: StateFlow<String> = _wakeNickname.asStateFlow()

    private val _wakeNicknameUpdatedAtMillis = MutableStateFlow(0L)
    val wakeNicknameUpdatedAtMillis: StateFlow<Long> = _wakeNicknameUpdatedAtMillis.asStateFlow()

    private val _customTriggerKeywords = MutableStateFlow<List<String>>(emptyList())
    val customTriggerKeywords: StateFlow<List<String>> = _customTriggerKeywords.asStateFlow()

    private val _requireWakeGreetingPrefix = MutableStateFlow(false)
    val requireWakeGreetingPrefix: StateFlow<Boolean> = _requireWakeGreetingPrefix.asStateFlow()

    private val _wakeWordEnabled = MutableStateFlow(false)
    val wakeWordEnabled: StateFlow<Boolean> = _wakeWordEnabled.asStateFlow()

    private val _wakeWordAutoLaunchVoice = MutableStateFlow(true)
    val wakeWordAutoLaunchVoice: StateFlow<Boolean> = _wakeWordAutoLaunchVoice.asStateFlow()

    private val _wakeSoundFeedbackEnabled = MutableStateFlow(true)
    val wakeSoundFeedbackEnabled: StateFlow<Boolean> = _wakeSoundFeedbackEnabled.asStateFlow()

    private val _preferredVoiceSection = MutableStateFlow(VoiceTargetSection.LIVE_SENSE)
    val preferredVoiceSection: StateFlow<VoiceTargetSection> = _preferredVoiceSection.asStateFlow()

    private val _lockScreenAccessEnabled = MutableStateFlow(true)
    val lockScreenAccessEnabled: StateFlow<Boolean> = _lockScreenAccessEnabled.asStateFlow()

    private val _operatingMode = MutableStateFlow(OperatingMode.PERSONAL_LEARNING)
    val operatingMode: StateFlow<OperatingMode> = _operatingMode.asStateFlow()

    private val _conversationAnalysisScope = MutableStateFlow(ConversationAnalysisScope.OWN_SPEECH_ONLY)
    val conversationAnalysisScope: StateFlow<ConversationAnalysisScope> = _conversationAnalysisScope.asStateFlow()

    private val _classroomConsentGranted = MutableStateFlow(false)
    val classroomConsentGranted: StateFlow<Boolean> = _classroomConsentGranted.asStateFlow()

    private val _universalConsentGranted = MutableStateFlow(false)
    val universalConsentGranted: StateFlow<Boolean> = _universalConsentGranted.asStateFlow()

    private val _activeListeningSessionMode = MutableStateFlow(ActiveListeningSessionMode.NONE)
    val activeListeningSessionMode: StateFlow<ActiveListeningSessionMode> = _activeListeningSessionMode.asStateFlow()

    @Volatile
    private var initialized = false

    fun ensureInitialized(context: Context) {
        if (!initialized) {
            init(context)
        }
    }

    fun init(context: Context) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val themeStr = prefs.getString(KEY_THEME_MODE, ThemeMode.DARK.name) ?: ThemeMode.DARK.name
        _themeMode.value = runCatching { ThemeMode.valueOf(themeStr) }.getOrDefault(ThemeMode.DARK)

        _aiResponseLanguage.value = prefs.getString(KEY_AI_LANGUAGE, "English")?.ifBlank { "English" } ?: "English"
        _sttLanguageTag.value = prefs.getString(KEY_STT_LANGUAGE_TAG, "en-US")?.ifBlank { "en-US" } ?: "en-US"
        _ttsSpeechRate.value = prefs.getFloat(KEY_TTS_SPEECH_RATE, 1.0f).coerceIn(0.5f, 2.0f)
        _ttsSpeechPitch.value = prefs.getFloat(KEY_TTS_SPEECH_PITCH, 1.0f).coerceIn(0.5f, 2.0f)

        val captureStr = prefs.getString(KEY_LISTENING_MODE, ListeningCaptureMode.PUSH_TO_TALK.name)
            ?: ListeningCaptureMode.PUSH_TO_TALK.name
        _listeningCaptureMode.value = runCatching { ListeningCaptureMode.valueOf(captureStr) }
            .getOrDefault(ListeningCaptureMode.PUSH_TO_TALK)

        _batterySaverMode.value = prefs.getBoolean(KEY_BATTERY_SAVER, false)
        _powerSaverMode.value = prefs.getBoolean(KEY_POWER_SAVER_WAKE, false)
        val sensitivityStr = prefs.getString(KEY_WAKE_SENSITIVITY, WakeSensitivityLevel.BALANCED.name)
            ?: WakeSensitivityLevel.BALANCED.name
        _wakeSensitivity.value = runCatching { WakeSensitivityLevel.valueOf(sensitivityStr) }
            .getOrDefault(WakeSensitivityLevel.BALANCED)
        _speechDetectionSensitivity.value = prefs.getFloat(
            KEY_SPEECH_DETECTION_SENSITIVITY,
            DEFAULT_SPEECH_SENSITIVITY
        ).coerceIn(MIN_SPEECH_SENSITIVITY, MAX_SPEECH_SENSITIVITY)
        val personaStr = prefs.getString(KEY_AI_PERSONA_PRESET, AiPersonaPreset.ACADEMIC_TUTOR.name)
            ?: AiPersonaPreset.ACADEMIC_TUTOR.name
        _aiPersona.value = runCatching { AiPersonaPreset.valueOf(personaStr) }
            .getOrDefault(AiPersonaPreset.ACADEMIC_TUTOR)
        _customPersonaName.value = prefs.getString(KEY_CUSTOM_PERSONA_NAME, DEFAULT_CUSTOM_PERSONA_NAME)
            ?.trim()?.ifBlank { DEFAULT_CUSTOM_PERSONA_NAME } ?: DEFAULT_CUSTOM_PERSONA_NAME
        _customPersonaPrompt.value = prefs.getString(KEY_CUSTOM_PERSONA_PROMPT, "")?.trim() ?: ""
        _lowPowerMode.value = prefs.getBoolean(KEY_LOW_POWER_MODE, false)
        val clarStr = prefs.getString(KEY_CLARIFICATION_MODE, "PRIVATE") ?: "PRIVATE"
        _clarificationMode.value = if (clarStr == "CONVERSATION") "CONVERSATION" else "PRIVATE"
        val depthStr = prefs.getString(KEY_EXPLANATION_DEPTH, "Balanced") ?: "Balanced"
        _explanationDepth.value = EXPLANATION_DEPTH_OPTIONS.firstOrNull {
            it.equals(depthStr, ignoreCase = true)
        } ?: "Balanced"
        _notifySummaries.value = prefs.getBoolean(KEY_NOTIFY_SUMMARIES, true)
        _vibrationFeedback.value = prefs.getBoolean(KEY_VIBRATION_FEEDBACK, true)

        _offlineMode.value = prefs.getBoolean(KEY_OFFLINE_MODE, false)
        _autoCleanup30Days.value = prefs.getBoolean(KEY_AUTO_CLEANUP_30_DAYS, false)
        _lastCloudSyncTimestamp.value = prefs.getLong(KEY_LAST_CLOUD_SYNC, 0L)
        _autoCloudSyncEnabled.value = prefs.getBoolean(KEY_AUTO_CLOUD_SYNC, true)
        _wakeNickname.value = WakeWordDetector.sanitizeNickname(
            prefs.getString(KEY_WAKE_NICKNAME, DEFAULT_WAKE_NICKNAME) ?: DEFAULT_WAKE_NICKNAME
        ).ifBlank { DEFAULT_WAKE_NICKNAME }
        _wakeNicknameUpdatedAtMillis.value = prefs.getLong(KEY_WAKE_NICKNAME_UPDATED_AT, 0L)
        val rawKeywordsJson = prefs.getString(KEY_CUSTOM_TRIGGER_KEYWORDS, null)
        _customTriggerKeywords.value = if (!rawKeywordsJson.isNullOrBlank()) {
            parseTriggerKeywordsJson(rawKeywordsJson)
        } else {
            emptyList()
        }
        _requireWakeGreetingPrefix.value = prefs.getBoolean(KEY_REQUIRE_WAKE_GREETING, false)
        _wakeWordEnabled.value = prefs.getBoolean(KEY_WAKE_WORD_ENABLED, false)
        _wakeWordAutoLaunchVoice.value = prefs.getBoolean(KEY_WAKE_AUTO_LAUNCH_VOICE, true)
        _wakeSoundFeedbackEnabled.value = prefs.getBoolean(KEY_WAKE_SOUND_FEEDBACK, true)
        val sectionStr = prefs.getString(KEY_PREFERRED_VOICE_SECTION, VoiceTargetSection.LIVE_SENSE.name)
            ?: VoiceTargetSection.LIVE_SENSE.name
        _preferredVoiceSection.value = runCatching { VoiceTargetSection.valueOf(sectionStr) }
            .getOrDefault(VoiceTargetSection.LIVE_SENSE)
        _lockScreenAccessEnabled.value = prefs.getBoolean(KEY_LOCK_SCREEN_ACCESS, true)
        val opModeStr = prefs.getString(KEY_OPERATING_MODE, OperatingMode.PERSONAL_LEARNING.name)
            ?: OperatingMode.PERSONAL_LEARNING.name
        _operatingMode.value = runCatching { OperatingMode.valueOf(opModeStr) }
            .getOrDefault(OperatingMode.PERSONAL_LEARNING)
        val scopeStr = prefs.getString(KEY_CONVERSATION_SCOPE, ConversationAnalysisScope.OWN_SPEECH_ONLY.name)
            ?: ConversationAnalysisScope.OWN_SPEECH_ONLY.name
        _conversationAnalysisScope.value = runCatching { ConversationAnalysisScope.valueOf(scopeStr) }
            .getOrDefault(ConversationAnalysisScope.OWN_SPEECH_ONLY)
        _classroomConsentGranted.value = prefs.getBoolean(KEY_CLASSROOM_CONSENT, false)
        _universalConsentGranted.value = prefs.getBoolean(KEY_UNIVERSAL_CONSENT, false)
        val activeSessionStr = prefs.getString(KEY_ACTIVE_LISTENING_SESSION, ActiveListeningSessionMode.NONE.name)
            ?: ActiveListeningSessionMode.NONE.name
        _activeListeningSessionMode.value = runCatching { ActiveListeningSessionMode.valueOf(activeSessionStr) }
            .getOrDefault(ActiveListeningSessionMode.NONE)

        val tagsJson = prefs.getString(KEY_CUSTOM_TAGS, null)
        if (!tagsJson.isNullOrBlank()) {
            val parsed = parseTagsJson(tagsJson)
            if (parsed.isNotEmpty()) {
                _customTags.value = parsed
            }
        }
        TtsManager.setSpeechRate(_ttsSpeechRate.value)
        TtsManager.setSpeechPitch(_ttsSpeechPitch.value)
        TtsManager.setLanguageTag(_sttLanguageTag.value)
        initialized = true
    }

    fun setThemeMode(context: Context?, mode: ThemeMode) {
        _themeMode.value = mode
        context?.applicationContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.edit()?.putString(KEY_THEME_MODE, mode.name)?.apply()
    }

    fun setAiResponseLanguage(context: Context?, language: String) {
        val clean = language.trim().ifBlank { "English" }
        _aiResponseLanguage.value = clean
        context?.applicationContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.edit()?.putString(KEY_AI_LANGUAGE, clean)?.apply()
    }

    fun cycleAiResponseLanguage(context: Context?): String {
        val options = SUPPORTED_LANGUAGES.map { it.aiLanguageName }.distinct()
        val currentIdx = options.indexOfFirst { it.equals(_aiResponseLanguage.value, ignoreCase = true) }
        val next = options[(currentIdx + 1) % options.size]
        setAiResponseLanguage(context, next)
        return next
    }

    fun setSttLanguageTag(context: Context?, tag: String) {
        val clean = tag.trim().ifBlank { "en-US" }
        _sttLanguageTag.value = clean
        TtsManager.setLanguageTag(clean)
        context?.applicationContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.edit()?.putString(KEY_STT_LANGUAGE_TAG, clean)?.apply()
    }

    fun setTtsSpeechRate(context: Context?, rate: Float) {
        val clamped = rate.coerceIn(0.5f, 2.0f)
        _ttsSpeechRate.value = clamped
        TtsManager.setSpeechRate(clamped)
        context?.applicationContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.edit()?.putFloat(KEY_TTS_SPEECH_RATE, clamped)?.apply()
    }

    fun setTtsSpeechPitch(context: Context?, pitch: Float) {
        val clamped = pitch.coerceIn(0.5f, 2.0f)
        _ttsSpeechPitch.value = clamped
        TtsManager.setSpeechPitch(clamped)
        context?.applicationContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.edit()?.putFloat(KEY_TTS_SPEECH_PITCH, clamped)?.apply()
    }

    fun setListeningCaptureMode(context: Context?, mode: ListeningCaptureMode) {
        _listeningCaptureMode.value = mode
        context?.applicationContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.edit()?.putString(KEY_LISTENING_MODE, mode.name)?.apply()
    }

    fun setBatterySaverMode(context: Context?, enabled: Boolean) {
        _batterySaverMode.value = enabled
        context?.applicationContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.edit()?.putBoolean(KEY_BATTERY_SAVER, enabled)?.apply()
    }

    fun setPowerSaverMode(context: Context?, enabled: Boolean) {
        _powerSaverMode.value = enabled
        context?.applicationContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.edit()?.putBoolean(KEY_POWER_SAVER_WAKE, enabled)?.apply()
    }

    fun setWakeSensitivity(context: Context?, level: WakeSensitivityLevel) {
        _wakeSensitivity.value = level
        context?.applicationContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.edit()?.putString(KEY_WAKE_SENSITIVITY, level.name)?.apply()
    }

    fun setSpeechDetectionSensitivity(context: Context?, sensitivity: Float): Float {
        val clamped = ((sensitivity.coerceIn(MIN_SPEECH_SENSITIVITY, MAX_SPEECH_SENSITIVITY) * 100f).toInt() / 100f)
        _speechDetectionSensitivity.value = clamped
        context?.applicationContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.edit()?.putFloat(KEY_SPEECH_DETECTION_SENSITIVITY, clamped)?.apply()
        return clamped
    }

    fun setSpeechSensitivityPreset(context: Context?, preset: SpeechSensitivityPreset) {
        setSpeechDetectionSensitivity(context, preset.levelValue)
    }

    fun resolveSpeechSensitivityPreset(sensitivity: Float = _speechDetectionSensitivity.value): SpeechSensitivityPreset {
        return when {
            sensitivity <= 0.42f -> SpeechSensitivityPreset.FOCUSED
            sensitivity >= 0.75f -> SpeechSensitivityPreset.HIGH
            else -> SpeechSensitivityPreset.BALANCED
        }
    }

    /**
     * Maps speech detection sensitivity (0.20..1.00) to the live uncertainty highlight cutoff
     * (0.62 at min sensitivity, 0.45 at default 0.60, 0.28 at max sensitivity 1.00).
     */
    fun doubtHighlightThreshold(sensitivity: Float = _speechDetectionSensitivity.value): Float {
        val clamped = sensitivity.coerceIn(MIN_SPEECH_SENSITIVITY, MAX_SPEECH_SENSITIVITY)
        val normalized = (clamped - MIN_SPEECH_SENSITIVITY) / (MAX_SPEECH_SENSITIVITY - MIN_SPEECH_SENSITIVITY)
        return (0.62f - normalized * 0.34f).coerceIn(0.25f, 0.65f)
    }

    fun setAiPersona(context: Context?, persona: AiPersonaPreset) {
        _aiPersona.value = persona
        context?.applicationContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.edit()?.putString(KEY_AI_PERSONA_PRESET, persona.name)?.apply()
    }

    fun isValidCustomPersonaInput(name: String, instructions: String): Boolean {
        val cleanName = name.trim()
        val cleanPrompt = instructions.trim()
        return cleanName.length in 2..40 && cleanPrompt.length in 6..500
    }

    fun setCustomPersona(context: Context?, name: String, instructions: String): Boolean {
        val cleanName = name.replace(Regex("\\s+"), " ").trim().take(40)
        val cleanPrompt = instructions.trim().take(500)
        if (cleanName.length < 2 || cleanPrompt.length < 6) return false
        _customPersonaName.value = cleanName
        _customPersonaPrompt.value = cleanPrompt
        _aiPersona.value = AiPersonaPreset.CUSTOM
        context?.applicationContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.edit()
            ?.putString(KEY_CUSTOM_PERSONA_NAME, cleanName)
            ?.putString(KEY_CUSTOM_PERSONA_PROMPT, cleanPrompt)
            ?.putString(KEY_AI_PERSONA_PRESET, AiPersonaPreset.CUSTOM.name)
            ?.apply()
        return true
    }

    fun activePersonaDisplayName(): String {
        return if (_aiPersona.value == AiPersonaPreset.CUSTOM) {
            _customPersonaName.value.ifBlank { AiPersonaPreset.CUSTOM.label }
        } else {
            _aiPersona.value.label
        }
    }

    fun activePersonaInstruction(): String {
        val preset = _aiPersona.value
        if (preset == AiPersonaPreset.CUSTOM) {
            val customName = _customPersonaName.value.ifBlank { DEFAULT_CUSTOM_PERSONA_NAME }
            val customPrompt = _customPersonaPrompt.value.trim()
            return if (customPrompt.isNotBlank()) {
                "Adopt the user's custom AI persona \"$customName\": $customPrompt"
            } else {
                AiPersonaPreset.ACADEMIC_TUTOR.systemInstruction
            }
        }
        return preset.systemInstruction
    }

    fun setLowPowerMode(context: Context?, enabled: Boolean) {
        _lowPowerMode.value = enabled
        context?.applicationContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.edit()?.putBoolean(KEY_LOW_POWER_MODE, enabled)?.apply()
    }

    fun setClarificationMode(context: Context?, mode: String) {
        val clean = if (mode.equals("CONVERSATION", ignoreCase = true)) "CONVERSATION" else "PRIVATE"
        _clarificationMode.value = clean
        context?.applicationContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.edit()?.putString(KEY_CLARIFICATION_MODE, clean)?.apply()
    }

    fun setExplanationDepth(context: Context?, depth: String) {
        val clean = EXPLANATION_DEPTH_OPTIONS.firstOrNull { it.equals(depth.trim(), ignoreCase = true) } ?: "Balanced"
        _explanationDepth.value = clean
        context?.applicationContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.edit()?.putString(KEY_EXPLANATION_DEPTH, clean)?.apply()
    }

    fun setNotifySummaries(context: Context?, enabled: Boolean) {
        _notifySummaries.value = enabled
        context?.applicationContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.edit()?.putBoolean(KEY_NOTIFY_SUMMARIES, enabled)?.apply()
    }

    fun setVibrationFeedback(context: Context?, enabled: Boolean) {
        _vibrationFeedback.value = enabled
        context?.applicationContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.edit()?.putBoolean(KEY_VIBRATION_FEEDBACK, enabled)?.apply()
    }

    fun setOfflineMode(context: Context?, enabled: Boolean) {
        _offlineMode.value = enabled
        context?.applicationContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.edit()?.putBoolean(KEY_OFFLINE_MODE, enabled)?.apply()
    }

    fun setAutoCleanup30Days(context: Context?, enabled: Boolean) {
        _autoCleanup30Days.value = enabled
        context?.applicationContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.edit()?.putBoolean(KEY_AUTO_CLEANUP_30_DAYS, enabled)?.apply()
    }

    fun isDefaultTag(tag: String): Boolean {
        return DEFAULT_TAGS.any { it.equals(tag.trim(), ignoreCase = true) }
    }

    fun addCustomTag(context: Context?, tag: String): String? {
        val clean = tag.replace(",", " ").replace(Regex("\\s+"), " ").trim().take(28)
        if (clean.isBlank()) return null
        val existing = _customTags.value.firstOrNull { it.equals(clean, ignoreCase = true) }
        if (existing != null) return existing
        val updated = (_customTags.value + clean).distinctBy { it.lowercase() }
        _customTags.value = updated
        persistCustomTags(context, updated)
        return clean
    }

    fun removeCustomTag(context: Context?, tag: String): Boolean {
        val clean = tag.trim()
        if (clean.isBlank() || isDefaultTag(clean)) return false
        val updated = _customTags.value.filterNot { it.equals(clean, ignoreCase = true) }
        if (updated.size == _customTags.value.size) return false
        _customTags.value = updated
        persistCustomTags(context, updated)
        return true
    }

    private fun persistCustomTags(context: Context?, tags: List<String>) {
        val arr = JSONArray()
        tags.forEach { arr.put(it) }
        context?.applicationContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.edit()?.putString(KEY_CUSTOM_TAGS, arr.toString())?.apply()
    }

    fun recordCloudSync(context: Context?, timestampMillis: Long = System.currentTimeMillis()) {
        _lastCloudSyncTimestamp.value = timestampMillis
        context?.applicationContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.edit()?.putLong(KEY_LAST_CLOUD_SYNC, timestampMillis)?.apply()
    }

    fun setAutoCloudSyncEnabled(context: Context?, enabled: Boolean) {
        _autoCloudSyncEnabled.value = enabled
        context?.applicationContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.edit()?.putBoolean(KEY_AUTO_CLOUD_SYNC, enabled)?.apply()
    }

    fun isValidWakeNicknameInput(raw: String): Boolean {
        val clean = WakeWordDetector.sanitizeNickname(raw)
        return clean.length >= 2 && clean.length <= 32
    }

    fun setWakeNickname(
        context: Context?,
        nickname: String,
        updatedAtMillis: Long = System.currentTimeMillis()
    ): String {
        val clean = WakeWordDetector.sanitizeNickname(nickname).ifBlank { DEFAULT_WAKE_NICKNAME }
        val safeTs = updatedAtMillis.coerceAtLeast(1L)
        _wakeNickname.value = clean
        _wakeNicknameUpdatedAtMillis.value = safeTs
        context?.applicationContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.edit()
            ?.putString(KEY_WAKE_NICKNAME, clean)
            ?.putLong(KEY_WAKE_NICKNAME_UPDATED_AT, safeTs)
            ?.apply()
        return clean
    }

    fun addCustomTriggerKeyword(context: Context?, rawKeyword: String): Boolean {
        val clean = WakeWordDetector.sanitizeNickname(rawKeyword)
        if (!isValidWakeNicknameInput(clean)) return false
        if (clean.equals(_wakeNickname.value, ignoreCase = true)) return false
        val current = _customTriggerKeywords.value
        if (current.any { it.equals(clean, ignoreCase = true) }) return false
        if (current.size >= MAX_CUSTOM_TRIGGER_KEYWORDS) return false
        val updated = current + clean
        setCustomTriggerKeywords(context, updated)
        return true
    }

    fun removeCustomTriggerKeyword(context: Context?, keyword: String) {
        val updated = _customTriggerKeywords.value.filterNot { it.equals(keyword, ignoreCase = true) }
        setCustomTriggerKeywords(context, updated)
    }

    fun setCustomTriggerKeywords(context: Context?, keywords: List<String>) {
        val sanitized = keywords.map { WakeWordDetector.sanitizeNickname(it) }
            .filter { isValidWakeNicknameInput(it) && !it.equals(_wakeNickname.value, ignoreCase = true) }
            .distinctBy { it.lowercase() }
            .take(MAX_CUSTOM_TRIGGER_KEYWORDS)
        _customTriggerKeywords.value = sanitized
        val json = JSONArray().apply {
            sanitized.forEach { put(it) }
        }.toString()
        context?.applicationContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.edit()?.putString(KEY_CUSTOM_TRIGGER_KEYWORDS, json)?.apply()
    }

    fun setRequireWakeGreetingPrefix(context: Context?, required: Boolean) {
        _requireWakeGreetingPrefix.value = required
        context?.applicationContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.edit()?.putBoolean(KEY_REQUIRE_WAKE_GREETING, required)?.apply()
    }

    fun resetWakeTriggerSettings(context: Context?) {
        setWakeNickname(context, DEFAULT_WAKE_NICKNAME)
        setCustomTriggerKeywords(context, emptyList())
        setRequireWakeGreetingPrefix(context, false)
    }

    fun detectConfiguredWake(
        transcript: String,
        sensitivity: WakeSensitivityLevel = WakeSensitivityLevel.HIGH
    ): WakeWordMatch {
        return WakeWordDetector.detectWakeNickname(
            transcript = transcript,
            configuredNickname = _wakeNickname.value,
            sensitivity = sensitivity,
            alternateKeywords = _customTriggerKeywords.value,
            requireGreetingPrefix = _requireWakeGreetingPrefix.value
        )
    }

    fun detectConfiguredWakeInCandidates(
        candidates: List<String>,
        sensitivity: WakeSensitivityLevel = WakeSensitivityLevel.HIGH
    ): WakeWordMatch? {
        return WakeWordDetector.detectInCandidates(
            candidates = candidates,
            configuredNickname = _wakeNickname.value,
            sensitivity = sensitivity,
            alternateKeywords = _customTriggerKeywords.value,
            requireGreetingPrefix = _requireWakeGreetingPrefix.value
        )
    }

    private fun parseTriggerKeywordsJson(raw: String): List<String> {
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val value = WakeWordDetector.sanitizeNickname(arr.optString(i))
                    if (isValidWakeNicknameInput(value)) add(value)
                }
            }.distinctBy { it.lowercase() }.take(MAX_CUSTOM_TRIGGER_KEYWORDS)
        } catch (_: Exception) {
            emptyList()
        }
    }

    /**
     * Applies synced Firebase UserProfile preferences when the cloud record is newer than
     * any local edit (or when the user has not yet customized their nickname locally).
     */
    fun applyRemoteUserProfile(
        context: Context?,
        wakeNickname: String,
        preferredVoiceSectionName: String,
        wakeWordEnabled: Boolean?,
        lockScreenAccessEnabled: Boolean?,
        remoteUpdatedAtMillis: Long
    ): Boolean {
        val cleanRemoteNick = WakeWordDetector.sanitizeNickname(wakeNickname)
        if (cleanRemoteNick.isBlank()) return false
        val localUpdated = _wakeNicknameUpdatedAtMillis.value
        val shouldAdopt = localUpdated == 0L || remoteUpdatedAtMillis > localUpdated
        if (!shouldAdopt) return false

        val safeRemoteTs = remoteUpdatedAtMillis.coerceAtLeast(1L)
        _wakeNickname.value = cleanRemoteNick
        _wakeNicknameUpdatedAtMillis.value = safeRemoteTs

        val resolvedSection = runCatching { VoiceTargetSection.valueOf(preferredVoiceSectionName) }
            .getOrDefault(_preferredVoiceSection.value)
        _preferredVoiceSection.value = resolvedSection

        val editor = context?.applicationContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)?.edit()
        editor?.putString(KEY_WAKE_NICKNAME, cleanRemoteNick)
        editor?.putLong(KEY_WAKE_NICKNAME_UPDATED_AT, safeRemoteTs)
        editor?.putString(KEY_PREFERRED_VOICE_SECTION, resolvedSection.name)
        if (wakeWordEnabled != null) {
            _wakeWordEnabled.value = wakeWordEnabled
            editor?.putBoolean(KEY_WAKE_WORD_ENABLED, wakeWordEnabled)
        }
        if (lockScreenAccessEnabled != null) {
            _lockScreenAccessEnabled.value = lockScreenAccessEnabled
            editor?.putBoolean(KEY_LOCK_SCREEN_ACCESS, lockScreenAccessEnabled)
        }
        editor?.apply()
        return true
    }

    fun setWakeWordEnabled(context: Context?, enabled: Boolean) {
        _wakeWordEnabled.value = enabled
        context?.applicationContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.edit()?.putBoolean(KEY_WAKE_WORD_ENABLED, enabled)?.apply()
    }

    fun setWakeWordAutoLaunchVoice(context: Context?, enabled: Boolean) {
        _wakeWordAutoLaunchVoice.value = enabled
        context?.applicationContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.edit()?.putBoolean(KEY_WAKE_AUTO_LAUNCH_VOICE, enabled)?.apply()
    }

    fun setWakeSoundFeedbackEnabled(context: Context?, enabled: Boolean) {
        _wakeSoundFeedbackEnabled.value = enabled
        context?.applicationContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.edit()?.putBoolean(KEY_WAKE_SOUND_FEEDBACK, enabled)?.apply()
    }

    fun setPreferredVoiceSection(context: Context?, section: VoiceTargetSection) {
        _preferredVoiceSection.value = section
        context?.applicationContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.edit()?.putString(KEY_PREFERRED_VOICE_SECTION, section.name)?.apply()
    }

    fun setLockScreenAccessEnabled(context: Context?, enabled: Boolean) {
        _lockScreenAccessEnabled.value = enabled
        context?.applicationContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.edit()?.putBoolean(KEY_LOCK_SCREEN_ACCESS, enabled)?.apply()
    }

    fun setOperatingMode(context: Context?, mode: OperatingMode) {
        _operatingMode.value = mode
        context?.applicationContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.edit()?.putString(KEY_OPERATING_MODE, mode.name)?.apply()
    }

    fun setConversationAnalysisScope(context: Context?, scope: ConversationAnalysisScope) {
        _conversationAnalysisScope.value = scope
        context?.applicationContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.edit()?.putString(KEY_CONVERSATION_SCOPE, scope.name)?.apply()
    }

    fun setClassroomConsentGranted(context: Context?, granted: Boolean) {
        _classroomConsentGranted.value = granted
        context?.applicationContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.edit()?.putBoolean(KEY_CLASSROOM_CONSENT, granted)?.apply()
    }

    fun setUniversalConsentGranted(context: Context?, granted: Boolean) {
        _universalConsentGranted.value = granted
        context?.applicationContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.edit()?.putBoolean(KEY_UNIVERSAL_CONSENT, granted)?.apply()
    }

    fun setActiveListeningSessionMode(context: Context?, mode: ActiveListeningSessionMode) {
        _activeListeningSessionMode.value = mode
        context?.applicationContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.edit()?.putString(KEY_ACTIVE_LISTENING_SESSION, mode.name)?.apply()
    }

    private fun parseTagsJson(raw: String): List<String> {
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val value = arr.optString(i).trim()
                    if (value.isNotBlank()) add(value)
                }
            }
        } catch (_: Exception) {
            DEFAULT_TAGS
        }
    }
}
