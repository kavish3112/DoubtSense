package com.example.util

import android.content.Context
import kotlinx.coroutines.flow.StateFlow

data class SupportedLanguageOption(
    val displayLabel: String,
    val aiResponseLanguage: String,
    val sttLocaleTag: String
)

/**
 * Coordinates user language preferences for speech recognition and bilingual/code-switched explanations.
 */
object LanguagePreferenceManager {

    val SUPPORTED_OPTIONS: List<SupportedLanguageOption> = listOf(
        SupportedLanguageOption("English (Auto STEM)", "English", "en-US"),
        SupportedLanguageOption("Hindi / Hinglish", "Hindi", "hi-IN"),
        SupportedLanguageOption("Spanish (Español)", "Spanish", "es-ES"),
        SupportedLanguageOption("French (Français)", "French", "fr-FR"),
        SupportedLanguageOption("German (Deutsch)", "German", "de-DE"),
        SupportedLanguageOption("Tamil (தமிழ்)", "Tamil", "ta-IN")
    )

    val aiResponseLanguage: StateFlow<String>
        get() = AppPreferencesManager.aiResponseLanguage

    val sttLanguageTag: StateFlow<String>
        get() = AppPreferencesManager.sttLanguageTag

    fun selectLanguage(context: Context?, option: SupportedLanguageOption) {
        AppPreferencesManager.setAiResponseLanguage(context, option.aiResponseLanguage)
        AppPreferencesManager.setSttLanguageTag(context, option.sttLocaleTag)
    }

    fun resolveLanguageDisplayLabel(codeOrName: String): String {
        return SUPPORTED_OPTIONS.firstOrNull {
            it.aiResponseLanguage.equals(codeOrName, ignoreCase = true) ||
                it.sttLocaleTag.equals(codeOrName, ignoreCase = true)
        }?.displayLabel ?: codeOrName.ifBlank { "English" }
    }
}
