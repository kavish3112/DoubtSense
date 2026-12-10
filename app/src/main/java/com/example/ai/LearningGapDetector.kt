package com.example.ai

import com.example.data.local.ConceptDao
import com.example.data.local.LearningProfileDao
import com.example.data.model.ConceptMastery
import com.example.data.model.ConceptNode
import com.example.data.model.ConceptRelationship
import com.example.data.model.DoubtCategory
import com.example.data.model.LearningEvidence
import com.example.data.model.StructuredDoubtClassification
import java.util.Locale

data class LearningGapRecommendation(
    val targetConceptId: String,
    val targetConceptTitle: String,
    val missingPrerequisiteId: String,
    val missingPrerequisiteTitle: String,
    val missingPrerequisiteSummary: String,
    val dependentConceptsTriggered: List<String>,
    val severityScore: Float,
    val reason: String,
    val recommendationText: String
)

/**
 * Layer 6 of DoubtSense 2.0's Shared Intelligence Engine:
 * Connects encountered concepts in [LearningProfileDao] with the directed knowledge graph in
 * [KnowledgeGraphManager] to detect shared missing prerequisite root causes across sessions.
 */
object LearningGapDetector {

    /**
     * Records evidence from a classified doubt (in Personal Learning Mode or explicit study),
     * updates [ConceptMastery], and checks whether an unmastered prerequisite explains
     * repeated or connected doubts.
     */
    suspend fun recordDoubtAndDetectGap(
        classification: StructuredDoubtClassification,
        doubtId: Long?,
        sessionId: Long?,
        conceptDao: ConceptDao,
        learningProfileDao: LearningProfileDao,
        timestampMillis: Long = System.currentTimeMillis()
    ): LearningGapRecommendation? {
        if (!classification.doubtCategory.requiresIntervention) return null

        KnowledgeGraphManager.ensureSeeded(conceptDao)
        val matchedIds = KnowledgeGraphManager.matchConceptIds(
            queryOrTopic = "${classification.topic} ${classification.mainConcept} ${classification.originalTranscript}",
            extraConcepts = classification.possiblePrerequisiteConcepts + classification.subject
        )

        val primaryId = matchedIds.firstOrNull()
            ?: normalizeSlug(classification.mainConcept.ifBlank { classification.topic })
        val primaryNode = conceptDao.findNodeById(primaryId)
        val primaryTitle = primaryNode?.title
            ?: classification.mainConcept.ifBlank { classification.topic }.ifBlank { "Concept" }

        val existingMastery = learningProfileDao.getMasteryForConcept(primaryId)
        val nextDoubtCount = (existingMastery?.doubtCount ?: 0) + 1
        val needsRevision = nextDoubtCount >= 2 ||
            classification.doubtCategory == DoubtCategory.CONCEPTUAL_CONFUSION ||
            classification.doubtCategory == DoubtCategory.MISSING_PREREQUISITE ||
            classification.doubtCategory == DoubtCategory.POSSIBLE_MISCONCEPTION

        val masteryDelta = when (classification.doubtCategory) {
            DoubtCategory.MISSING_PREREQUISITE,
            DoubtCategory.CONCEPTUAL_CONFUSION -> -0.12f
            DoubtCategory.POSSIBLE_MISCONCEPTION -> -0.10f
            else -> -0.05f
        }
        val startingMastery = existingMastery?.masteryLevel ?: 0.35f
        val updatedMasteryLevel = (startingMastery + masteryDelta).coerceIn(0.05f, 0.95f)

        val allNodes = conceptDao.getAllNodesOnce()
        val allEdges = conceptDao.getAllRelationshipsOnce()

        // Record evidence BEFORE gap detection so multi-concept clusters include current utterance
        val evidenceType = if (nextDoubtCount >= 2) "REPEATED_DOUBT" else "DOUBT"
        learningProfileDao.insertEvidence(
            LearningEvidence(
                conceptId = primaryId,
                doubtId = doubtId,
                sessionId = sessionId,
                evidenceType = evidenceType,
                doubtCategory = classification.doubtCategory.label,
                summary = "${classification.topic}: ${classification.originalTranscript.take(160)}",
                timestamp = timestampMillis
            )
        )

        val currentMasteryRecord = ConceptMastery(
            conceptId = primaryId,
            conceptTitle = primaryTitle,
            subject = primaryNode?.subject ?: classification.subject,
            doubtCount = nextDoubtCount,
            resolvedCount = existingMastery?.resolvedCount ?: 0,
            verificationPassCount = existingMastery?.verificationPassCount ?: 0,
            verificationFailCount = existingMastery?.verificationFailCount ?: 0,
            masteryLevel = updatedMasteryLevel,
            lastDoubtTimestamp = timestampMillis,
            lastReviewedTimestamp = existingMastery?.lastReviewedTimestamp ?: 0L,
            needsRevision = needsRevision,
            recommendedPrerequisiteId = existingMastery?.recommendedPrerequisiteId
        )
        learningProfileDao.upsertMastery(currentMasteryRecord)

        val allMasteries = learningProfileDao.getAllMasteryOnce()
        val gaps = detectLearningGapsFromRecords(
            masteryRecords = allMasteries,
            nodes = allNodes,
            edges = allEdges,
            focusConceptId = primaryId
        )
        val topGap = gaps.firstOrNull()
        if (topGap != null) {
            learningProfileDao.upsertMastery(
                currentMasteryRecord.copy(recommendedPrerequisiteId = topGap.missingPrerequisiteId)
            )
            learningProfileDao.insertEvidence(
                LearningEvidence(
                    conceptId = topGap.missingPrerequisiteId,
                    doubtId = doubtId,
                    sessionId = sessionId,
                    evidenceType = "PREREQUISITE_GAP",
                    doubtCategory = DoubtCategory.MISSING_PREREQUISITE.label,
                    summary = topGap.reason,
                    timestamp = timestampMillis
                )
            )
        }
        return topGap
    }

