package com.example.data.model

import com.example.ai.OperatingMode
import org.json.JSONArray
import org.json.JSONObject

/**
 * Semantic doubt categories for DoubtSense 2.0 hybrid classification.
 */
enum class DoubtCategory(
    val label: String,
    val requiresIntervention: Boolean
) {
    DIRECT_QUESTION("Direct question", true),
    INDIRECT_DOUBT("Indirect doubt", true),
    CONCEPTUAL_CONFUSION("Conceptual confusion", true),
    CLARIFICATION_REQUEST("Clarification request", true),
    POSSIBLE_MISCONCEPTION("Possible misconception", true),
    MISSING_PREREQUISITE("Missing prerequisite", true),
    REQUEST_FOR_EXAMPLE("Request for an example", true),
    ORDINARY_CONVERSATION("Ordinary conversation requiring no intervention", false);

    companion object {
        fun fromRaw(raw: String?): DoubtCategory? {
            val clean = raw?.trim()?.lowercase()?.replace("-", "_")?.replace(" ", "_") ?: return null
            if (clean.isBlank()) return null
            return when {
                clean.contains("ordinary") || clean.contains("no_intervention") || clean.contains("chitchat") ->
                    ORDINARY_CONVERSATION
                clean.contains("prerequisite") -> MISSING_PREREQUISITE
                clean.contains("misconception") -> POSSIBLE_MISCONCEPTION
                clean.contains("example") -> REQUEST_FOR_EXAMPLE
                clean.contains("clarification") || clean.contains("clarify") -> CLARIFICATION_REQUEST
                clean.contains("confusion") -> CONCEPTUAL_CONFUSION
                clean.contains("indirect") -> INDIRECT_DOUBT
                clean.contains("direct") || clean.contains("question") -> DIRECT_QUESTION
                else -> entries.firstOrNull { it.name.equals(clean, ignoreCase = true) }
            }
        }
    }
}

/**
 * Validated, structured classification record emitted by the Shared Intelligence Engine.
 * Note: [heuristicConfidence] is a heuristic model/signal score, NOT a scientifically calibrated probability.
 */
data class StructuredDoubtClassification(
    val originalTranscript: String,
    val relevantContext: String,
    val subject: String,
    val topic: String,
    val mainConcept: String,
    val doubtCategory: DoubtCategory,
    val userIntent: String,
    val heuristicConfidence: Float,
    val confidenceLabel: String,
    val possiblePrerequisiteConcepts: List<String>,
    val recommendedNextAction: String,
    val operatingMode: OperatingMode = OperatingMode.PERSONAL_LEARNING,
    val detectedLanguage: String = "English",
    val isDuplicateFragment: Boolean = false
)

sealed interface JsonValidationResult<out T> {
    data class Valid<T>(val value: T) : JsonValidationResult<T>
    data class Invalid(val reason: String) : JsonValidationResult<Nothing>
}

data class ValidatedAiDoubtPayload(
    val isDoubt: Boolean,
    val subject: String,
    val topic: String,
    val mainConcept: String,
    val intent: String,
    val importantConcepts: List<String>,
    val doubtType: String,
    val doubtCategory: DoubtCategory?,
    val doubtSnippet: String,
    val quickAnswer: String,
    val detailedAnswer: String,
    val notificationSummary: String,
    val isAmbiguous: Boolean,
    val clarificationQuestion: String?,
    val suggestedOptions: List<String>,
    val referenceMaterials: String,
    val conversationSuggestions: String,
    val heuristicConfidence: Float,
    val verificationStatus: String,
    val verificationSources: List<VerificationSource>,
    val smartReplies: List<String>,
    val flaggedSegments: List<String>,
    val clarificationQuestions: List<String>,
    val possiblePrerequisiteConcepts: List<String>,
    val recommendedNextAction: String
)

/**
 * Validates AI-generated JSON strictly before DoubtSense 2.0 intelligence components act on it.
 */
object IntelligenceJsonValidator {

