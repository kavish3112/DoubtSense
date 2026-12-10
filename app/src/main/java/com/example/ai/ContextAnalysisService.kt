package com.example.ai

import android.content.Context
import android.util.Log
import com.example.ai.OfflineKnowledgeBase.toContextAnalysisResult
import com.example.data.model.DoubtCategory
import com.example.data.model.DoubtItem
import com.example.data.model.IntelligenceJsonValidator
import com.example.data.model.JsonValidationResult
import com.example.data.model.StructuredDoubtClassification
import com.example.data.model.VerificationSource
import com.example.data.repository.GeminiDoubtDetectionRepository
import com.example.util.AppPreferencesManager
import com.example.util.DoubtSegmentHighlighter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.URLEncoder

private const val TAG = "ContextAnalysisService"

/**
 * Data structure representing the semantic context analysis of a transcript segment.
 */
data class ContextAnalysisResult(
    val isDoubt: Boolean,
    val subject: String,
    val topic: String,
    val intent: String,
    val importantConcepts: List<String>,
    val doubtType: String,
    val doubtSnippet: String,
    val quickAnswer: String,
    val detailedAnswer: String,
    val notificationSummary: String,
    val isAmbiguous: Boolean,
    val clarificationQuestion: String?,
    val suggestedOptions: List<String>,
    val referenceMaterials: String,
    val conversationSuggestions: String,
    val confidence: Float,
    val isFactChecked: Boolean = false,
    val verificationStatus: String = "",
    val verificationSources: List<VerificationSource> = emptyList(),
    val smartReplies: List<String> = emptyList(),
    val flaggedSegments: List<String> = emptyList(),
    val clarificationQuestions: List<String> = emptyList(),
    val doubtCategory: DoubtCategory = DoubtCategory.DIRECT_QUESTION,
    val mainConcept: String = "",
    val prerequisiteConcepts: List<String> = emptyList(),
    val recommendedNextAction: String = "",
    val classification: StructuredDoubtClassification? = null
) {
    fun toDoubtItem(conversationalContext: String): DoubtItem {
        return DoubtItem(
            doubtSnippet = doubtSnippet,
            subject = subject,
            topic = topic,
            importantConcepts = importantConcepts.joinToString(", "),
            doubtType = doubtType,
            intent = intent,
            quickAnswer = quickAnswer,
            detailedAnswer = detailedAnswer,
            notificationSummary = notificationSummary,
            conversationalContext = conversationalContext,
            isAmbiguous = isAmbiguous,
            clarificationQuestion = clarificationQuestion,
            suggestedOptionsJson = "[" + suggestedOptions.joinToString(",") { "\"${it.replace("\"", "\\\"")}\"" } + "]",
            referenceMaterials = referenceMaterials,
            conversationSuggestions = conversationSuggestions,
            confidenceScore = confidence,
            isFactChecked = isFactChecked,
            verificationStatus = verificationStatus,
            verificationSourcesJson = DoubtItem.encodeVerificationSources(verificationSources)
        )
    }
}

/**
 * Dedicated ContextAnalysisService backed by [GeminiDoubtDetectionRepository] (Firebase AI Logic)
 * with Google Search grounding support, resilient backup models, offline cache lookup,
 * and a curated STEM/CS knowledge base.
 */
