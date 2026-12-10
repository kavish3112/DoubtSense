package com.example.ai

import android.content.Context
import com.example.util.AppPreferencesManager
import kotlinx.coroutines.flow.StateFlow

/**
 * The three adaptive operating modes of DoubtSense 2.0 sharing a unified intelligence engine.
 */
enum class OperatingMode(
    val displayName: String,
    val shortLabel: String,
    val subtitle: String
) {
    PERSONAL_LEARNING(
        displayName = "Personal Learning Mode",
        shortLabel = "Personal",
        subtitle = "Tracks concept mastery, detects prerequisite gaps, and verifies understanding."
    ),
    UNIVERSAL_CONVERSATION(
        displayName = "Universal Conversation Mode",
        shortLabel = "Universal",
        subtitle = "Privately senses technical, study-group, or meeting confusion without unrequested interruption."
    ),
    CLASSROOM_INTELLIGENCE(
        displayName = "Classroom Intelligence Mode",
        shortLabel = "Classroom",
        subtitle = "Collects anonymised, aggregated session confusion with explicit participant consent."
    )
}

/**
 * Controls whose speech is analyzed in Universal Conversation Mode so questions spoken
 * by other participants are never wrongly treated as the user's own confusion unless opted in.
 */
enum class ConversationAnalysisScope(
    val label: String,
    val description: String
) {
    OWN_SPEECH_ONLY(
        label = "Own Speech Only",
        description = "Analyses only your own spoken questions and typed doubts."
    ),
    CONSENTING_CONVERSATION(
        label = "Consenting Conversation",
        description = "Analyses multi-speaker technical, meeting, or study-group speech with participant consent."
    )
}

data class ModeCapabilities(
    val mode: OperatingMode,
    val analysisScope: ConversationAnalysisScope,
    val classroomConsentGranted: Boolean,
    val universalConsentGranted: Boolean,
    val trackPersonalLearnerProfile: Boolean,
    val allowUnsolicitedAutoSpeak: Boolean,
    val requireExplicitConsentToListen: Boolean,
    val anonymizeParticipants: Boolean,
    val strictTechnicalFilter: Boolean
)

/**
 * Shared coordinator governing operating-mode capabilities, privacy consent gates,
 * interruption rules, and prompt adaptation across all DoubtSense 2.0 layers.
 */
object OperatingModeController {
    val activeMode: StateFlow<OperatingMode> = AppPreferencesManager.operatingMode
    val conversationScope: StateFlow<ConversationAnalysisScope> = AppPreferencesManager.conversationAnalysisScope
    val classroomConsentGranted: StateFlow<Boolean> = AppPreferencesManager.classroomConsentGranted
    val universalConsentGranted: StateFlow<Boolean> = AppPreferencesManager.universalConsentGranted

    fun selectMode(context: Context?, mode: OperatingMode) {
        AppPreferencesManager.setOperatingMode(context, mode)
    }

    fun selectConversationScope(context: Context?, scope: ConversationAnalysisScope) {
        AppPreferencesManager.setConversationAnalysisScope(context, scope)
    }

    fun setClassroomConsentGranted(context: Context?, granted: Boolean) {
        AppPreferencesManager.setClassroomConsentGranted(context, granted)
    }

    fun setUniversalConsentGranted(context: Context?, granted: Boolean) {
        AppPreferencesManager.setUniversalConsentGranted(context, granted)
    }

    fun getCapabilities(
        mode: OperatingMode = activeMode.value,
        scope: ConversationAnalysisScope = conversationScope.value,
        classroomConsent: Boolean = classroomConsentGranted.value,
        universalConsent: Boolean = universalConsentGranted.value
    ): ModeCapabilities {
        val needsConsent = when (mode) {
            OperatingMode.PERSONAL_LEARNING -> false
            OperatingMode.UNIVERSAL_CONVERSATION -> scope == ConversationAnalysisScope.CONSENTING_CONVERSATION
            OperatingMode.CLASSROOM_INTELLIGENCE -> true
        }
        return ModeCapabilities(
            mode = mode,
            analysisScope = scope,
            classroomConsentGranted = classroomConsent,
            universalConsentGranted = universalConsent,
            trackPersonalLearnerProfile = mode == OperatingMode.PERSONAL_LEARNING,
            allowUnsolicitedAutoSpeak = mode == OperatingMode.PERSONAL_LEARNING,
            requireExplicitConsentToListen = needsConsent,
            anonymizeParticipants = mode == OperatingMode.CLASSROOM_INTELLIGENCE,
            strictTechnicalFilter = true
        )
    }