    /**
     * Pure deterministic gap detection engine over learner mastery records + directed graph.
     * Identifies a foundational prerequisite whenever:
     * 1) Multiple encountered dependent concepts share an unmastered prerequisite
     *    (e.g., chain_rule + gradient_descent + backpropagation -> differentiation), OR
     * 2) A learner shows repeated doubts/failures on an advanced concept whose prerequisite
     *    has weak/unverified mastery (< 0.70).
     */
    fun detectLearningGapsFromRecords(
        masteryRecords: List<ConceptMastery>,
        nodes: List<ConceptNode> = KnowledgeGraphManager.SEED_NODES,
        edges: List<ConceptRelationship> = KnowledgeGraphManager.SEED_EDGES,
        focusConceptId: String? = null
    ): List<LearningGapRecommendation> {
        if (masteryRecords.isEmpty()) return emptyList()

        val nodeMap = nodes.associateBy { it.conceptId }
        val masteryMap = masteryRecords.associateBy { it.conceptId }
        val encounteredIds = masteryRecords.filter { it.doubtCount > 0 }.map { it.conceptId }.toSet()
        if (encounteredIds.isEmpty()) return emptyList()

        // For each candidate prerequisite P, find all encountered dependent concepts reachable downstream
        data class PrereqSupport(
            val prereq: ConceptNode,
            val triggeredDependents: MutableSet<String> = linkedSetOf(),
            val directDependents: MutableSet<String> = linkedSetOf(),
            var weightedPain: Float = 0f,
            var directlyFocused: Boolean = false,
            var minHopDepth: Int = Int.MAX_VALUE
        )

        val candidates = mutableMapOf<String, PrereqSupport>()
        val directPrereqsByDependent = edges.groupBy { it.dependentConceptId }

        for (cid in encounteredIds) {
            val mastery = masteryMap[cid] ?: continue
            val directIds = directPrereqsByDependent[cid]?.map { it.prerequisiteConceptId }?.toSet().orEmpty()
            val directAndIndirectPrereqs = KnowledgeGraphManager.findPrerequisitesInGraph(
                conceptId = cid,
                nodes = nodes,
                edges = edges,
                maxDepth = 3
            )
            val conceptPain = (mastery.doubtCount * 1.0f) +
                (mastery.verificationFailCount * 1.5f) -
                (mastery.verificationPassCount * 0.6f)

            for (prereqNode in directAndIndirectPrereqs) {
                val prereqMastery = masteryMap[prereqNode.conceptId]
                val prereqAlreadyMastered = prereqMastery != null &&
                    prereqMastery.verificationPassCount >= 2 &&
                    prereqMastery.masteryLevel >= 0.78f &&
                    !prereqMastery.needsRevision
                if (prereqAlreadyMastered) continue

                val hopDepth = if (prereqNode.conceptId in directIds) 1 else 2
                val entry = candidates.getOrPut(prereqNode.conceptId) {
                    PrereqSupport(prereq = prereqNode)
                }
                val title = nodeMap[cid]?.title ?: mastery.conceptTitle
                entry.triggeredDependents.add(title)
                if (hopDepth == 1) {
                    entry.directDependents.add(title)
                }
                if (hopDepth < entry.minHopDepth) {
                    entry.minHopDepth = hopDepth
                }
                entry.weightedPain += conceptPain.coerceAtLeast(0.5f) * if (hopDepth == 1) 1.25f else 0.75f
                if (cid == focusConceptId) {
                    entry.directlyFocused = true
                }
            }
        }

        // Score candidates: prioritize direct/nearest prerequisites shared by >=2 downstream doubtful concepts,
        // or direct prerequisites of repeatedly confused / gap-flagged concepts
        return candidates.values.mapNotNull { support ->
            val count = support.triggeredDependents.size
            val directCount = support.directDependents.size
            val prereqOwnDoubts = masteryMap[support.prereq.conceptId]?.doubtCount ?: 0
            val qualified = count >= 2 ||
                (support.weightedPain >= 2.0f) ||
                (prereqOwnDoubts >= 1 && count >= 1)
            if (!qualified) return@mapNotNull null

            val dependentsList = support.triggeredDependents.toList()
            val focusBonus = if (support.directlyFocused) 0.8f else 0f
            val proximityBonus = (directCount * 1.2f) + if (support.minHopDepth == 1) 0.75f else 0f
            val sharedClusterScore = (count * 1.5f) +
                proximityBonus +
                (support.weightedPain * 0.5f) +
                (prereqOwnDoubts * 0.8f) +
                focusBonus
            val severity = (sharedClusterScore / 9.0f).coerceIn(0.35f, 1.0f)

            val focusTitle = focusConceptId?.let { nodeMap[it]?.title ?: masteryMap[it]?.conceptTitle }
                ?: dependentsList.last()
            val reason = if (count >= 2) {
                "Repeated doubts across ${dependentsList.joinToString(", ")} point to a shared prerequisite gap in ${support.prereq.title}."
            } else {
                "Recurring difficulty in $focusTitle depends on foundational ${support.prereq.title}."
            }
            val recommendationText = "Review prerequisite '${support.prereq.title}' first before continuing $focusTitle."

            LearningGapRecommendation(
                targetConceptId = focusConceptId ?: support.prereq.conceptId,
                targetConceptTitle = focusTitle,
                missingPrerequisiteId = support.prereq.conceptId,
                missingPrerequisiteTitle = support.prereq.title,
                missingPrerequisiteSummary = support.prereq.summary,
                dependentConceptsTriggered = dependentsList,
                severityScore = severity,
                reason = reason,
                recommendationText = recommendationText
            )
        }.sortedWith(
            compareByDescending<LearningGapRecommendation> { it.severityScore }
                .thenByDescending { it.dependentConceptsTriggered.size }
        )
    }

    internal fun normalizeSlug(raw: String): String {
        return raw.trim()
            .lowercase(Locale.US)
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')
            .ifBlank { "general_concept" }
    }
}
