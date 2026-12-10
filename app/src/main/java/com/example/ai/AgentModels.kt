package com.example.ai

/**
 * Bounded, deterministic set of interventions the Adaptive Learning Agent may execute.
 */
enum class AgentAction(
    val label: String,
    val badgeText: String
) {
    SILENT_RECORD_ONLY("Silent record only", "Silent Record"),
    SHORT_PRIVATE_TIP("Short private tip", "Private Tip"),
    DETAILED_EXPLANATION("Detailed explanation", "Detailed Breakdown"),
    TEACH_PREREQUISITE_FIRST("Teach prerequisite first", "Prerequisite First"),
    WORKED_EXAMPLE("Worked example", "Worked Example"),
    ASK_CLARIFICATION("Ask clarification question", "Clarification Prompt"),
    TRIGGER_UNDERSTANDING_CHECK("Trigger understanding check", "Check Understanding"),
    NO_ACTION("No intervention required", "No Action")
}

/**
 * Pedagogical framing selected for explaining a concept.
 */
enum class ExplanationStrategy(val label: String) {
    CONCISE_DEFINITION("Concise Definition"),
    ANALOGY_AND_INTUITION("Analogy & Intuition"),
    STEP_BY_STEP_EXAMPLE("Step-by-Step Worked Example"),
    PREREQUISITE_BRIDGE("Prerequisite Bridge"),
    SOCRATIC_PROBE("Socratic Clarification"),
    AGGREGATED_SILENT_LOG("Anonymised Classroom Signal")
}

/**
 * Explainable output from [AdaptiveLearningAgent].
 */
data class AgentDecision(
    val operatingMode: OperatingMode,
    val selectedAction: AgentAction,
    val explanationStrategy: ExplanationStrategy,
    val trigger: String,
    val reason: String,
    val allowTtsAutoSpeak: Boolean,
    val recommendUnderstandingCheck: Boolean,
    val targetConceptId: String,
    val prerequisiteGap: LearningGapRecommendation? = null,
    val fallbackApplied: Boolean = false
)