    /**
     * Prevents secret ambient recording in Classroom Mode or multi-speaker Universal Mode
     * unless explicit participant consent has been confirmed.
     */
    fun canStartAmbientListening(
        mode: OperatingMode = activeMode.value,
        scope: ConversationAnalysisScope = conversationScope.value,
        classroomConsent: Boolean = classroomConsentGranted.value,
        universalConsent: Boolean = universalConsentGranted.value
    ): Boolean {
        return when (mode) {
            OperatingMode.PERSONAL_LEARNING -> true
            OperatingMode.UNIVERSAL_CONVERSATION ->
                scope == ConversationAnalysisScope.OWN_SPEECH_ONLY || universalConsent
            OperatingMode.CLASSROOM_INTELLIGENCE -> classroomConsent
        }
    }

    /**
     * Never automatically speak answers aloud during Universal Conversation or Classroom sessions
     * unless the user explicitly taps Read Aloud / Listen.
     */
    fun shouldAllowAutoSpeak(
        mode: OperatingMode = activeMode.value,
        userExplicitlyRequested: Boolean = false
    ): Boolean {
        if (userExplicitlyRequested) return true
        return mode == OperatingMode.PERSONAL_LEARNING
    }

    fun getConsentStatusBannerText(
        mode: OperatingMode = activeMode.value,
        scope: ConversationAnalysisScope = conversationScope.value,
        classroomConsent: Boolean = classroomConsentGranted.value,
        universalConsent: Boolean = universalConsentGranted.value,
        isMicActive: Boolean = false
    ): String {
        return when (mode) {
            OperatingMode.PERSONAL_LEARNING -> if (isMicActive) {
                "Personal Learning active • Visible mic on • Tracks concept gaps & understanding"
            } else {
                "Personal Learning ready • Adaptive gaps & prerequisite tracking enabled"
            }
            OperatingMode.UNIVERSAL_CONVERSATION -> when {
                scope == ConversationAnalysisScope.OWN_SPEECH_ONLY ->
                    "Private mode • Analyses own speech only • Auto-interruptions off"
                universalConsent ->
                    "Consenting conversation active • Suggestions stay private without auto-TTS"
                else ->
                    "Confirm participant consent before analysing full multi-speaker conversation"
            }
            OperatingMode.CLASSROOM_INTELLIGENCE -> if (classroomConsent) {
                "Classroom consent active • Anonymised aggregation only • No student ranking"
            } else {
                "Participant consent required before starting Classroom Intelligence listening"
            }
        }
    }

    fun buildModePromptContext(
        mode: OperatingMode = activeMode.value,
        scope: ConversationAnalysisScope = conversationScope.value
    ): String {
        return when (mode) {
            OperatingMode.PERSONAL_LEARNING ->
                "Operating Mode: PERSONAL_LEARNING. Identify core concept, potential missing prerequisite concepts, and provide clear learning progression."
            OperatingMode.UNIVERSAL_CONVERSATION ->
                "Operating Mode: UNIVERSAL_CONVERSATION (${scope.label}). Distinguish genuine conceptual confusion from casual dialogue. Keep suggestions concise and private."
            OperatingMode.CLASSROOM_INTELLIGENCE ->
                "Operating Mode: CLASSROOM_INTELLIGENCE. Focus strictly on academic/technical subject confusion and shared conceptual bottlenecks. Do not reference or rank individuals."
        }
    }
}
