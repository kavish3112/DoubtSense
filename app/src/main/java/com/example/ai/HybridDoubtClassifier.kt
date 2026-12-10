package com.example.ai

import com.example.data.model.DoubtCategory
import com.example.data.model.StructuredDoubtClassification
import java.util.Locale

private data class ProcessedFragmentRecord(
    val normalizedText: String,
    val tokens: Set<String>,
    val timestampMillis: Long,
    val wasDoubt: Boolean
)

/**
 * Layer 4 of DoubtSense 2.0's Shared Intelligence Engine:
 * Combines fast rule-based classification, duplicate transcript fragment suppression,
 * and structured Gemini semantic results into a unified [StructuredDoubtClassification].
 */
object HybridDoubtClassifier {

    private const val DEFAULT_DEDUP_WINDOW_MS = 20_000L
    private const val MAX_RECENT_FRAGMENTS = 30

    private val recentFragments = mutableListOf<ProcessedFragmentRecord>()
    private val fragmentLock = Any()

    private val exampleCueRegex = Regex(
        """\b(?:for\s+example|give\s+(?:me\s+)?an?\s+example|worked\s+example|real[- ]?world\s+example|sample\s+problem|show\s+me\s+an?\s+example|walk\s+me\s+through\s+an?\s+example)\b""",
        RegexOption.IGNORE_CASE
    )
    private val misconceptionCueRegex = Regex(
        """\b(?:so\s+that\s+means|so\s+basically|i\s+thought\s+that|i\s+always\s+thought|i\s+assumed|does\s+that\s+mean|wait,?\s+so|doesn't\s+that\s+mean|isn't\s+it\s+true\s+that)\b""",
        RegexOption.IGNORE_CASE
    )
    private val missingPrereqCueRegex = Regex(
        """\b(?:don't\s+even\s+know\s+what|never\s+learned|haven't\s+covered|forgot\s+what|what\s+is\s+a\s+\w+\s+first|prerequisite|basics\s+of|foundations?\s+of|start\s+from\s+scratch)\b""",
        RegexOption.IGNORE_CASE
    )
    private val clarificationCueRegex = Regex(
        """\b(?:what\s+do\s+you\s+mean|could\s+you\s+clarify|can\s+you\s+clarify|clarify|rephrase|say\s+that\s+again|did\s+you\s+mean|which\s+one|what\s+did\s+they\s+mean|elaborate)\b""",
        RegexOption.IGNORE_CASE
    )
    private val confusionCueRegex = Regex(
        """\b(?:confused|don't\s+understand|do\s+not\s+understand|dont\s+understand|makes\s+no\s+sense|doesn't\s+make\s+sense|lost\s+here|i'm\s+lost|hard\s+to\s+grasp|not\s+clicking|still\s+unclear)\b""",
        RegexOption.IGNORE_CASE
    )
    private val indirectDoubtCueRegex = Regex(
        """\b(?:not\s+sure|i\s+wonder|wondering|maybe\s+it|i\s+guess|tricky|weird\s+that|struggling\s+with|wait\s+how|wait\s+why|not\s+entirely\s+clear|unsure)\b""",
        RegexOption.IGNORE_CASE
    )

    fun clearDeduplicationHistory() {
        synchronized(fragmentLock) {
            recentFragments.clear()
        }
    }

    /**
     * Suppresses repeated ASR partial/final transcript fragments within [windowMillis]
     * so identical or incrementally repeated clauses do not trigger duplicate doubt entries.
     */
    fun isDuplicateFragment(
        transcript: String,
        windowMillis: Long = DEFAULT_DEDUP_WINDOW_MS,
        nowMillis: Long = System.currentTimeMillis()
    ): Boolean {
        val norm = normalizeText(transcript)
        if (norm.length < 4) return false
        val tokens = tokenize(norm)

        synchronized(fragmentLock) {
            recentFragments.removeAll { nowMillis - it.timestampMillis > windowMillis }
            return recentFragments.any { prev ->
                if (prev.normalizedText == norm) {
                    true
                } else {
                    val isShortSubstringRepeat =
                        (prev.normalizedText.contains(norm) || norm.contains(prev.normalizedText)) &&
                            kotlin.math.min(prev.normalizedText.length, norm.length).toFloat() /
                            kotlin.math.max(prev.normalizedText.length, norm.length).coerceAtLeast(1) >= 0.72f
                    val jaccard = jaccardSimilarity(prev.tokens, tokens)
                    isShortSubstringRepeat || jaccard >= 0.84f
                }
            }
        }
    }

    fun recordProcessedFragment(
        transcript: String,
        wasDoubt: Boolean,
        nowMillis: Long = System.currentTimeMillis()
    ) {
        val norm = normalizeText(transcript)
        if (norm.isBlank()) return
        val tokens = tokenize(norm)
        synchronized(fragmentLock) {
            recentFragments.add(
                ProcessedFragmentRecord(
                    normalizedText = norm,
                    tokens = tokens,
                    timestampMillis = nowMillis,
                    wasDoubt = wasDoubt
                )
            )
            if (recentFragments.size > MAX_RECENT_FRAGMENTS) {
                recentFragments.removeAt(0)
            }
        }
    }

