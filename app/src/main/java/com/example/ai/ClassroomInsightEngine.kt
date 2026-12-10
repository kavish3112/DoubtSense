package com.example.ai

import com.example.data.local.ClassroomDao
import com.example.data.model.AggregatedDoubt
import com.example.data.model.ClassroomSession
import com.example.data.model.StructuredDoubtClassification
import java.util.Locale

data class ClassroomInsightReport(
    val sessionTitle: String,
    val totalConfusionSignals: Int,
    val hotspots: List<AggregatedDoubt>,
    val revisitRecommendations: List<String>,
    val anonymisedDraftReport: String
)

/**
 * Innovation 7: Classroom Intelligence Mode Insight Engine.
 * Clusters anonymised confusion signals by shared concept and prerequisite chain,
 * recommending which foundational topic the teacher should revisit without collecting
 * or ranking individual participants.
 */
object ClassroomInsightEngine {

    private val EMAIL_PII_REGEX = Regex("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}")
    private val INTRO_NAME_REGEX = Regex("""(?i:\b(?:i\s+am|my\s+name\s+is|this\s+is)\s+)[A-Z][a-z]+(?:\s+[A-Z][a-z]+)?\b""")

    fun sanitizeRepresentativeText(raw: String): String {
        return raw.trim()
            .replace(EMAIL_PII_REGEX, "[redacted]")
            .replace(INTRO_NAME_REGEX, "[participant]")
            .take(180)
    }

    suspend fun recordAnonymisedSignal(
        classroomSessionId: Long,
        classification: StructuredDoubtClassification,
        classroomDao: ClassroomDao,
        nowMillis: Long = System.currentTimeMillis()
    ): ClassroomInsightReport {
        val matchedIds = KnowledgeGraphManager.matchConceptIds(
            queryOrTopic = "${classification.mainConcept} ${classification.topic} ${classification.originalTranscript}",
            extraConcepts = classification.possiblePrerequisiteConcepts + classification.subject
        )
        val conceptId = matchedIds.firstOrNull()
            ?: LearningGapDetector.normalizeSlug(classification.mainConcept.ifBlank { classification.topic })
        val node = KnowledgeGraphManager.SEED_NODES.firstOrNull { it.conceptId == conceptId }
        val conceptTitle = node?.title ?: classification.mainConcept.ifBlank { classification.topic }

        val existing = classroomDao.findAggregatedByConcept(classroomSessionId, conceptId)
        val newCount = (existing?.occurrenceCount ?: 0) + 1
        classroomDao.upsertAggregatedDoubt(
            AggregatedDoubt(
                id = existing?.id ?: 0L,
                classroomSessionId = classroomSessionId,
                conceptId = conceptId,
                conceptTitle = conceptTitle,
                subject = node?.subject ?: classification.subject,
                confusionCategory = classification.doubtCategory.label,
                occurrenceCount = newCount,
                representativeQuestion = sanitizeRepresentativeText(classification.originalTranscript),
                requiresRevisit = newCount >= 2,
                lastUpdatedAt = nowMillis
            )
        )

        val session = classroomDao.getSessionById(classroomSessionId)
        val allAggregated = classroomDao.getAggregatedDoubtsOnce(classroomSessionId)
        val report = buildInsightReport(
            sessionTitle = session?.sessionTitle ?: "Classroom Session",
            aggregatedDoubts = allAggregated
        )
        if (session != null) {
            classroomDao.updateSession(
                session.copy(
                    signalCount = report.totalConfusionSignals,
                    revisitRecommendation = report.revisitRecommendations.joinToString("\n"),
                    reportSummary = report.anonymisedDraftReport
                )
            )
        }
        return report
    }

    fun buildInsightReport(
        sessionTitle: String,
        aggregatedDoubts: List<AggregatedDoubt>
    ): ClassroomInsightReport {
        val sorted = aggregatedDoubts.sortedByDescending { it.occurrenceCount }
        val totalSignals = sorted.sumOf { it.occurrenceCount }

        val prerequisiteVotes = mutableMapOf<String, MutableSet<String>>()
        sorted.forEach { item ->
            val directPrereqs = KnowledgeGraphManager.findPrerequisitesInGraph(
                conceptId = item.conceptId,
                maxDepth = 1
            )
            directPrereqs.forEach { prereq ->
                prerequisiteVotes.getOrPut(prereq.title) { linkedSetOf() }.add(item.conceptTitle)
            }
            // Domain cluster rule for neural network topics (e.g. activation functions, gradient descent, backpropagation)
            val lower = "${item.conceptTitle} ${item.representativeQuestion}".lowercase(Locale.US)
            if (lower.contains("activation function") || lower.contains("relu") || lower.contains("sigmoid")) {
                prerequisiteVotes.getOrPut("Activation Functions") { linkedSetOf() }.add(item.conceptTitle)
            }
        }

        val revisitRecs = mutableListOf<String>()
        sorted.filter { it.occurrenceCount >= 2 || it.requiresRevisit }.take(3).forEach { hotspot ->
            revisitRecs.add("Revisit '${hotspot.conceptTitle}' (${hotspot.occurrenceCount} anonymised confusion signals)")
        }
        prerequisiteVotes.entries
            .filter { it.value.size >= 2 }
            .sortedByDescending { it.value.size }
            .forEach { (prereqTitle, dependents) ->
                revisitRecs.add(
                    "Foundational topic '$prereqTitle' connects doubts across ${dependents.joinToString(", ")} — consider reviewing it before continuing."
                )
            }

        if (revisitRecs.isEmpty() && sorted.isNotEmpty()) {
            revisitRecs.add("Monitor '${sorted.first().conceptTitle}' (1 signal recorded; continue gathering anonymised feedback).")
        }

        val draft = buildString {
            appendLine("Classroom Intelligence Report — $sessionTitle (Anonymised)")
            appendLine("Total Confusion Signals: $totalSignals across ${sorted.size} topic(s)")
            appendLine()
            appendLine("Frequently Confusing Topics:")
            if (sorted.isEmpty()) {
                appendLine("- No confusion signals recorded yet.")
            } else {
                sorted.forEach { item ->
                    appendLine("- ${item.conceptTitle} (${item.subject}): ${item.occurrenceCount} signal(s) [${item.confusionCategory}]")
                }
            }
            appendLine()
            appendLine("Recommended Topics to Revisit:")
            if (revisitRecs.isEmpty()) {
                appendLine("- No revisit hotspots identified yet.")
            } else {
                revisitRecs.forEach { rec -> appendLine("- $rec") }
            }
        }.trim()

        return ClassroomInsightReport(
            sessionTitle = sessionTitle,
            totalConfusionSignals = totalSignals,
            hotspots = sorted,
            revisitRecommendations = revisitRecs.distinct(),
            anonymisedDraftReport = draft
        )
    }
}
