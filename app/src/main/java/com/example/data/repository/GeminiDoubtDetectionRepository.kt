package com.example.data.repository

import android.content.Context
import android.util.Log
import com.example.ai.ContextAnalysisResult
import com.example.ai.ContextAnalysisService
import com.example.ai.OfflineKnowledgeBase
import com.example.data.local.OfflineResponseCache
import com.example.data.model.VerificationSource
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.GenerateContentResponse
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.Tool
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

private const val TAG = "GeminiDoubtRepo"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
    "timed out",
    "timeout"
)

data class GeminiStreamOutput(
    val text: String,
    val groundingSources: List<VerificationSource> = emptyList()
)

interface GeminiDoubtModelClient {
    suspend fun streamStructuredJson(prompt: String): GeminiStreamOutput
    suspend fun streamStructuredFallbackJson(prompt: String): GeminiStreamOutput
    suspend fun streamGrounded(prompt: String): GeminiStreamOutput
    suspend fun streamLiteFreeform(prompt: String): GeminiStreamOutput
}

/**
 * Default Firebase AI Logic (Gemini) client initialized lazily and secured by Firebase App Check.
 * Uses `gemini-4-hydrogen` (ThinkingLevel.LOW) with automatic split-timeout failover to
 * `gemini-3.5-flash-lite` (ThinkingLevel.MINIMAL).
 */
class FirebaseAiDoubtClient : GeminiDoubtModelClient {

    private val expertSystemPrompt = content {
        text(
            """
            You are DoubtSense AI, an elite academic and technical tutor built for crystal-clear, factually verified explanations during live lectures, study groups, and engineering discussions.

            CORE STANDARDS FOR EVERY ANSWER:
            - ACCURACY FIRST: Never guess or give vague filler. State exact physical laws, mathematical formulas, algorithmic complexities, biological mechanisms, or software behavior precisely.
            - IMPRESSIVE CLARITY:
              1. quickAnswer: Deliver a crisp, high-signal 2-3 sentence answer that directly resolves the core confusion immediately without fluff.
              2. detailedAnswer: Structure a thorough, memorable explanation with:
                 (a) Core Mechanism / Formula,
                 (b) Step-by-Step Breakdown,
                 (c) Concrete Real-World Analogy or Worked Example,
                 (d) Common Misconception or Edge Case to avoid.
            - CONTEXTUAL INTELLIGENCE: Resolve pronouns ("they", "it", "that") using the preceding conversation turns.
            - HONESTY: If genuinely ambiguous, set isAmbiguous=true and provide a razor-sharp clarificationQuestion plus concrete selectable options.
            """.trimIndent()
        )
    }