    /**
     * Fast, deterministic Kotlin rule engine for categorizing utterances into the 8 DoubtSense 2.0 categories.
     */
    fun classifyCategoryByRules(
        segment: String,
        surroundingContext: List<String> = emptyList(),
        isExplicitQuery: Boolean = false
    ): DoubtCategory {
        val clean = segment.trim()
        if (clean.length < 3) return DoubtCategory.ORDINARY_CONVERSATION

        if (!isExplicitQuery && OfflineKnowledgeBase.isPrivateOrPersonalConversation(clean, surroundingContext)) {
            return DoubtCategory.ORDINARY_CONVERSATION
        }

        val multilingual = LanguageUnderstandingService.analyzeLanguageAndSignals(clean)
        if (!isExplicitQuery && !OfflineKnowledgeBase.isLikelyDoubtOrQuestion(clean, false, surroundingContext)) {
            // Check special doubt cues (misconceptions, indirect confusion, example requests, multilingual technical doubts)
            val hasSecondarySignal = multilingual.hasAnyDoubtCue ||
                exampleCueRegex.containsMatchIn(clean) ||
                misconceptionCueRegex.containsMatchIn(clean) ||
                missingPrereqCueRegex.containsMatchIn(clean) ||
                clarificationCueRegex.containsMatchIn(clean) ||
                confusionCueRegex.containsMatchIn(clean) ||
                indirectDoubtCueRegex.containsMatchIn(clean)
            if (!hasSecondarySignal ||
                (!OfflineKnowledgeBase.isTechnicalOrAcademicDoubt(clean, surroundingContext) &&
                    multilingual.preservedTechnicalTerms.isEmpty())
            ) {
                return DoubtCategory.ORDINARY_CONVERSATION
            }
        }

        return when {
            missingPrereqCueRegex.containsMatchIn(clean) -> DoubtCategory.MISSING_PREREQUISITE
            exampleCueRegex.containsMatchIn(clean) || multilingual.hasLocalizedExampleCue ->
                DoubtCategory.REQUEST_FOR_EXAMPLE
            misconceptionCueRegex.containsMatchIn(clean) -> DoubtCategory.POSSIBLE_MISCONCEPTION
            clarificationCueRegex.containsMatchIn(clean) || multilingual.hasLocalizedClarificationCue ->
                DoubtCategory.CLARIFICATION_REQUEST
            confusionCueRegex.containsMatchIn(clean) || multilingual.hasLocalizedConfusionCue ->
                DoubtCategory.CONCEPTUAL_CONFUSION
            indirectDoubtCueRegex.containsMatchIn(clean) -> DoubtCategory.INDIRECT_DOUBT
            multilingual.hasLocalizedQuestionCue ||
                clean.endsWith("?") ||
                isExplicitQuery ||
                OfflineKnowledgeBase.isLikelyDoubtOrQuestion(clean, isExplicitQuery, surroundingContext) ->
                DoubtCategory.DIRECT_QUESTION
            else -> DoubtCategory.ORDINARY_CONVERSATION
        }
    }

    /**
     * Combines rule classification and AI semantic analysis into a validated [StructuredDoubtClassification].
     */
    fun buildClassification(
        segment: String,
        surroundingContext: List<String>,
        analysisResult: ContextAnalysisResult?,
        mode: OperatingMode = OperatingModeController.activeMode.value,
        isExplicitQuery: Boolean = false,
        isDuplicate: Boolean = false,
        detectedLanguage: String = "English"
    ): StructuredDoubtClassification {
        val multilingual = LanguageUnderstandingService.analyzeLanguageAndSignals(segment)
        val effectiveLanguage = if (multilingual.detectedLanguage != "English") {
            multilingual.detectedLanguage
        } else {
            detectedLanguage.ifBlank { "English" }
        }
        val ruleCategory = classifyCategoryByRules(segment, surroundingContext, isExplicitQuery)
        val resolvedCategory = when {
            isDuplicate -> DoubtCategory.ORDINARY_CONVERSATION
            analysisResult == null -> ruleCategory
            !analysisResult.isDoubt -> DoubtCategory.ORDINARY_CONVERSATION
            analysisResult.doubtCategory != DoubtCategory.DIRECT_QUESTION -> analysisResult.doubtCategory
            ruleCategory != DoubtCategory.ORDINARY_CONVERSATION -> ruleCategory
            else -> DoubtCategory.DIRECT_QUESTION
        }

        val heuristicScore = when {
            isDuplicate -> 0.1f
            resolvedCategory == DoubtCategory.ORDINARY_CONVERSATION -> 0.15f
            analysisResult != null -> analysisResult.confidence.coerceIn(0f, 1f)
            resolvedCategory == DoubtCategory.CONCEPTUAL_CONFUSION ||
                resolvedCategory == DoubtCategory.DIRECT_QUESTION -> 0.78f
            else -> 0.65f
        }

        val subject = analysisResult?.subject?.takeIf { it.isNotBlank() }
            ?: OfflineKnowledgeBase.inferSubjectFromText((surroundingContext + segment).joinToString(" "))
        val topic = analysisResult?.topic?.takeIf { it.isNotBlank() }
            ?: OfflineKnowledgeBase.extractCoreSearchPhrase(segment, surroundingContext)
                .replaceFirstChar { it.uppercase() }
                .ifBlank { "General Concept" }
        val mainConcept = analysisResult?.mainConcept?.takeIf { it.isNotBlank() }
            ?: analysisResult?.importantConcepts?.firstOrNull()?.takeIf { it.isNotBlank() }
            ?: topic

        val prereqs = (analysisResult?.prerequisiteConcepts.orEmpty() +
            inferBasicPrerequisites(mainConcept, resolvedCategory))
            .map { it.trim() }
            .filter { it.isNotBlank() && !it.equals(mainConcept, ignoreCase = true) }
            .distinct()
            .take(4)

        val nextAction = analysisResult?.recommendedNextAction?.takeIf { it.isNotBlank() }
            ?: defaultNextAction(resolvedCategory, mode, prereqs)

        return StructuredDoubtClassification(
            originalTranscript = segment.trim(),
            relevantContext = surroundingContext.takeLast(4).joinToString(" | "),
            subject = subject,
            topic = topic,
            mainConcept = mainConcept,
            doubtCategory = resolvedCategory,
            userIntent = analysisResult?.intent?.takeIf { it.isNotBlank() }
                ?: "Resolve ${resolvedCategory.label.lowercase()} on $topic",
            heuristicConfidence = heuristicScore,
            confidenceLabel = heuristicConfidenceLabel(heuristicScore),
            possiblePrerequisiteConcepts = prereqs,
            recommendedNextAction = nextAction,
            operatingMode = mode,
            detectedLanguage = effectiveLanguage,
            isDuplicateFragment = isDuplicate
        )
    }