    fun validateAndParseAiDoubtJson(
        rawJson: String,
        originalTranscript: String
    ): JsonValidationResult<ValidatedAiDoubtPayload> {
        if (rawJson.isBlank()) return JsonValidationResult.Invalid("Blank JSON payload")

        return try {
            val json = JSONObject(rawJson)
            if (!json.has("isDoubt")) {
                return JsonValidationResult.Invalid("Missing required 'isDoubt' field")
            }
            val rawIsDoubt = json.opt("isDoubt")
            val isDoubt = when (rawIsDoubt) {
                is Boolean -> rawIsDoubt
                is String -> rawIsDoubt.equals("true", ignoreCase = true)
                else -> return JsonValidationResult.Invalid("Invalid 'isDoubt' field type")
            }

            val rawConfidence = json.optDouble("confidence", 0.85)
            if (rawConfidence.isNaN() || rawConfidence.isInfinite()) {
                return JsonValidationResult.Invalid("Non-finite confidence value")
            }
            val clampedConfidence = rawConfidence.toFloat().coerceIn(0f, 1f)

            val subject = json.optString("subject", "General Academic").trim()
                .ifBlank { "General Academic" }
            val topic = json.optString("topic", "Concept Analysis").trim()
                .ifBlank { "Concept Analysis" }
            val mainConcept = json.optString("mainConcept", "").trim()
                .ifBlank { topic }
            val intent = json.optString("intent", "Understand $topic").trim()
                .ifBlank { "Understand $topic" }
            val doubtType = json.optString("doubtType", "Working principle").trim()
                .ifBlank { "Working principle" }
            val doubtCategory = DoubtCategory.fromRaw(json.optString("doubtCategory", ""))
            val doubtSnippet = json.optString("doubtSnippet", originalTranscript).trim()
                .ifBlank { originalTranscript }
            val quickAnswer = json.optString("quickAnswer", "").trim()
            val detailedAnswer = json.optString("detailedAnswer", quickAnswer).trim()
                .ifBlank { quickAnswer }
            val notificationSummary = json.optString("notificationSummary", "$topic: $quickAnswer").trim()
                .ifBlank { "$topic: $quickAnswer" }

            if (isDoubt && quickAnswer.isBlank()) {
                return JsonValidationResult.Invalid("Doubt flagged true without quickAnswer")
            }

            val importantConcepts = parseStringArray(json.optJSONArray("importantConcepts"))
                .ifEmpty { listOf(mainConcept) }
            val options = parseStringArray(json.optJSONArray("suggestedOptions"))
                .ifEmpty { listOf("Core Principle", "Practical Example", "Step-by-step Walkthrough") }
            val smartReplies = parseStringArray(json.optJSONArray("smartReplies"))
            val flaggedSegments = parseStringArray(json.optJSONArray("flaggedSegments"))
            val clarificationQuestions = parseStringArray(json.optJSONArray("clarificationQuestions"))
            val prerequisites = parseStringArray(json.optJSONArray("possiblePrerequisiteConcepts"))

            val sources = mutableListOf<VerificationSource>()
            val sourcesArr = json.optJSONArray("verificationSources")
            if (sourcesArr != null) {
                for (i in 0 until sourcesArr.length()) {
                    val obj = sourcesArr.optJSONObject(i) ?: continue
                    val title = obj.optString("title", "").trim()
                    val url = obj.optString("url", "").trim()
                    val excerpt = obj.optString("excerpt", "").trim()
                    if (title.isNotBlank() && (url.startsWith("https://") || url.startsWith("http://"))) {
                        sources.add(VerificationSource(title = title, url = url, excerpt = excerpt))
                    }
                }
            }

            val clarificationQ = json.optString("clarificationQuestion", "")
                .trim()
                .takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }

            JsonValidationResult.Valid(
                ValidatedAiDoubtPayload(
                    isDoubt = isDoubt,
                    subject = subject,
                    topic = topic,
                    mainConcept = mainConcept,
                    intent = intent,
                    importantConcepts = importantConcepts,
                    doubtType = doubtType,
                    doubtCategory = doubtCategory,
                    doubtSnippet = doubtSnippet,
                    quickAnswer = quickAnswer,
                    detailedAnswer = detailedAnswer,
                    notificationSummary = notificationSummary,
                    isAmbiguous = json.optBoolean("isAmbiguous", false),
                    clarificationQuestion = clarificationQ,
                    suggestedOptions = options,
                    referenceMaterials = json.optString("referenceMaterials", "Recommended study references on $topic.").trim(),
                    conversationSuggestions = json.optString(
                        "conversationSuggestions",
                        "Could you elaborate on how $topic behaves in practice?"
                    ).trim(),
                    heuristicConfidence = clampedConfidence,
                    verificationStatus = json.optString("verificationStatus", "").trim(),
                    verificationSources = sources,
                    smartReplies = smartReplies,
                    flaggedSegments = flaggedSegments,
                    clarificationQuestions = clarificationQuestions,
                    possiblePrerequisiteConcepts = prerequisites,
                    recommendedNextAction = json.optString("recommendedNextAction", "").trim()
                )
            )
        } catch (e: Exception) {
            JsonValidationResult.Invalid(e.message ?: "Malformed JSON")
        }
    }

    private fun parseStringArray(array: JSONArray?): List<String> {
        if (array == null) return emptyList()
        val result = mutableListOf<String>()
        for (i in 0 until array.length()) {
            val item = array.optString(i, "").trim()
            if (item.isNotBlank() && !item.equals("null", ignoreCase = true)) {
                result.add(item)
            }
        }
        return result.distinct()
    }
}
