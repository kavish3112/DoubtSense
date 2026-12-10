package com.example.ai

import com.example.data.model.ConceptMastery
import com.example.data.model.DoubtCategory

/**
 * Layer 7 of DoubtSense 2.0 Shared Intelligence Engine:
 * Deterministic, explainable agentic decision maker choosing bounded pedagogical actions
 * based on Operating Mode, Doubt Category, Knowledge Graph prerequisite gaps, and learner mastery.
 */
object AdaptiveLearningAgent {

    fun decideIntervention(
        classification: com.example.data.model.StructuredDoubtClassification,
        operatingMode: OperatingMode,
        learningGap: LearningGapRecommendation? = null,
        conceptMastery: ConceptMastery? = null,
        isDeviceLocked: Boolean = false,
        userExplicitlyRequested: Boolean = false,
        priorUnverifiedDoubtsCount: Int = 0
    ): AgentDecision {
        val conceptId = learningGap?.targetConceptId?.ifBlank { null }
            ?: KnowledgeGraphManager.matchConceptIds(
                queryOrTopic = "${classification.mainConcept} ${classification.topic}",
                extraConcepts = classification.possiblePrerequisiteConcepts
            ).firstOrNull()
            ?: LearningGapDetector.normalizeSlug(classification.mainConcept.ifBlank { classification.topic })

        // Rule 1: Ordinary conversation requires no intervention across all modes.
        if (!classification.doubtCategory.requiresIntervention) {
            return AgentDecision(
                operatingMode = operatingMode,
                selectedAction = AgentAction.NO_ACTION,
                explanationStrategy = ExplanationStrategy.CONCISE_DEFINITION,
                trigger = classification.doubtCategory.label,
                reason = "Statement classified as ordinary conversation requiring no interruption.",
                allowTtsAutoSpeak = false,
                recommendUnderstandingCheck = false,
                targetConceptId = conceptId
            )
        }

        // Rule 2: Classroom Intelligence always records & aggregates silently (never interrupts).
        if (operatingMode == OperatingMode.CLASSROOM_INTELLIGENCE) {
            return AgentDecision(
                operatingMode = operatingMode,
                selectedAction = AgentAction.SILENT_RECORD_ONLY,
                explanationStrategy = ExplanationStrategy.AGGREGATED_SILENT_LOG,
                trigger = "Classroom ${classification.doubtCategory.label}",
                reason = "Classroom mode logs anonymised confusion signals quietly without interrupting speakers.",
                allowTtsAutoSpeak = false,
                recommendUnderstandingCheck = false,
                targetConceptId = conceptId,
                prerequisiteGap = learningGap
            )
        }

        // Rule 3: Universal Conversation Mode provides non-intrusive private suggestions only unless user asks aloud.
        if (operatingMode == OperatingMode.UNIVERSAL_CONVERSATION) {
            val strategy = when (classification.doubtCategory) {
                DoubtCategory.REQUEST_FOR_EXAMPLE -> ExplanationStrategy.STEP_BY_STEP_EXAMPLE
                DoubtCategory.CLARIFICATION_REQUEST,
                DoubtCategory.POSSIBLE_MISCONCEPTION -> ExplanationStrategy.SOCRATIC_PROBE
                else -> ExplanationStrategy.CONCISE_DEFINITION
            }
            val action = if (userExplicitlyRequested) {
                if (classification.doubtCategory == DoubtCategory.REQUEST_FOR_EXAMPLE) {
                    AgentAction.WORKED_EXAMPLE
                } else {
                    AgentAction.DETAILED_EXPLANATION
                }
            } else {
                AgentAction.SHORT_PRIVATE_TIP
            }
            val reason = if (userExplicitlyRequested) {
                "Provided an explicit explanation requested by the user inside Universal Conversation mode."
            } else {
                "Prepared a non-intrusive private suggestion so ongoing conversation is never interrupted."
            }
            return AgentDecision(
                operatingMode = operatingMode,
                selectedAction = action,
                explanationStrategy = strategy,
                trigger = "Universal ${classification.doubtCategory.label}",
                reason = reason,
                allowTtsAutoSpeak = userExplicitlyRequested && !isDeviceLocked,
                recommendUnderstandingCheck = false,
                targetConceptId = conceptId,
                prerequisiteGap = learningGap
            )
        }

        // Rule 4: Personal Learning Mode — adaptive pedagogical selection
        val allowTts = !isDeviceLocked && OperatingModeController.shouldAllowAutoSpeak(
            userExplicitlyRequested = userExplicitlyRequested
        )

        // Priority A: Missing prerequisite gap detected across knowledge graph
        if (classification.doubtCategory == DoubtCategory.MISSING_PREREQUISITE ||
            (learningGap != null && learningGap.severityScore >= 0.45f)
        ) {
            val prereqName = learningGap?.missingPrerequisiteTitle
                ?: classification.possiblePrerequisiteConcepts.firstOrNull()
                ?: "foundational prerequisite"
            return AgentDecision(
                operatingMode = operatingMode,
                selectedAction = AgentAction.TEACH_PREREQUISITE_FIRST,
                explanationStrategy = ExplanationStrategy.PREREQUISITE_BRIDGE,
                trigger = "Prerequisite Gap ($prereqName)",
                reason = learningGap?.reason
                    ?: "Detected missing foundation in $prereqName; teaching the prerequisite first accelerates understanding.",
                allowTtsAutoSpeak = allowTts,
                recommendUnderstandingCheck = true,
                targetConceptId = conceptId,
                prerequisiteGap = learningGap
            )
        }

        // Priority B: Request for example
        if (classification.doubtCategory == DoubtCategory.REQUEST_FOR_EXAMPLE) {
            return AgentDecision(
                operatingMode = operatingMode,
                selectedAction = AgentAction.WORKED_EXAMPLE,
                explanationStrategy = ExplanationStrategy.STEP_BY_STEP_EXAMPLE,
                trigger = classification.doubtCategory.label,
                reason = "Selected a step-by-step worked example because concrete examples resolve procedural doubts fastest.",
                allowTtsAutoSpeak = allowTts,
                recommendUnderstandingCheck = false,
                targetConceptId = conceptId
            )
        }

        // Priority C: Misconception or clarification request
        if (classification.doubtCategory == DoubtCategory.POSSIBLE_MISCONCEPTION ||
            classification.doubtCategory == DoubtCategory.CLARIFICATION_REQUEST
        ) {
            return AgentDecision(
                operatingMode = operatingMode,
                selectedAction = AgentAction.ASK_CLARIFICATION,
                explanationStrategy = ExplanationStrategy.SOCRATIC_PROBE,
                trigger = classification.doubtCategory.label,
                reason = "Detected a possible misconception or ambiguity; clarifying the exact mental model before expanding avoids reinforcing errors.",
                allowTtsAutoSpeak = allowTts,
                recommendUnderstandingCheck = true,
                targetConceptId = conceptId
            )
        }

        // Priority D: Repeated doubt without prior verification check -> verify understanding
        val doubtCount = conceptMastery?.doubtCount ?: 0
        val verifiedPasses = conceptMastery?.verificationPassCount ?: 0
        if (doubtCount >= 2 && verifiedPasses == 0 && priorUnverifiedDoubtsCount >= 2) {
            return AgentDecision(
                operatingMode = operatingMode,
                selectedAction = AgentAction.TRIGGER_UNDERSTANDING_CHECK,
                explanationStrategy = ExplanationStrategy.ANALOGY_AND_INTUITION,
                trigger = "Repeated Doubt ($doubtCount questions, unverified)",
                reason = "Concept has triggered $doubtCount doubts without an understanding check; intuition explanation + quick verification check recommended.",
                allowTtsAutoSpeak = allowTts,
                recommendUnderstandingCheck = true,
                targetConceptId = conceptId
            )
        }

        // Priority E: Conceptual confusion -> intuition + understanding check recommended
        if (classification.doubtCategory == DoubtCategory.CONCEPTUAL_CONFUSION) {
            return AgentDecision(
                operatingMode = operatingMode,
                selectedAction = AgentAction.DETAILED_EXPLANATION,
                explanationStrategy = ExplanationStrategy.ANALOGY_AND_INTUITION,
                trigger = classification.doubtCategory.label,
                reason = "Selected intuition-first breakdown because statement signals deep conceptual confusion.",
                allowTtsAutoSpeak = allowTts,
                recommendUnderstandingCheck = true,
                targetConceptId = conceptId
            )
        }

        // Default: Direct question
        return AgentDecision(
            operatingMode = operatingMode,
            selectedAction = AgentAction.DETAILED_EXPLANATION,
            explanationStrategy = ExplanationStrategy.CONCISE_DEFINITION,
            trigger = classification.doubtCategory.label,
            reason = "Direct question answered with structured quick summary and detailed explanation.",
            allowTtsAutoSpeak = allowTts,
            recommendUnderstandingCheck = (conceptMastery?.doubtCount ?: 0) >= 2,
            targetConceptId = conceptId
        )
    }
}