    private val contextSchema = Schema.obj(
        properties = mapOf(
            "isDoubt" to Schema.boolean(
                description = "True if the transcript segment contains an expression of confusion, question, learning request, or uncertainty."
            ),
            "subject" to Schema.string(
                description = "The overarching discipline or domain (e.g. 'Machine Learning', 'Cellular Biology', 'Algorithms', 'Physics')."
            ),
            "topic" to Schema.string(
                description = "The specific topic being discussed deduced from transcript flow (e.g. 'Random Forest', 'ATP Synthase', 'Quicksort')."
            ),
            "intent" to Schema.string(
                description = "The speaker's specific intention or what they are confused about."
            ),
            "importantConcepts" to Schema.array(
                items = Schema.string(),
                description = "Key concepts mentioned in the surrounding transcript or needed for mastery."
            ),
            "doubtType" to Schema.string(
                description = "Type of doubt: 'Working principle', 'Mathematical derivation', 'Process flow', 'Implementation syntax', or 'Conceptual difference'."
            ),
            "doubtSnippet" to Schema.string(
                description = "The exact or condensed doubt statement from the transcript."
            ),
            "quickAnswer" to Schema.string(
                description = "Crisp, high-accuracy 2-3 sentence answer directly resolving the doubt."
            ),
            "detailedAnswer" to Schema.string(
                description = "Thorough, structured explanation with core mechanism/formula, step-by-step reasoning, concrete worked example, and key distinction."
            ),
            "notificationSummary" to Schema.string(
                description = "Short notification text (under 15 words) previewing the exact answer."
            ),
            "isAmbiguous" to Schema.boolean(
                description = "True if context is insufficient or requires user clarification."
            ),
            "clarificationQuestion" to Schema.string(
                description = "Tailored clarification question if ambiguous or incomplete, otherwise empty string.",
                nullable = true
            ),
            "suggestedOptions" to Schema.array(
                items = Schema.string(),
                description = "Selectable multiple choice options for user clarification."
            ),
            "referenceMaterials" to Schema.string(
                description = "Key references, textbooks, or official documentation sources."
            ),
            "conversationSuggestions" to Schema.string(
                description = "Suggested respectful question the user can ask aloud in the ongoing discussion."
            ),
            "confidence" to Schema.double(
                description = "Confidence in the context analysis from 0.0 to 1.0."
            ),
            "verificationStatus" to Schema.string(
                description = "When Fact-Checking Mode is enabled, state verification verdict."
            ),
            "verificationSources" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "title" to Schema.string(description = "Authoritative external source title or documentation name"),
                        "url" to Schema.string(description = "Direct verifiable HTTPS URL for the external reference"),
                        "excerpt" to Schema.string(description = "One-sentence factual verification note from this source")
                    )
                ),
                description = "External verification sources supporting the generated answer."
            ),
            "smartReplies" to Schema.array(
                items = Schema.string(),
                description = "3 short, context-aware follow-up questions the user can tap next."
            ),
            "flaggedSegments" to Schema.array(
                items = Schema.string(),
                description = "1 to 3 exact verbatim substrings from CURRENT TRANSCRIPT SEGMENT where the user expressed a doubt, confusion, or question."
            ),
            "clarificationQuestions" to Schema.array(
                items = Schema.string(),
                description = "Exactly 3 targeted clarification questions based on your analysis of the detected doubt so the user can tap one to immediately ask for deeper context."
            ),
            "doubtCategory" to Schema.string(
                description = "Category: Direct question, Indirect doubt, Conceptual confusion, Clarification request, Possible misconception, Missing prerequisite, Request for an example, or Ordinary conversation requiring no intervention."
            ),
            "mainConcept" to Schema.string(
                description = "Primary concept needed to resolve this doubt."
            ),
            "possiblePrerequisiteConcepts" to Schema.array(
                items = Schema.string(),
                description = "Foundational prerequisite concepts that help understand mainConcept."
            ),
            "recommendedNextAction" to Schema.string(
                description = "Suggested pedagogical next action such as explaining prerequisite first or providing worked example."
            )
        ),
        optionalProperties = listOf(
            "clarificationQuestion",
            "verificationStatus",
            "verificationSources",
            "smartReplies",
            "flaggedSegments",
            "clarificationQuestions",
            "doubtCategory",
            "mainConcept",
            "possiblePrerequisiteConcepts",
            "recommendedNextAction"
        )
    )

    private fun structuredConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = contextSchema
        maxOutputTokens = 4096
        temperature = 0.2f
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private fun freeformConfig(level: ThinkingLevel) = generationConfig {
        maxOutputTokens = 4096
        temperature = 0.2f
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val structuredPrimary by lazy {
        Firebase.ai.generativeModel(
            modelName = GeminiDoubtDetectionRepository.MODEL_PRIMARY,
            generationConfig = structuredConfig(ThinkingLevel.LOW),
            systemInstruction = expertSystemPrompt
        )
    }

    private val structuredFallback by lazy {
        Firebase.ai.generativeModel(
            modelName = GeminiDoubtDetectionRepository.MODEL_FALLBACK,
            generationConfig = structuredConfig(ThinkingLevel.MINIMAL),
            systemInstruction = expertSystemPrompt
        )
    }

    // Google Search grounded model omits responseSchema so Tool.googleSearch() executes natively
    private val groundedPrimary by lazy {
        Firebase.ai.generativeModel(
            modelName = GeminiDoubtDetectionRepository.MODEL_PRIMARY,
            generationConfig = freeformConfig(ThinkingLevel.LOW),
            tools = listOf(Tool.googleSearch()),
            systemInstruction = expertSystemPrompt
        )
    }

    private val liteFreeformFallback by lazy {
        Firebase.ai.generativeModel(
            modelName = GeminiDoubtDetectionRepository.MODEL_FALLBACK,
            generationConfig = freeformConfig(ThinkingLevel.MINIMAL),
            systemInstruction = expertSystemPrompt
        )
    }

    override suspend fun streamStructuredJson(prompt: String): GeminiStreamOutput =
        collectStream(structuredPrimary, prompt)

    override suspend fun streamStructuredFallbackJson(prompt: String): GeminiStreamOutput =
        collectStream(structuredFallback, prompt)

    override suspend fun streamGrounded(prompt: String): GeminiStreamOutput =
        collectStream(groundedPrimary, prompt)

    override suspend fun streamLiteFreeform(prompt: String): GeminiStreamOutput =
        collectStream(liteFreeformFallback, prompt)

    private suspend fun collectStream(model: GenerativeModel, prompt: String): GeminiStreamOutput {
        val buffer = StringBuilder()
        val collectedSources = LinkedHashMap<String, VerificationSource>()
        model.generateContentStream(prompt).collect { chunk ->
            val delta = chunk.text
            if (!delta.isNullOrEmpty()) {
                buffer.append(delta)
            }
            extractGroundingSources(chunk).forEach { src ->
                collectedSources.putIfAbsent(src.url, src)
            }
        }
        return GeminiStreamOutput(
            text = buffer.toString(),
            groundingSources = collectedSources.values.toList().take(4)
        )
    }

    private fun extractGroundingSources(response: GenerateContentResponse): List<VerificationSource> {
        return try {
            val chunks = response.candidates.firstOrNull()?.groundingMetadata?.groundingChunks.orEmpty()
            chunks.mapNotNull { chunk ->
                val web = chunk.web ?: return@mapNotNull null
                val url = web.uri?.trim().orEmpty()
                val title = web.title?.trim().orEmpty().ifBlank { url }
                if (url.startsWith("http")) {
                    VerificationSource(
                        title = title,
                        url = url,
                        excerpt = "Grounded via Google Search verification for this answer."
                    )
                } else null
            }
        } catch (e: Exception) {
            safeLogD("No grounding metadata chunks parsed: ${e.message}")
            emptyList()
        }
    }
}

