package com.example.ai

import com.example.data.model.AssessmentResult
import com.example.data.model.ConceptMastery
import com.example.data.model.DoubtItem
import com.example.data.model.UnderstandingStatus

data class LearningProgressSnapshot(
    val totalTrackedConcepts: Int,
    val totalStoredDoubts: Int,
    val verificationCount: Int,
    val masteredConcepts: List<ConceptMastery>,
    val needsRevisionConcepts: List<ConceptMastery>,
    val unverifiedConcepts: List<ConceptMastery>,
    val mostRepeatedConcepts: List<ConceptMastery>,
    val understoodShare: Float?,
    val hasEnoughEvidence: Boolean
)

/**
 * Layer 10 of DoubtSense 2.0 Shared Intelligence Engine:
 * Computes genuine progress and repeated-doubt analytics strictly from stored Room
 * mastery, assessment verification, and doubt logs (no fabricated numbers when DB lacks evidence).
 */
object LearningAnalyticsEngine {

    fun computeProgressSnapshot(
        masteries: List<ConceptMastery>,
        assessments: List<AssessmentResult>,
        doubts: List<DoubtItem>
    ): LearningProgressSnapshot {
        val mastered = masteries
            .filter { it.verificationPassCount > 0 && it.masteryLevel >= 0.65f && !it.needsRevision }
            .sortedByDescending { it.masteryLevel }

        val needsRevision = masteries
            .filter { it.needsRevision || it.verificationFailCount > it.verificationPassCount }
            .sortedWith(compareByDescending<ConceptMastery> { it.doubtCount }.thenBy { it.masteryLevel })

        val unverified = masteries
            .filter { it.doubtCount > 0 && it.verificationPassCount == 0 && it.verificationFailCount == 0 }
            .sortedByDescending { it.doubtCount }

        val repeated = masteries
            .filter { it.doubtCount >= 2 }
            .sortedByDescending { it.doubtCount }

        val meaningfulAssessments = assessments.filter {
            it.status != UnderstandingStatus.NOT_ENOUGH_EVIDENCE.name
        }
        val understoodCount = meaningfulAssessments.count {
            it.status == UnderstandingStatus.UNDERSTOOD.name
        }
        val understoodShare = if (meaningfulAssessments.isNotEmpty()) {
            understoodCount.toFloat() / meaningfulAssessments.size.toFloat()
        } else {
            null
        }

        val hasEnoughEvidence = masteries.isNotEmpty() &&
            (meaningfulAssessments.isNotEmpty() || masteries.any { it.doubtCount >= 1 })

        return LearningProgressSnapshot(
            totalTrackedConcepts = masteries.size,
            totalStoredDoubts = doubts.size,
            verificationCount = meaningfulAssessments.size,
            masteredConcepts = mastered,
            needsRevisionConcepts = needsRevision,
            unverifiedConcepts = unverified,
            mostRepeatedConcepts = repeated,
            understoodShare = understoodShare,
            hasEnoughEvidence = hasEnoughEvidence
        )
    }
}