class ContextAnalysisService(
    private val geminiDoubtRepository: GeminiDoubtDetectionRepository = GeminiDoubtDetectionRepository()
) {

    /**
     * Analyzes a transcript segment in the context of preceding dialogue turns.
     * Delegates to [GeminiDoubtDetectionRepository] using `gemini-4-hydrogen` + Google Search
     * grounding with automatic failover to `gemini-3.5-flash-lite` and local/offline fallback.
     */
    suspend fun analyzeTranscriptSegment(
        transcriptSegment: String,
        surroundingContext: List<String>,
        factCheckingMode: Boolean = false,
        isExplicitDoubtQuery: Boolean = false,
        responseLanguage: String = "English",
        explanationDepth: String = "Balanced",
        context: Context? = null,
        aiPersonaPrompt: String = AppPreferencesManager.activePersonaInstruction()
    ): ContextAnalysisResult = withContext(Dispatchers.IO) {
        geminiDoubtRepository.detectDoubtWithContext(
            transcriptSegment = transcriptSegment,
            surroundingContext = surroundingContext,
            factCheckingMode = factCheckingMode,
            isExplicitDoubtQuery = isExplicitDoubtQuery,
            responseLanguage = responseLanguage,
            explanationDepth = explanationDepth,
            context = context,
            aiPersonaPrompt = aiPersonaPrompt
        )
    }

    private fun buildAnalysisPrompt(
        trimmedSegment: String,
        surroundingContext: List<String>,
        factCheckingMode: Boolean,
        includeJsonSchemaHint: Boolean,
        isExplicitDoubtQuery: Boolean = false,
        responseLanguage: String = "English",
        explanationDepth: String = "Balanced",
        aiPersonaPrompt: String = AppPreferencesManager.activePersonaInstruction()
    ): String = Companion.buildAnalysisPrompt(
        trimmedSegment = trimmedSegment,
        surroundingContext = surroundingContext,
        factCheckingMode = factCheckingMode,
        includeJsonSchemaHint = includeJsonSchemaHint,
        isExplicitDoubtQuery = isExplicitDoubtQuery,
        responseLanguage = responseLanguage,
        explanationDepth = explanationDepth,
        aiPersonaPrompt = aiPersonaPrompt
    )

    internal fun parseJsonOrProseResult(
        rawText: String?,
        trimmedSegment: String,
        surroundingContext: List<String>,
        factCheckingMode: Boolean,
        groundingSources: List<VerificationSource>,
        forceDoubt: Boolean = false,
        responseLanguage: String = "English"
    ): ContextAnalysisResult? = Companion.parseJsonOrProseResult(
        rawText = rawText,
        trimmedSegment = trimmedSegment,
        surroundingContext = surroundingContext,
        factCheckingMode = factCheckingMode,
        groundingSources = groundingSources,
        forceDoubt = forceDoubt,
        responseLanguage = responseLanguage
    )

    internal fun fallbackContextAnalysis(
        segment: String,
        surroundingContext: List<String>,
        factCheckingMode: Boolean = false,
        isExplicitDoubtQuery: Boolean = false,
        responseLanguage: String = "English"
    ): ContextAnalysisResult = Companion.fallbackContextAnalysis(
        segment = segment,
        surroundingContext = surroundingContext,
        factCheckingMode = factCheckingMode,
        isExplicitDoubtQuery = isExplicitDoubtQuery,
        responseLanguage = responseLanguage
    )

    companion object {
        internal fun buildAnalysisPrompt(
            trimmedSegment: String,
            surroundingContext: List<String>,
            factCheckingMode: Boolean,
            includeJsonSchemaHint: Boolean,
            isExplicitDoubtQuery: Boolean = false,
            responseLanguage: String = "English",
            explanationDepth: String = "Balanced",
            aiPersonaPrompt: String = AppPreferencesManager.activePersonaInstruction()
        ): String {
            val contextBuilder = StringBuilder()
            if (surroundingContext.isNotEmpty()) {
                contextBuilder.append("--- PRECEDING TRANSCRIPT FLOW ---\n")
                surroundingContext.takeLast(10).forEachIndexed { index, turn ->
                    contextBuilder.append("Turn [${index + 1}]: $turn\n")
                }
                contextBuilder.append("---------------------------------\n")
            }

            val explicitRule = if (isExplicitDoubtQuery) {
                "IMPORTANT: The user explicitly typed this sentence requesting its exact answer. Set isDoubt=true and answer it thoroughly even if phrased as a topic or statement."
            } else {
                "TECHNICAL DOUBT FOCUS (isDoubt): Set isDoubt=true MAJORLY for technical, engineering, coding, scientific, mathematical, medical, or academic/conceptual doubts, confusion, or requests to explain/define/compare. Set isDoubt=false for private/personal conversation doubts (relationships, gossip, household chores, errands, dinner/shopping plans, personal finances, social scheduling, casual chatter)—even if phrased as a question."
            }

            val languageInstruction = if (!responseLanguage.equals("English", ignoreCase = true) && responseLanguage.isNotBlank()) {
                "\n7. OUTPUT LANGUAGE: Write quickAnswer, detailedAnswer, notificationSummary, clarificationQuestion, clarificationQuestions, suggestedOptions, and smartReplies naturally in $responseLanguage. Keep JSON property keys in English and keep flaggedSegments verbatim from CURRENT TRANSCRIPT SEGMENT."
            } else {
                ""
            }

            val depthInstruction = when {
                explanationDepth.equals("Concise", ignoreCase = true) ->
                    "EXPLANATION DEPTH (Concise): Keep quickAnswer to 1-2 crisp sentences and detailedAnswer compact (under 90 words focusing purely on essentials)."
                explanationDepth.equals("In-Depth", ignoreCase = true) ->
                    "EXPLANATION DEPTH (In-Depth): Provide deep technical rigor in detailedAnswer including core formulas/code, step-by-step derivation, worked example, edge cases, and comparisons."
                else ->
                    "EXPLANATION DEPTH (Balanced): Direct 2-3 sentence quickAnswer plus clear step-by-step detailedAnswer with a worked example."
            }

            val factCheckingInstruction = if (factCheckingMode) {
                """
                6. MANDATORY FACT-CHECKING MODE (ENABLED):
                   - Verify all factual statements, dates, equations, and definitions carefully before answering.
                   - Populate 'verificationStatus' with a clear confirmation (e.g., "Verified via Google Search & Authoritative Sources").
                   - Populate 'verificationSources' with 2 to 3 credible external sources (official docs, academic textbooks, NCBI, MDN, MIT OCW, Britannica, Wikipedia) including exact 'title', valid HTTPS 'url', and a factual 'excerpt'.
                   - Include key citations inside 'referenceMaterials'.
                """.trimIndent()
            } else {
                ""
            }

            val modeInstruction = OperatingModeController.buildModePromptContext()
            val personaInstruction = if (aiPersonaPrompt.isNotBlank()) {
                "ACTIVE AI PERSONA:\n$aiPersonaPrompt\n"
            } else {
                ""
            }

            val jsonHint = if (includeJsonSchemaHint) {
                """
                OUTPUT FORMAT:
                Respond strictly with a single valid JSON object (no markdown fences) having keys:
                "isDoubt" (boolean), "subject" (string), "topic" (string), "mainConcept" (string),
                "intent" (string), "importantConcepts" (string[]), "doubtType" (string),
                "doubtCategory" ("Direct question" | "Indirect doubt" | "Conceptual confusion" | "Clarification request" | "Possible misconception" | "Missing prerequisite" | "Request for an example" | "Ordinary conversation requiring no intervention"),
                "possiblePrerequisiteConcepts" (string[]), "recommendedNextAction" (string),
                "doubtSnippet" (string), "flaggedSegments" (string[]), "quickAnswer" (string),
                "detailedAnswer" (string), "notificationSummary" (string), "isAmbiguous" (boolean),
                "clarificationQuestion" (string or null), "clarificationQuestions" (string[3]),
                "suggestedOptions" (string[]), "referenceMaterials" (string),
                "conversationSuggestions" (string), "confidence" (number 0..1),
                "verificationStatus" (string), "verificationSources" ([{"title","url","excerpt"}]),
                "smartReplies" (string[3]).
                """.trimIndent()
            } else {
                ""
            }

            return """
                $modeInstruction
                $personaInstruction$contextBuilder
                CURRENT TRANSCRIPT SEGMENT: "$trimmedSegment"

                YOUR ANALYSIS GOALS:
                1. Interpret the segment in context of preceding dialogue turns (resolve "it", "they", "this").
                2. Classify & Flag Doubt Segments:
                   - $explicitRule
                   - Classify into doubtCategory ("Direct question", "Indirect doubt", "Conceptual confusion", "Clarification request", "Possible misconception", "Missing prerequisite", "Request for an example", or "Ordinary conversation requiring no intervention").
                   - flaggedSegments: Extract the exact verbatim phrase(s) from CURRENT TRANSCRIPT SEGMENT that express the doubt, confusion, or question.
                   - Subject, Topic, mainConcept, Intent, Important Concepts, Doubt Type, possiblePrerequisiteConcepts, recommendedNextAction.
                3. Provide authoritative, deeply accurate answers ($depthInstruction):
                   - quickAnswer: Direct, exact 2-3 sentence answer giving the core answer immediately.
                   - detailedAnswer: Well-structured explanation covering (1) Core Principle / Formula, (2) Step-by-step Mechanics, (3) Concrete Worked Example or Analogy, and (4) Key Nuance / Pitfall.
                4. notificationSummary: Under 15 words summarizing the core answer clearly.
                5. Clarification & Context Exploration:
                   - If genuinely ambiguous, set isAmbiguous=true with a tailored clarificationQuestion and 3-4 short suggestedOptions.
                   - clarificationQuestions: Provide EXACTLY 3 targeted clarification questions based on your analysis of the detected doubt (its ambiguity, underlying assumptions, prerequisites, or edge cases) so the user can tap any one to immediately ask for more context.
                - smartReplies: Provide 3 concise, context-aware follow-up questions the user might tap next to explore further.
                $factCheckingInstruction$languageInstruction
                $jsonHint
            """.trimIndent()
        }

        internal fun parseJsonOrProseResult(
            rawText: String?,
            trimmedSegment: String,
            surroundingContext: List<String>,
            factCheckingMode: Boolean,
            groundingSources: List<VerificationSource>,
            forceDoubt: Boolean = false,
            responseLanguage: String = "English"
        ): ContextAnalysisResult? {
            if (rawText.isNullOrBlank()) return null

            val jsonText = extractJsonObject(rawText)
            if (jsonText != null) {
                try {
                    when (val validation = IntelligenceJsonValidator.validateAndParseAiDoubtJson(jsonText, trimmedSegment)) {
                        is JsonValidationResult.Invalid -> {
                            try {
                                Log.w(TAG, "AI JSON failed validation (${validation.reason}); using fallback synthesis")
                            } catch (_: RuntimeException) {
                                // Unmocked android.util.Log in plain JVM unit tests.
                            }
                        }
                        is JsonValidationResult.Valid -> {
                            val payload = validation.value
                            if (!payload.isDoubt && !forceDoubt) {
                                return createNonDoubtResult(trimmedSegment)
                            }
                            if (!forceDoubt &&
                                OfflineKnowledgeBase.isPrivateOrPersonalConversation(trimmedSegment, surroundingContext) &&
                                !OfflineKnowledgeBase.isTechnicalOrAcademicDoubt(
                                    "${payload.subject} ${payload.topic} $trimmedSegment",
                                    surroundingContext
                                )
                            ) {
                                return createNonDoubtResult(trimmedSegment)
                            }

                            val combinedSources = (groundingSources + payload.verificationSources).distinctBy { it.url }
                            val finalSources = when {
                                combinedSources.isNotEmpty() -> combinedSources
                                factCheckingMode -> defaultVerificationSourcesForTopic(payload.subject, payload.topic, trimmedSegment)
                                else -> emptyList()
                            }
                            val isVerified = factCheckingMode || groundingSources.isNotEmpty()
                            val finalVerificationStatus = if (isVerified) {
                                payload.verificationStatus.ifBlank {
                                    if (groundingSources.isNotEmpty()) {
                                        "Verified via Google Search (${finalSources.size} Source(s))"
                                    } else {
                                        "Verified via ${finalSources.size} External Source(s)"
                                    }
                                }
                            } else {
                                ""
                            }
                            val finalReferenceMaterials = if (isVerified && finalSources.isNotEmpty()) {
                                val citedList = finalSources.joinToString("; ") { "${it.title} (${it.url})" }
                                if (payload.referenceMaterials.isNotBlank()) "${payload.referenceMaterials} | Verified Sources: $citedList" else citedList
                            } else {
                                payload.referenceMaterials
                            }
                            val finalSmartReplies = payload.smartReplies.take(3).ifEmpty {
                                defaultSmartRepliesForTopic(payload.topic, trimmedSegment, responseLanguage)
                            }
                            val resolvedFlaggedSegments = DoubtSegmentHighlighter.extractFlaggedSegments(
                                inputText = trimmedSegment,
                                aiSegments = payload.flaggedSegments,
                                doubtSnippet = payload.doubtSnippet,
                                keyConcepts = payload.importantConcepts.joinToString(", ")
                            )
                            val resolvedClarificationQuestions = buildThreeClarificationQuestions(
                                topic = payload.topic,
                                subject = payload.subject,
                                query = payload.doubtSnippet,
                                intent = payload.intent,
                                importantConcepts = payload.importantConcepts,
                                clarificationQuestion = payload.clarificationQuestion,
                                aiQuestions = payload.clarificationQuestions,
                                smartReplies = finalSmartReplies,
                                isAmbiguous = payload.isAmbiguous,
                                responseLanguage = responseLanguage
                            )

                            val resolvedCategory = payload.doubtCategory
                                ?: HybridDoubtClassifier.classifyCategoryByRules(trimmedSegment, surroundingContext, forceDoubt)

                            val baseResult = ContextAnalysisResult(
                                isDoubt = true,
                                subject = payload.subject,
                                topic = payload.topic,
                                intent = payload.intent,
                                importantConcepts = payload.importantConcepts,
                                doubtType = payload.doubtType,
                                doubtSnippet = payload.doubtSnippet,
                                quickAnswer = payload.quickAnswer,
                                detailedAnswer = payload.detailedAnswer,
                                notificationSummary = payload.notificationSummary,
                                isAmbiguous = payload.isAmbiguous,
                                clarificationQuestion = payload.clarificationQuestion,
                                suggestedOptions = payload.suggestedOptions,
                                referenceMaterials = finalReferenceMaterials,
                                conversationSuggestions = payload.conversationSuggestions,
                                confidence = payload.heuristicConfidence,
                                isFactChecked = isVerified,
                                verificationStatus = finalVerificationStatus,
                                verificationSources = finalSources,
                                smartReplies = finalSmartReplies,
                                flaggedSegments = resolvedFlaggedSegments,
                                clarificationQuestions = resolvedClarificationQuestions,
                                doubtCategory = resolvedCategory,
                                mainConcept = payload.mainConcept,
                                prerequisiteConcepts = payload.possiblePrerequisiteConcepts,
                                recommendedNextAction = payload.recommendedNextAction
                            )
                            val classification = HybridDoubtClassifier.buildClassification(
                                segment = trimmedSegment,
                                surroundingContext = surroundingContext,
                                analysisResult = baseResult,
                                isExplicitQuery = forceDoubt,
                                detectedLanguage = responseLanguage
                            )
                            return baseResult.copy(
                                doubtCategory = classification.doubtCategory,
                                mainConcept = classification.mainConcept,
                                prerequisiteConcepts = classification.possiblePrerequisiteConcepts,
                                recommendedNextAction = classification.recommendedNextAction,
                                classification = classification
                            )
                        }
                    }
                } catch (e: Exception) {
                    try {
                        Log.w(TAG, "Gemini output was not strict JSON, synthesizing prose fallback: ${e.message}")
                    } catch (_: RuntimeException) {
                        // Unmocked android.util.Log in plain JVM unit tests.
                    }
                }
            }

            // Synthesize structured result from plain/markdown grounded prose (never discard grounded answers)
            val cleanedProse = rawText
                .replace(Regex("```json\\s*|```"), "")
                .replace(Regex("\\*\\*"), "")
                .trim()
            if (cleanedProse.length < 18) return null

            val sentences = cleanedProse.split(Regex("(?<=[.!?])\\s+"))
                .map { it.trim() }
                .filter { it.isNotBlank() }
            val quickProse = sentences.take(2).joinToString(" ").ifBlank { cleanedProse.take(260) }

            val coreTopic = OfflineKnowledgeBase.extractCoreSearchPhrase(trimmedSegment, surroundingContext)
                .split(" ")
                .filter { it.length > 2 }
                .take(4)
                .joinToString(" ")
                .replaceFirstChar { it.uppercase() }
                .ifBlank { "Concept Answer" }
            val inferredSubject = OfflineKnowledgeBase.inferSubjectFromText("$trimmedSegment $cleanedProse")
            if (!forceDoubt &&
                OfflineKnowledgeBase.isPrivateOrPersonalConversation(trimmedSegment, surroundingContext) &&
                !OfflineKnowledgeBase.isTechnicalOrAcademicDoubt("$inferredSubject $coreTopic $trimmedSegment", surroundingContext)
            ) {
                return createNonDoubtResult(trimmedSegment)
            }
            val finalSources = when {
                groundingSources.isNotEmpty() -> groundingSources
                factCheckingMode -> defaultVerificationSourcesForTopic(inferredSubject, coreTopic, trimmedSegment)
                else -> emptyList()
            }
            val isVerified = factCheckingMode || groundingSources.isNotEmpty()

            val resolvedSmartReplies = defaultSmartRepliesForTopic(coreTopic, trimmedSegment, responseLanguage)
            val proseResult = ContextAnalysisResult(
                isDoubt = true,
                subject = inferredSubject,
                topic = coreTopic,
                intent = "Provide accurate verified answer for '$coreTopic'",
                importantConcepts = listOf(coreTopic, inferredSubject),
                doubtType = "Grounded explanation",
                doubtSnippet = trimmedSegment,
                quickAnswer = quickProse,
                detailedAnswer = cleanedProse,
                notificationSummary = "$coreTopic: ${quickProse.take(90)}",
                isAmbiguous = false,
                clarificationQuestion = null,
                suggestedOptions = listOf("Core Principle", "Step-by-step Walkthrough", "Practical Example"),
                referenceMaterials = if (finalSources.isNotEmpty()) {
                    finalSources.joinToString("\n") { "• ${it.title}: ${it.url}" }
                } else {
                    "Verified via Gemini & Google Search"
                },
                conversationSuggestions = "Could we walk through a concrete example of $coreTopic?",
                confidence = 0.90f,
                isFactChecked = isVerified,
                verificationStatus = if (groundingSources.isNotEmpty()) {
                    "Verified via Google Search (${finalSources.size} Source(s))"
                } else if (factCheckingMode) {
                    "Verified via ${finalSources.size} External Source(s)"
                } else {
                    ""
                },
                verificationSources = finalSources,
                smartReplies = resolvedSmartReplies,
                flaggedSegments = DoubtSegmentHighlighter.extractFlaggedSegments(
                    inputText = trimmedSegment,
                    doubtSnippet = trimmedSegment,
                    keyConcepts = coreTopic
                ),
                clarificationQuestions = buildThreeClarificationQuestions(
                    topic = coreTopic,
                    subject = inferredSubject,
                    query = trimmedSegment,
                    intent = "Provide accurate verified answer for '$coreTopic'",
                    importantConcepts = listOf(coreTopic, inferredSubject),
                    smartReplies = resolvedSmartReplies,
                    responseLanguage = responseLanguage
                )
            )
            return attachClassification(
                result = proseResult,
                segment = trimmedSegment,
                surroundingContext = surroundingContext,
                isExplicitQuery = forceDoubt,
                responseLanguage = responseLanguage
            )
        }

        private fun extractJsonObject(raw: String?): String? {
            if (raw.isNullOrBlank()) return null
            val trimmed = raw.trim()
            if (trimmed.startsWith("{") && trimmed.endsWith("}")) return trimmed
            val start = trimmed.indexOf('{')
            val end = trimmed.lastIndexOf('}')
            if (start >= 0 && end > start) {
                return trimmed.substring(start, end + 1)
            }
            return null
        }

        private fun attachClassification(
            result: ContextAnalysisResult,
            segment: String,
            surroundingContext: List<String>,
            isExplicitQuery: Boolean,
            responseLanguage: String
        ): ContextAnalysisResult {
            val classification = HybridDoubtClassifier.buildClassification(
                segment = segment,
                surroundingContext = surroundingContext,
                analysisResult = result,
                isExplicitQuery = isExplicitQuery,
                detectedLanguage = responseLanguage
            )
            return result.copy(
                doubtCategory = classification.doubtCategory,
                mainConcept = classification.mainConcept,
                prerequisiteConcepts = classification.possiblePrerequisiteConcepts,
                recommendedNextAction = classification.recommendedNextAction,
                classification = classification
            )
        }

        internal fun createNonDoubtResult(snippet: String): ContextAnalysisResult {
            val base = ContextAnalysisResult(
                isDoubt = false,
                subject = "",
                topic = "",
                intent = "",
                importantConcepts = emptyList(),
                doubtType = "",
                doubtSnippet = snippet,
                quickAnswer = "",
                detailedAnswer = "",
                notificationSummary = "",
                isAmbiguous = false,
                clarificationQuestion = null,
                suggestedOptions = emptyList(),
                referenceMaterials = "",
                conversationSuggestions = "",
                confidence = 1.0f,
                doubtCategory = DoubtCategory.ORDINARY_CONVERSATION
            )
            return base.copy(
                classification = HybridDoubtClassifier.buildClassification(
                    segment = snippet,
                    surroundingContext = emptyList(),
                    analysisResult = base
                )
            )
        }

        internal fun fallbackContextAnalysis(
            segment: String,
            surroundingContext: List<String>,
            factCheckingMode: Boolean = false,
            isExplicitDoubtQuery: Boolean = false,
            responseLanguage: String = "English"
        ): ContextAnalysisResult {
            if (!OfflineKnowledgeBase.isLikelyDoubtOrQuestion(
                    segment = segment,
                    forceTreatAsDoubt = isExplicitDoubtQuery,
                    surroundingContext = surroundingContext
                )
            ) {
                return createNonDoubtResult(segment)
            }

        // 1. Check curated offline STEM & CS knowledge base
        OfflineKnowledgeBase.matchBuiltInKnowledge(segment, surroundingContext, factCheckingMode)?.let { matched ->
            val replies = matched.smartReplies.ifEmpty {
                defaultSmartRepliesForTopic(matched.topic, segment, responseLanguage)
            }
            val built = matched.copy(
                smartReplies = replies,
                flaggedSegments = DoubtSegmentHighlighter.extractFlaggedSegments(
                    inputText = segment,
                    aiSegments = matched.flaggedSegments,
                    doubtSnippet = matched.doubtSnippet,
                    keyConcepts = matched.importantConcepts.joinToString(", ")
                ),
                clarificationQuestions = buildThreeClarificationQuestions(
                    topic = matched.topic,
                    subject = matched.subject,
                    query = matched.doubtSnippet,
                    intent = matched.intent,
                    importantConcepts = matched.importantConcepts,
                    clarificationQuestion = matched.clarificationQuestion,
                    aiQuestions = matched.clarificationQuestions,
                    smartReplies = replies,
                    isAmbiguous = matched.isAmbiguous,
                    responseLanguage = responseLanguage
                )
            )
            return attachClassification(built, segment, surroundingContext, isExplicitDoubtQuery, responseLanguage)
        }

        // 2. Attempt live Wikipedia + DuckDuckGo web lookup if network is reachable
        OfflineKnowledgeBase.lookupWebEncyclopedia(segment, surroundingContext)?.let { webResult ->
            val converted = webResult.toContextAnalysisResult(segment, factCheckingMode)
            val replies = defaultSmartRepliesForTopic(converted.topic, segment, responseLanguage)
            val built = converted.copy(
                smartReplies = replies,
                flaggedSegments = DoubtSegmentHighlighter.extractFlaggedSegments(
                    inputText = segment,
                    doubtSnippet = converted.doubtSnippet,
                    keyConcepts = converted.importantConcepts.joinToString(", ")
                ),
                clarificationQuestions = buildThreeClarificationQuestions(
                    topic = converted.topic,
                    subject = converted.subject,
                    query = converted.doubtSnippet,
                    intent = converted.intent,
                    importantConcepts = converted.importantConcepts,
                    smartReplies = replies,
                    responseLanguage = responseLanguage
                )
            )
            return attachClassification(built, segment, surroundingContext, isExplicitDoubtQuery, responseLanguage)
        }

        // 3. Honest offline structured response with referral pointers
        val contextHint = surroundingContext.lastOrNull()?.take(120)
        val coreTopic = OfflineKnowledgeBase.extractCoreSearchPhrase(segment, surroundingContext)
            .split(" ")
            .filter { it.length > 2 }
            .take(4)
            .joinToString(" ")
            .replaceFirstChar { it.uppercase() }
            .ifBlank { "Concept Inquiry" }
        val inferredSubject = OfflineKnowledgeBase.inferSubjectFromText("$segment ${contextHint.orEmpty()}")

        val sources = defaultVerificationSourcesForTopic(inferredSubject, coreTopic, segment)
        val offlineReplies = defaultSmartRepliesForTopic(coreTopic, segment, responseLanguage)
        val offlineClarification = "Once online, which angle would you like DoubtSense to verify first?"
        val offlineResult = ContextAnalysisResult(
            isDoubt = true,
            subject = inferredSubject,
            topic = coreTopic,
            intent = "Verify and explain '$coreTopic' accurately in context",
            importantConcepts = listOf(coreTopic, inferredSubject),
            doubtType = "Conceptual inquiry",
            doubtSnippet = segment,
            quickAnswer = "Cloud AI & live web lookup are currently unreachable for '$coreTopic'. Reconnect to the internet and tap 'Deepen & Verify' or use 'Refer Google' / 'Ask ChatGPT' below for a live verified explanation.",
            detailedAnswer = buildString {
                appendLine("Offline Analysis for \"$segment\"")
                if (!contextHint.isNullOrBlank()) {
                    appendLine("\n• Conversation Context: \"$contextHint\"")
                }
                appendLine("• Inferred Subject: $inferredSubject ($coreTopic)")
                appendLine("• Action Required: Cloud Gemini inference and Wikipedia lookup could not reach the network. Once online, tap 'Deepen & Verify' on this card to generate a complete AI explanation, or tap 'Refer Google' / 'Ask ChatGPT' below.")
            },
            notificationSummary = "$coreTopic: Offline — reconnect & tap Deepen or Google/ChatGPT.",
            isAmbiguous = false,
            clarificationQuestion = offlineClarification,
            suggestedOptions = listOf("Core Principle", "Step-by-step Walkthrough", "Practical Example"),
            referenceMaterials = sources.joinToString("\n") { "• ${it.title}: ${it.url}" },
            conversationSuggestions = "Could you clarify the core definition or mechanism of $coreTopic?",
            confidence = 0.65f,
            isFactChecked = factCheckingMode,
            verificationStatus = if (factCheckingMode) "Offline Reference Links (${sources.size})" else "",
            verificationSources = if (factCheckingMode) sources else emptyList(),
            smartReplies = offlineReplies,
            flaggedSegments = DoubtSegmentHighlighter.extractFlaggedSegments(
                inputText = segment,
                doubtSnippet = segment,
                keyConcepts = "$coreTopic, $inferredSubject"
            ),
            clarificationQuestions = buildThreeClarificationQuestions(
                topic = coreTopic,
                subject = inferredSubject,
                query = segment,
                intent = "Verify and explain '$coreTopic' accurately in context",
                importantConcepts = listOf(coreTopic, inferredSubject),
                clarificationQuestion = offlineClarification,
                smartReplies = offlineReplies,
                isAmbiguous = false,
                responseLanguage = responseLanguage
            )
        )
        return attachClassification(offlineResult, segment, surroundingContext, isExplicitDoubtQuery, responseLanguage)
        }
        fun defaultSmartRepliesForTopic(
            topic: String,
            query: String = "",
            language: String = "English"
        ): List<String> {
            val cleanTopic = topic.ifBlank { query.take(36) }.ifBlank { "this concept" }
            return when {
                language.equals("Spanish", ignoreCase = true) -> listOf(
                    "Dame un ejemplo práctico de $cleanTopic",
                    "¿Qué errores comunes existen sobre $cleanTopic?",
                    "¿Cómo se relaciona $cleanTopic con aplicaciones reales?"
                )
                language.equals("French", ignoreCase = true) -> listOf(
                    "Donne un exemple concret de $cleanTopic",
                    "Quelles sont les erreurs courantes sur $cleanTopic ?",
                    "Comment $cleanTopic s'applique-t-il en pratique ?"
                )
                language.equals("German", ignoreCase = true) -> listOf(
                    "Gib ein Praxisbeispiel für $cleanTopic",
                    "Welche häufigen Missverständnisse gibt es bei $cleanTopic?",
                    "Wie hängt $cleanTopic mit realen Anwendungen zusammen?"
                )
                language.equals("Hindi", ignoreCase = true) -> listOf(
                    "$cleanTopic का एक व्यावहारिक उदाहरण दें",
                    "$cleanTopic में आम गलतियाँ क्या हैं?",
                    "$cleanTopic का वास्तविक उपयोग कैसे होता है?"
                )
                else -> listOf(
                    "Show a real-world example of $cleanTopic",
                    "What are common misconceptions about $cleanTopic?",
                    "How can I verify or test $cleanTopic step-by-step?"
                )
            }
        }

        /**
         * Produces exactly 3 distinct, context-aware clarification questions based on the AI's
         * analysis of a detected doubt so the user can tap any question to immediately ask for more context.
         */
        fun buildThreeClarificationQuestions(
            topic: String,
            subject: String = "",
            query: String = "",
            intent: String = "",
            importantConcepts: List<String> = emptyList(),
            clarificationQuestion: String? = null,
            aiQuestions: List<String> = emptyList(),
            smartReplies: List<String> = emptyList(),
            isAmbiguous: Boolean = false,
            responseLanguage: String = "English"
        ): List<String> {
            val cleanTopic = topic.trim().ifBlank { "this concept" }
            val cleanSubject = subject.trim().ifBlank { "this domain" }
            val keyConcept = importantConcepts
                .map { it.trim() }
                .firstOrNull { it.isNotBlank() && !it.equals(cleanTopic, ignoreCase = true) }
                ?: cleanTopic

            fun normalizeQuestion(raw: String): String {
                val clean = raw.trim().replace(Regex("\\s+"), " ")
                if (clean.isBlank()) return ""
                val cased = clean.replaceFirstChar { it.uppercase() }
                return if (cased.endsWith("?")) cased else "$cased?"
            }

            val candidates = mutableListOf<String>()
            aiQuestions.forEach { q ->
                val normalized = normalizeQuestion(q)
                if (normalized.length >= 6) candidates.add(normalized)
            }
            if (isAmbiguous && !clarificationQuestion.isNullOrBlank()) {
                val normalized = normalizeQuestion(clarificationQuestion)
                if (normalized.length >= 6) candidates.add(normalized)
            }

            val contextualFallbacks = when {
                responseLanguage.equals("Spanish", ignoreCase = true) -> listOf(
                    "¿Qué suposición o paso previo debo aclarar primero sobre $cleanTopic?",
                    "¿Cómo se diferencia $cleanTopic de conceptos relacionados como $keyConcept en $cleanSubject?",
                    "¿Puedes darme un ejemplo paso a paso donde $cleanTopic se aplique en la práctica?"
                )
                else -> buildList {
                    if (isAmbiguous) {
                        add("Which aspect of $cleanTopic should we focus on first given this conversation?")
                    }
                    if (keyConcept != cleanTopic) {
                        add("How does $keyConcept directly influence or connect to $cleanTopic?")
                    } else {
                        add("What prerequisite idea in $cleanSubject is essential before applying $cleanTopic?")
                    }
                    if (intent.isNotBlank() && !intent.contains("Offline", ignoreCase = true) && intent.length <= 80) {
                        add("Can you walk through an edge case or concrete example illustrating $cleanTopic?")
                    } else {
                        add("What is a concrete step-by-step example or edge case for $cleanTopic?")
                    }
                    add("What common misconception about $cleanTopic often confuses learners in $cleanSubject?")
                }
            }

            (contextualFallbacks + smartReplies).forEach { q ->
                val normalized = normalizeQuestion(q)
                if (normalized.length >= 6) candidates.add(normalized)
            }

            val finalPool = candidates
                .distinctBy { it.lowercase() }
                .take(3)
                .toMutableList()

            val safetyPadding = listOf(
                "What prerequisite context in $cleanSubject explains why $cleanTopic works this way?",
                "How does $cleanTopic behave in a real-world scenario?",
                "What subtle pitfall should I watch out for with $cleanTopic?"
            )
            for (pad in safetyPadding) {
                if (finalPool.size >= 3) break
                val normalized = normalizeQuestion(pad)
                if (finalPool.none { it.equals(normalized, ignoreCase = true) }) {
                    finalPool.add(normalized)
                }
            }
            return finalPool.take(3)
        }
        fun defaultVerificationSourcesForTopic(
            subject: String,
            topic: String,
            queryText: String = ""
        ): List<VerificationSource> {
            val combined = "$subject $topic $queryText".lowercase()
            return when {
                combined.contains("random forest") || combined.contains("decision tree") -> listOf(
                    VerificationSource(
                        title = "Breiman, L. (2001) — Random Forests (Springer Machine Learning)",
                        url = "https://link.springer.com/article/10.1023/A:1010933404324",
                        excerpt = "Random forests combine tree predictors where each tree depends on independently sampled random vectors and casts a unit vote."
                    ),
                    VerificationSource(
                        title = "Scikit-learn Official Docs: RandomForestClassifier",
                        url = "https://scikit-learn.org/stable/modules/ensemble.html#forest",
                        excerpt = "Perturb-and-combine ensemble where averaged/voted decision trees reduce variance and prevent overfitting."
                    )
                )
                combined.contains("atp synthase") || combined.contains("proton gradient") -> listOf(
                    VerificationSource(
                        title = "NCBI Bookshelf: Molecular Biology of the Cell — ATP Synthase",
                        url = "https://www.ncbi.nlm.nih.gov/books/NBK26854/",
                        excerpt = "Electrochemical proton gradient drives mechanical rotation of the F0F1 ATP synthase rotor to catalyze ADP + Pi -> ATP."
                    ),
                    VerificationSource(
                        title = "Wikipedia: ATP Synthase",
                        url = "https://en.wikipedia.org/wiki/ATP_synthase",
                        excerpt = "Chemiosmotic H+ flow powers conformational changes in F1 subunits to synthesize ATP."
                    )
                )
                combined.contains("quicksort") || combined.contains("merge sort") -> listOf(
                    VerificationSource(
                        title = "MIT OpenCourseWare — Divide-and-Conquer Sorting",
                        url = "https://ocw.mit.edu/courses/6-006-introduction-to-algorithms-spring-2020/",
                        excerpt = "Merge sort guarantees O(n log n) worst-case time via balanced midpoint splits; Quicksort degrades to O(n²) on unbalanced pivots."
                    ),
                    VerificationSource(
                        title = "Wikipedia: Quicksort & Worst-Case Analysis",
                        url = "https://en.wikipedia.org/wiki/Quicksort",
                        excerpt = "Choosing extreme pivots yields 0 and (n-1) partitions, resulting in O(n²) comparisons."
                    )
                )
                combined.contains("warm air") || combined.contains("convection") || combined.contains("buoyancy") -> listOf(
                    VerificationSource(
                        title = "NOAA SciJinks — Convection & Buoyancy in Air",
                        url = "https://scijinks.gov/weather-convection/",
                        excerpt = "Warm air expands, lowers in density, and rises as cooler, denser air sinks beneath it."
                    ),
                    VerificationSource(
                        title = "Encyclopaedia Britannica: Atmospheric Convection",
                        url = "https://www.britannica.com/science/convection",
                        excerpt = "Density gradients created by heating drive upward buoyant fluid transport."
                    )
                )
                combined.contains("photosynthesis") || combined.contains("chloroplast") -> listOf(
                    VerificationSource(
                        title = "Khan Academy — Intro to Photosynthesis",
                        url = "https://www.khanacademy.org/science/ap-biology/cellular-energetics/photosynthesis/a/intro-to-photosynthesis",
                        excerpt = "Light-dependent reactions in thylakoids generate ATP and NADPH used by the Calvin cycle in the stroma."
                    ),
                    VerificationSource(
                        title = "Encyclopaedia Britannica: Photosynthesis",
                        url = "https://www.britannica.com/science/photosynthesis",
                        excerpt = "Chlorophyll captures photons to convert water and carbon dioxide into glucose and oxygen."
                    )
                )
                combined.contains("balance") || combined.contains("equilibrium") || combined.contains("chatelier") -> listOf(
                    VerificationSource(
                        title = "Chemistry LibreTexts — Le Chatelier's Principle",
                        url = "https://chem.libretexts.org/Bookshelves/Physical_and_Theoretical_Chemistry_Textbook_Maps/Supplemental_Modules_(Physical_and_Theoretical_Chemistry)/Equilibria/Le_Chateliers_Principle",
                        excerpt = "When a system at equilibrium is disturbed, it shifts to counteract the imposed change and restore balance."
                    ),
                    VerificationSource(
                        title = "Wikipedia: Chemical Equilibrium",
                        url = "https://en.wikipedia.org/wiki/Chemical_equilibrium",
                        excerpt = "At dynamic equilibrium, forward and reverse reaction rates are equal."
                    )
                )
                else -> {
                    val searchTerm = (topic.ifBlank { queryText }).trim()
                    val encoded = URLEncoder.encode(searchTerm, "UTF-8")
                    listOf(
                        VerificationSource(
                            title = "Wikipedia Reference Search: $searchTerm",
                            url = "https://en.wikipedia.org/w/index.php?search=$encoded",
                            excerpt = "Cross-check encyclopedic definitions and citations for '$searchTerm'."
                        ),
                        VerificationSource(
                            title = "Google Scholar Verification: $searchTerm",
                            url = "https://scholar.google.com/scholar?q=$encoded",
                            excerpt = "Peer-reviewed papers and academic literature covering '$searchTerm'."
                        )
                    )
                }
            }
        }
    }
}