/**
 * Repository sending captured speech/transcript text and surrounding conversation turns to
 * Gemini (via Firebase AI Logic + App Check) for doubt detection, classification, and explanations,
 * with transient-only failover, split coroutine timeouts, and offline fallback.
 */
class GeminiDoubtDetectionRepository(
    private val modelClient: GeminiDoubtModelClient = FirebaseAiDoubtClient(),
    private val primaryTimeoutMs: Long = PRIMARY_TIMEOUT_MS,
    private val fallbackTimeoutMs: Long = FALLBACK_TIMEOUT_MS
) {

    /**
     * Sends captured text to Gemini via Firebase AI Logic with streaming + split-timeout transient failover.
     * Throws on non-transient failures (e.g., HTTP 400/401/403, App Check failures), cancellation,
     * or when both primary and fallback models fail.
     */
    suspend fun detectDoubtFromCloud(
        transcriptSegment: String,
        surroundingContext: List<String> = emptyList(),
        factCheckingMode: Boolean = false,
        isExplicitDoubtQuery: Boolean = false,
        responseLanguage: String = "English",
        explanationDepth: String = "Balanced",
        aiPersonaPrompt: String = com.example.util.AppPreferencesManager.activePersonaInstruction()
    ): ContextAnalysisResult = withContext(Dispatchers.IO) {
        val trimmedSegment = transcriptSegment.trim()
        if (trimmedSegment.length < 3) {
            return@withContext ContextAnalysisService.createNonDoubtResult(trimmedSegment)
        }

        if (!isExplicitDoubtQuery &&
            OfflineKnowledgeBase.isPrivateOrPersonalConversation(trimmedSegment, surroundingContext)
        ) {
            return@withContext ContextAnalysisService.createNonDoubtResult(trimmedSegment)
        }

        val looksLikeDoubt = isExplicitDoubtQuery ||
            OfflineKnowledgeBase.isLikelyDoubtOrQuestion(
                segment = trimmedSegment,
                surroundingContext = surroundingContext
            )

        if (looksLikeDoubt || factCheckingMode) {
            val groundedPrompt = ContextAnalysisService.buildAnalysisPrompt(
                trimmedSegment = trimmedSegment,
                surroundingContext = surroundingContext,
                factCheckingMode = factCheckingMode,
                includeJsonSchemaHint = true,
                isExplicitDoubtQuery = isExplicitDoubtQuery,
                responseLanguage = responseLanguage,
                explanationDepth = explanationDepth,
                aiPersonaPrompt = aiPersonaPrompt
            )
            val groundedOutput = try {
                runWithTransientFailover(
                    primaryBlock = { modelClient.streamGrounded(groundedPrompt) },
                    fallbackBlock = { modelClient.streamLiteFreeform(groundedPrompt) },
                    isUsableOutput = { output ->
                        ContextAnalysisService.parseJsonOrProseResult(
                            rawText = output.text,
                            trimmedSegment = trimmedSegment,
                            surroundingContext = surroundingContext,
                            factCheckingMode = factCheckingMode,
                            groundingSources = output.groundingSources,
                            forceDoubt = isExplicitDoubtQuery,
                            responseLanguage = responseLanguage
                        ) != null
                    }
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!isTransientAiFailure(e)) throw e
                null
            }

            if (groundedOutput != null) {
                val parsed = ContextAnalysisService.parseJsonOrProseResult(
                    rawText = groundedOutput.text,
                    trimmedSegment = trimmedSegment,
                    surroundingContext = surroundingContext,
                    factCheckingMode = factCheckingMode,
                    groundingSources = groundedOutput.groundingSources,
                    forceDoubt = isExplicitDoubtQuery,
                    responseLanguage = responseLanguage
                )
                if (parsed != null) return@withContext parsed
            }
        }

        val structuredPrompt = ContextAnalysisService.buildAnalysisPrompt(
            trimmedSegment = trimmedSegment,
            surroundingContext = surroundingContext,
            factCheckingMode = factCheckingMode,
            includeJsonSchemaHint = false,
            isExplicitDoubtQuery = isExplicitDoubtQuery,
            responseLanguage = responseLanguage,
            explanationDepth = explanationDepth,
            aiPersonaPrompt = aiPersonaPrompt
        )
        val structuredOutput = runWithTransientFailover(
            primaryBlock = { modelClient.streamStructuredJson(structuredPrompt) },
            fallbackBlock = { modelClient.streamStructuredFallbackJson(structuredPrompt) },
            isUsableOutput = { output ->
                ContextAnalysisService.parseJsonOrProseResult(
                    rawText = output.text,
                    trimmedSegment = trimmedSegment,
                    surroundingContext = surroundingContext,
                    factCheckingMode = factCheckingMode,
                    groundingSources = emptyList(),
                    forceDoubt = isExplicitDoubtQuery,
                    responseLanguage = responseLanguage
                ) != null
            }
        )

        val parsed = ContextAnalysisService.parseJsonOrProseResult(
            rawText = structuredOutput.text,
            trimmedSegment = trimmedSegment,
            surroundingContext = surroundingContext,
            factCheckingMode = factCheckingMode,
            groundingSources = structuredOutput.groundingSources,
            forceDoubt = isExplicitDoubtQuery,
            responseLanguage = responseLanguage
        ) ?: throw IllegalStateException("Gemini returned an empty or unparseable doubt analysis response.")

        if (parsed.isDoubt && !looksLikeDoubt) {
            val upgradePrompt = ContextAnalysisService.buildAnalysisPrompt(
                trimmedSegment = trimmedSegment,
                surroundingContext = surroundingContext,
                factCheckingMode = factCheckingMode,
                includeJsonSchemaHint = true,
                isExplicitDoubtQuery = true,
                responseLanguage = responseLanguage,
                explanationDepth = explanationDepth,
                aiPersonaPrompt = aiPersonaPrompt
            )
            val upgraded = try {
                val upgradeOut = withTimeout(primaryTimeoutMs) {
                    modelClient.streamGrounded(upgradePrompt)
                }
                ContextAnalysisService.parseJsonOrProseResult(
                    rawText = upgradeOut.text,
                    trimmedSegment = trimmedSegment,
                    surroundingContext = surroundingContext,
                    factCheckingMode = factCheckingMode,
                    groundingSources = upgradeOut.groundingSources,
                    forceDoubt = true,
                    responseLanguage = responseLanguage
                )
            } catch (ce: CancellationException) {
                if (ce is TimeoutCancellationException) {
                    currentCoroutineContext().ensureActive()
                    null
                } else {
                    throw ce
                }
            } catch (e: Exception) {
                safeLogD("Secondary grounding skipped: ${e.message}")
                null
            }
            if (upgraded != null) return@withContext upgraded
        }

        parsed
    }

    /**
     * Full doubt detection pipeline checking local offline mode/cache first when offline,
     * routing live inference through Firebase AI Logic ([detectDoubtFromCloud]), and falling
     * back cleanly to cached answers / curated knowledge when offline or unreachable.
     */
    suspend fun detectDoubtWithContext(
        transcriptSegment: String,
        surroundingContext: List<String> = emptyList(),
        factCheckingMode: Boolean = false,
        isExplicitDoubtQuery: Boolean = false,
        responseLanguage: String = "English",
        explanationDepth: String = "Balanced",
        context: Context? = null,
        aiPersonaPrompt: String = com.example.util.AppPreferencesManager.activePersonaInstruction()
    ): ContextAnalysisResult = withContext(Dispatchers.IO) {
        val trimmedSegment = transcriptSegment.trim()
        if (trimmedSegment.length < 3) {
            return@withContext ContextAnalysisService.createNonDoubtResult(trimmedSegment)
        }

        val isOffline = context?.let { OfflineResponseCache.isOfflineActive(it) } == true
        if (isOffline) {
            resolveOfflineResult(
                context = context,
                trimmedSegment = trimmedSegment,
                surroundingContext = surroundingContext,
                factCheckingMode = factCheckingMode,
                isExplicitDoubtQuery = isExplicitDoubtQuery,
                responseLanguage = responseLanguage
            )?.let { return@withContext it }
        }

        try {
            detectDoubtFromCloud(
                transcriptSegment = trimmedSegment,
                surroundingContext = surroundingContext,
                factCheckingMode = factCheckingMode,
                isExplicitDoubtQuery = isExplicitDoubtQuery,
                responseLanguage = responseLanguage,
                explanationDepth = explanationDepth,
                aiPersonaPrompt = aiPersonaPrompt
            )
        } catch (e: TimeoutCancellationException) {
            safeLogE("Gemini doubt detection timed out across primary and fallback models", e)
            resolveOfflineResult(
                context = context,
                trimmedSegment = trimmedSegment,
                surroundingContext = surroundingContext,
                factCheckingMode = factCheckingMode,
                isExplicitDoubtQuery = isExplicitDoubtQuery,
                responseLanguage = responseLanguage
            ) ?: ContextAnalysisService.fallbackContextAnalysis(
                segment = trimmedSegment,
                surroundingContext = surroundingContext,
                factCheckingMode = factCheckingMode,
                isExplicitDoubtQuery = isExplicitDoubtQuery,
                responseLanguage = responseLanguage
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            safeLogE("Gemini doubt detection failed: ${e.message}", e)
            resolveOfflineResult(
                context = context,
                trimmedSegment = trimmedSegment,
                surroundingContext = surroundingContext,
                factCheckingMode = factCheckingMode,
                isExplicitDoubtQuery = isExplicitDoubtQuery,
                responseLanguage = responseLanguage
            ) ?: ContextAnalysisService.fallbackContextAnalysis(
                segment = trimmedSegment,
                surroundingContext = surroundingContext,
                factCheckingMode = factCheckingMode,
                isExplicitDoubtQuery = isExplicitDoubtQuery,
                responseLanguage = responseLanguage
            )
        }
    }

    private fun resolveOfflineResult(
        context: Context?,
        trimmedSegment: String,
        surroundingContext: List<String>,
        factCheckingMode: Boolean,
        isExplicitDoubtQuery: Boolean,
        responseLanguage: String
    ): ContextAnalysisResult? {
        if (context != null) {
            val cached = OfflineResponseCache.findBestCachedMatch(context, trimmedSegment)
            if (cached != null) {
                return cached.toContextAnalysisResult(
                    querySegment = trimmedSegment,
                    factCheckingMode = factCheckingMode
                )
            }
        }
        return ContextAnalysisService.fallbackContextAnalysis(
            segment = trimmedSegment,
            surroundingContext = surroundingContext,
            factCheckingMode = factCheckingMode,
            isExplicitDoubtQuery = isExplicitDoubtQuery,
            responseLanguage = responseLanguage
        )
    }

    internal suspend fun <T> runWithTransientFailover(
        primaryBlock: suspend () -> T,
        fallbackBlock: suspend () -> T,
        isUsableOutput: (T) -> Boolean = { true }
    ): T {
        var shouldFallback = false
        var lastTransientError: Exception? = null
        try {
            val primaryResult = withTimeout(primaryTimeoutMs) { primaryBlock() }
            if (isUsableOutput(primaryResult)) {
                return primaryResult
            }
            shouldFallback = true
            safeLogW("Primary model $MODEL_PRIMARY returned empty/unusable output; failing over to $MODEL_FALLBACK")
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            shouldFallback = true
            lastTransientError = e
            safeLogW("Primary model $MODEL_PRIMARY timed out after ${primaryTimeoutMs}ms; failing over to $MODEL_FALLBACK", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            shouldFallback = true
            lastTransientError = e
            safeLogW("Primary model $MODEL_PRIMARY hit transient failure; failing over to $MODEL_FALLBACK", e)
        }

        if (!shouldFallback) {
            throw lastTransientError ?: IllegalStateException("Primary Gemini model failed without fallback eligibility.")
        }
        return withTimeout(fallbackTimeoutMs) { fallbackBlock() }
    }

    companion object {
        const val MODEL_PRIMARY = "gemini-4-hydrogen"
        const val MODEL_FALLBACK = "gemini-3.5-flash-lite"

        fun isTransientAiFailure(e: Throwable): Boolean {
            if (e is TimeoutCancellationException || e is RequestTimeoutException || e is QuotaExceededException) {
                return true
            }
            if (e is ServerException) {
                val message = e.message.orEmpty().lowercase()
                if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                    return false
                }
                return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                    TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
            }
            return false
        }
    }
}

private fun com.example.ai.AnswerEngineResult.toContextAnalysisResult(
    querySegment: String,
    factCheckingMode: Boolean
): ContextAnalysisResult {
    return ContextAnalysisResult(
        isDoubt = true,
        subject = subject,
        topic = topic,
        intent = "Answer from offline cache for '$querySegment'",
        importantConcepts = keyConcepts.ifEmpty { listOf(topic) },
        doubtType = "Offline Cached Answer",
        doubtSnippet = querySegment,
        quickAnswer = quickAnswer,
        detailedAnswer = detailedAnswer,
        notificationSummary = "$topic: ${quickAnswer.take(80)}",
        isAmbiguous = false,
        clarificationQuestion = null,
        suggestedOptions = listOf("Core Principle", "Step-by-step Walkthrough", "Practical Example"),
        referenceMaterials = sources.joinToString("\n") { "• ${it.title}: ${it.url}" },
        conversationSuggestions = "Would you like to revisit more details on $topic?",
        confidence = confidence,
        isFactChecked = isFactChecked || factCheckingMode,
        verificationStatus = "Offline Cached Answer",
        verificationSources = sources,
        smartReplies = smartReplies
    )
}

private fun safeLogD(message: String) {
    try {
        Log.d(TAG, message)
    } catch (_: RuntimeException) {
        // Unmocked android.util.Log in plain JVM unit tests.
    }
}

private fun safeLogW(message: String, throwable: Throwable? = null) {
    try {
        if (throwable != null) Log.w(TAG, message, throwable) else Log.w(TAG, message)
    } catch (_: RuntimeException) {
        // Unmocked android.util.Log in plain JVM unit tests.
    }
}

private fun safeLogE(message: String, throwable: Throwable? = null) {
    try {
        if (throwable != null) Log.e(TAG, message, throwable) else Log.e(TAG, message)
    } catch (_: RuntimeException) {
        // Unmocked android.util.Log in plain JVM unit tests.
    }
}