    fun heuristicConfidenceLabel(score: Float): String {
        return when {
            score >= 0.82f -> "High Heuristic Signal"
            score >= 0.55f -> "Moderate Uncertainty Signal"
            else -> "Low Signal"
        }
    }

    fun defaultNextAction(
        category: DoubtCategory,
        mode: OperatingMode,
        prerequisites: List<String> = emptyList()
    ): String {
        return when (category) {
            DoubtCategory.ORDINARY_CONVERSATION -> "No intervention needed"
            DoubtCategory.MISSING_PREREQUISITE -> if (prerequisites.isNotEmpty()) {
                "Explain prerequisite (${prerequisites.first()}) before core concept"
            } else {
                "Review foundational prerequisite concept"
            }
            DoubtCategory.POSSIBLE_MISCONCEPTION -> "Address misconception directly with contrast check"
            DoubtCategory.REQUEST_FOR_EXAMPLE -> "Deliver concrete worked example"
            DoubtCategory.CLARIFICATION_REQUEST -> if (mode == OperatingMode.UNIVERSAL_CONVERSATION) {
                "Show silent private clarification card"
            } else {
                "Provide concise targeted clarification"
            }
            DoubtCategory.CONCEPTUAL_CONFUSION,
            DoubtCategory.INDIRECT_DOUBT -> if (mode == OperatingMode.CLASSROOM_INTELLIGENCE) {
                "Aggregate anonymised confusion signal into session cluster"
            } else {
                "Explain mechanism and verify understanding"
            }
            DoubtCategory.DIRECT_QUESTION -> "Deliver structured quick & detailed answer"
        }
    }

    private fun inferBasicPrerequisites(concept: String, category: DoubtCategory): List<String> {
        val lower = concept.lowercase(Locale.US)
        return when {
            lower.contains("backpropagation") || lower.contains("gradient descent") ->
                listOf("Derivatives", "Chain Rule")
            lower.contains("chain rule") -> listOf("Differentiation")
            lower.contains("random forest") -> listOf("Decision Trees", "Bagging")
            lower.contains("bayes") -> listOf("Conditional Probability")
            lower.contains("eigenvalue") || lower.contains("eigenvector") ->
                listOf("Matrix Multiplication", "Linear Transformations")
            lower.contains("atp synthase") || lower.contains("chemiosmosis") ->
                listOf("Proton Gradient", "Cellular Respiration")
            lower.contains("quicksort") || lower.contains("merge sort") ->
                listOf("Recursion", "Time Complexity")
            category == DoubtCategory.MISSING_PREREQUISITE -> listOf("Foundational Definition")
            else -> emptyList()
        }
    }

    private fun normalizeText(raw: String): String {
        return raw.lowercase(Locale.US)
            .replace(Regex("[^a-z0-9\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun tokenize(normalized: String): Set<String> {
        if (normalized.isBlank()) return emptySet()
        return normalized.split(" ").filter { it.length > 1 }.toSet()
    }

    private fun jaccardSimilarity(a: Set<String>, b: Set<String>): Float {
        if (a.isEmpty() || b.isEmpty()) return 0f
        val intersection = a.count { it in b }
        val union = (a.size + b.size - intersection).coerceAtLeast(1)
        return intersection.toFloat() / union.toFloat()
    }
}
