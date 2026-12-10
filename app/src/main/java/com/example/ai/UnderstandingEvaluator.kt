package com.example.ai

import com.example.data.local.AssessmentDao
import com.example.data.local.LearningProfileDao
import com.example.data.model.AssessmentResult
import com.example.data.model.ConceptMastery
import com.example.data.model.DoubtCategory
import com.example.data.model.LearningEvidence
import com.example.data.model.UnderstandingStatus
import java.util.Locale

data class UnderstandingEvaluation(
    val status: UnderstandingStatus,
    val matchedKeywords: List<String>,
    val feedback: String,
    val updatedMastery: ConceptMastery? = null
)

/**
 * Layer 9 of DoubtSense 2.0 Shared Intelligence Engine:
 * Evaluates learner explanations strictly against accumulated conceptual criteria without
 * equating passive acknowledgment ("yes", "ok", "got it") with real conceptual mastery.
 */
object UnderstandingEvaluator {

    private val NON_EVIDENCE_PHRASES = setOf(
        "ok", "okay", "yes", "yeah", "yep", "got it", "i understand", "understood",
        "makes sense", "sure", "hmm", "cool", "thanks", "thank you"
    )

    private val CONFUSION_MARKERS = listOf(
        "don't understand", "do not understand", "dont understand", "don't know",
        "no idea", "still confused", "not sure", "forgot", "hard", "lost", "clueless"
    )

    private val EXPLANATION_CONNECTORS = listOf(
        "because", "since", "therefore", "so that", "means", "causes",
        "reduces", "increases", "opposite", "by", "through", "when", "into"
    )

    fun evaluateResponse(
        prompt: UnderstandingCheckPrompt,
        rawResponse: String
    ): UnderstandingEvaluation {
        val clean = rawResponse.trim()
        val lower = clean.lowercase(Locale.US)

        if (clean.isBlank() || lower.length < 4 || lower in NON_EVIDENCE_PHRASES) {
            return UnderstandingEvaluation(
                status = UnderstandingStatus.NOT_ENOUGH_EVIDENCE,
                matchedKeywords = emptyList(),
                feedback = "A brief acknowledgment isn't enough evidence yet. Try explaining the core mechanism of ${prompt.conceptTitle} in a short sentence."
            )
        }

        if (CONFUSION_MARKERS.any { lower.contains(it) }) {
            return UnderstandingEvaluation(
                status = UnderstandingStatus.NEEDS_REVISION,
                matchedKeywords = emptyList(),
                feedback = "Marked for revision. Hint: ${prompt.coachingHint}"
            )
        }

        val matched = prompt.expectedKeywords.filter { kw ->
            val cleanKw = kw.trim().lowercase(Locale.US)
            cleanKw.isNotBlank() && lower.contains(cleanKw)
        }.distinct()
        val hasCausalReasoning = EXPLANATION_CONNECTORS.any { lower.contains(it) }
        val wordCount = clean.split(Regex("\\s+")).filter { it.isNotBlank() }.size

        return when {
            matched.size >= 2 && (wordCount >= 6 || hasCausalReasoning) -> {
                UnderstandingEvaluation(
                    status = UnderstandingStatus.UNDERSTOOD,
                    matchedKeywords = matched,
                    feedback = "Strong explanation covering key ideas (${matched.joinToString(", ")}). Concept mastery strengthened."
                )
            }
            matched.size == 1 && wordCount >= 4 -> {
                UnderstandingEvaluation(
                    status = UnderstandingStatus.PARTIALLY_UNDERSTOOD,
                    matchedKeywords = matched,
                    feedback = "Good start mentioning '${matched.first()}'. Try adding why/how: ${prompt.coachingHint}"
                )
            }
            wordCount < 4 -> {
                UnderstandingEvaluation(
                    status = UnderstandingStatus.NOT_ENOUGH_EVIDENCE,
                    matchedKeywords = matched,
                    feedback = "Too brief to verify understanding. Expand slightly: ${prompt.coachingHint}"
                )
            }
            else -> {
                UnderstandingEvaluation(
                    status = UnderstandingStatus.NEEDS_REVISION,
                    matchedKeywords = emptyList(),
                    feedback = "Your answer didn't connect the core mechanism of ${prompt.conceptTitle}. Hint: ${prompt.coachingHint}"
                )
            }
        }
    }

    suspend fun evaluateAndPersist(
        prompt: UnderstandingCheckPrompt,
        learnerResponse: String,
        assessmentDao: AssessmentDao,
        learningProfileDao: LearningProfileDao,
        nowMillis: Long = System.currentTimeMillis()
    ): UnderstandingEvaluation {
        val baseEval = evaluateResponse(prompt, learnerResponse)
        assessmentDao.insertResult(
            AssessmentResult(
                conceptId = prompt.conceptId,
                conceptTitle = prompt.conceptTitle,
                subject = prompt.subject,
                questionPrompt = prompt.questionPrompt,
                learnerResponse = learnerResponse.trim(),
                status = baseEval.status.name,
                feedback = baseEval.feedback,
                evaluatedAt = nowMillis
            )
        )

        val existing = learningProfileDao.getMasteryForConcept(prompt.conceptId)
        val prevLevel = existing?.masteryLevel ?: 0.35f
        val newLevel = (prevLevel + baseEval.status.masteryDelta).coerceIn(0.05f, 0.99f)

        val nextPass = (existing?.verificationPassCount ?: 0) +
            if (baseEval.status == UnderstandingStatus.UNDERSTOOD) 1 else 0
        val nextFail = (existing?.verificationFailCount ?: 0) +
            if (baseEval.status == UnderstandingStatus.NEEDS_REVISION) 1 else 0
        val nextResolved = (existing?.resolvedCount ?: 0) +
            if (baseEval.status == UnderstandingStatus.UNDERSTOOD) 1 else 0
        val stillNeedsRevision = when (baseEval.status) {
            UnderstandingStatus.UNDERSTOOD -> newLevel < 0.65f
            UnderstandingStatus.NEEDS_REVISION -> true
            UnderstandingStatus.PARTIALLY_UNDERSTOOD -> existing?.needsRevision ?: true
            UnderstandingStatus.NOT_ENOUGH_EVIDENCE -> existing?.needsRevision ?: false
        }

        val updatedMastery = ConceptMastery(
            conceptId = prompt.conceptId,
            conceptTitle = existing?.conceptTitle ?: prompt.conceptTitle,
            subject = existing?.subject ?: prompt.subject,
            doubtCount = existing?.doubtCount ?: 0,
            resolvedCount = nextResolved,
            verificationPassCount = nextPass,
            verificationFailCount = nextFail,
            masteryLevel = newLevel,
            lastDoubtTimestamp = existing?.lastDoubtTimestamp ?: 0L,
            lastReviewedTimestamp = nowMillis,
            needsRevision = stillNeedsRevision,
            recommendedPrerequisiteId = existing?.recommendedPrerequisiteId
        )
        learningProfileDao.upsertMastery(updatedMastery)

        if (baseEval.status != UnderstandingStatus.NOT_ENOUGH_EVIDENCE) {
            learningProfileDao.insertEvidence(
                LearningEvidence(
                    conceptId = prompt.conceptId,
                    doubtId = null,
                    sessionId = null,
                    evidenceType = "VERIFICATION_${baseEval.status.name}",
                    doubtCategory = DoubtCategory.CONCEPTUAL_CONFUSION.label,
                    summary = "${prompt.conceptTitle}: ${baseEval.status.label}",
                    timestamp = nowMillis
                )
            )
        }

        return baseEval.copy(updatedMastery = updatedMastery)
    }
}
