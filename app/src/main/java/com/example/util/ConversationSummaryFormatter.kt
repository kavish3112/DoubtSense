package com.example.util

import com.example.data.model.DoubtItem
import com.example.service.ChatTurnHighlightState
import com.example.service.LiveChatTurn
import com.example.service.ThreadDoubtEntry
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class ConversationSummaryStyle {
    CLEAN_TEXT,
    MARKDOWN
}

/**
 * Formats the current conversation—including the user's statements, flagged doubt segments,
 * and AI-identified doubts/answers—into clean, copy-ready text or Markdown.
 */
object ConversationSummaryFormatter {

    private val timestampFormat = SimpleDateFormat("MMM dd, yyyy • hh:mm a", Locale.getDefault())

    fun buildCopyableSummary(
        turns: List<LiveChatTurn>,
        threadDoubts: List<ThreadDoubtEntry>,
        fallbackHistory: List<String> = emptyList(),
        fallbackLatestDoubt: DoubtItem? = null,
        style: ConversationSummaryStyle = ConversationSummaryStyle.CLEAN_TEXT,
        nowMillis: Long = System.currentTimeMillis()
    ): String {
        val effectiveStatements: List<LiveChatTurn> = if (turns.isNotEmpty()) {
            turns
        } else {
            fallbackHistory.mapIndexed { idx, text ->
                LiveChatTurn(
                    id = (idx + 1).toLong(),
                    text = text,
                    timestamp = nowMillis
                )
            }
        }

        val effectiveDoubts: List<ThreadDoubtEntry> = if (threadDoubts.isNotEmpty()) {
            threadDoubts
        } else if (fallbackLatestDoubt != null && effectiveStatements.isNotEmpty()) {
            listOf(
                ThreadDoubtEntry(
                    indexInThread = 1,
                    doubt = fallbackLatestDoubt,
                    turnId = -1L,
                    flaggedSegments = DoubtSegmentHighlighter.extractFlaggedSegments(
                        inputText = fallbackLatestDoubt.doubtSnippet,
                        doubtSnippet = fallbackLatestDoubt.doubtSnippet,
                        keyConcepts = fallbackLatestDoubt.importantConcepts
                    ),
                    clarificationQuestions = emptyList()
                )
            )
        } else {
            emptyList()
        }

        val generatedAt = timestampFormat.format(Date(nowMillis))
        val primaryTopic = effectiveDoubts.lastOrNull()?.doubt?.topic
            ?.takeIf { it.isNotBlank() }
            ?: "Live Conversation"

        return when (style) {
            ConversationSummaryStyle.CLEAN_TEXT -> buildCleanText(
                generatedAt = generatedAt,
                primaryTopic = primaryTopic,
                statements = effectiveStatements,
                doubts = effectiveDoubts
            )
            ConversationSummaryStyle.MARKDOWN -> buildMarkdown(
                generatedAt = generatedAt,
                primaryTopic = primaryTopic,
                statements = effectiveStatements,
                doubts = effectiveDoubts
            )
        }
    }

    private fun buildCleanText(
        generatedAt: String,
        primaryTopic: String,
        statements: List<LiveChatTurn>,
        doubts: List<ThreadDoubtEntry>
    ): String = buildString {
        appendLine("DoubtSense — Current Conversation Summary")
        appendLine("Topic: $primaryTopic")
        appendLine("Generated: $generatedAt")
        appendLine("Statements: ${statements.size} | AI-Identified Doubts: ${doubts.size}")
        appendLine()

        appendLine("USER STATEMENTS:")
        if (statements.isEmpty()) {
            appendLine("- No user statements recorded in the current conversation yet.")
        } else {
            statements.forEachIndexed { idx, turn ->
                val isDoubt = turn.highlightState == ChatTurnHighlightState.DOUBT_CONFIRMED ||
                    turn.highlightState == ChatTurnHighlightState.AMBIGUOUS_DOUBT ||
                    turn.doubtId != null
                val marker = if (isDoubt) " [Doubt Flagged]" else ""
                appendLine("${idx + 1}. ${turn.text}$marker")
                if (isDoubt && turn.flaggedSegments.isNotEmpty()) {
                    appendLine("   Flagged segment(s): ${turn.flaggedSegments.joinToString(" | ") { "\"$it\"" }}")
                }
            }
        }

        appendLine()
        appendLine("AI-IDENTIFIED DOUBTS:")
        if (doubts.isEmpty()) {
            appendLine("- No doubts detected in the current conversation yet.")
        } else {
            doubts.forEachIndexed { idx, entry ->
                val doubt = entry.doubt
                val subjectTag = doubt.subject.takeIf { it.isNotBlank() }?.let { " [$it]" } ?: ""
                val confidencePct = (doubt.confidenceScore * 100).toInt().coerceIn(0, 100)
                appendLine("${idx + 1}. ${doubt.topic.ifBlank { "Detected Doubt" }}$subjectTag ($confidencePct% confidence)")
                val segmentSummary = entry.flaggedSegments.joinToString(" | ") { "\"$it\"" }
                    .ifBlank { "\"${doubt.doubtSnippet}\"" }
                appendLine("   - Flagged Doubt: $segmentSummary")
                if (doubt.intent.isNotBlank()) {
                    appendLine("   - Intent: ${doubt.intent}")
                }
                if (doubt.quickAnswer.isNotBlank()) {
                    appendLine("   - AI Answer: ${doubt.quickAnswer}")
                }
                if (entry.clarificationQuestions.isNotEmpty()) {
                    appendLine("   - Suggested Clarifications:")
                    entry.clarificationQuestions.take(3).forEachIndexed { qIdx, q ->
                        appendLine("     ${qIdx + 1}) $q")
                    }
                }
                if (idx < doubts.lastIndex) {
                    appendLine()
                }
            }
        }
    }.trimEnd()

    private fun buildMarkdown(
        generatedAt: String,
        primaryTopic: String,
        statements: List<LiveChatTurn>,
        doubts: List<ThreadDoubtEntry>
    ): String = buildString {
        appendLine("# DoubtSense Conversation Summary")
        appendLine("- **Topic:** $primaryTopic")
        appendLine("- **Generated:** $generatedAt")
        appendLine("- **Statements:** ${statements.size} | **AI-Identified Doubts:** ${doubts.size}")
        appendLine()

        appendLine("## User Statements")
        if (statements.isEmpty()) {
            appendLine("_No user statements recorded in the current conversation yet._")
        } else {
            statements.forEachIndexed { idx, turn ->
                val isDoubt = turn.highlightState == ChatTurnHighlightState.DOUBT_CONFIRMED ||
                    turn.highlightState == ChatTurnHighlightState.AMBIGUOUS_DOUBT ||
                    turn.doubtId != null
                val badge = if (isDoubt) " **(Doubt Flagged)**" else ""
                appendLine("${idx + 1}. ${turn.text}$badge")
                if (isDoubt && turn.flaggedSegments.isNotEmpty()) {
                    appendLine("   - Flagged: ${turn.flaggedSegments.joinToString(", ") { "`$it`" }}")
                }
            }
        }

        appendLine()
        appendLine("## AI-Identified Doubts")
        if (doubts.isEmpty()) {
            appendLine("_No doubts detected in the current conversation yet._")
        } else {
            doubts.forEachIndexed { idx, entry ->
                val doubt = entry.doubt
                val subjectTag = doubt.subject.takeIf { it.isNotBlank() }?.let { " ($it)" } ?: ""
                val confidencePct = (doubt.confidenceScore * 100).toInt().coerceIn(0, 100)
                appendLine("### ${idx + 1}. ${doubt.topic.ifBlank { "Detected Doubt" }}$subjectTag — $confidencePct%")
                val segmentSummary = entry.flaggedSegments.joinToString(", ") { "\"$it\"" }
                    .ifBlank { "\"${doubt.doubtSnippet}\"" }
                appendLine("- **Flagged Doubt:** $segmentSummary")
                if (doubt.intent.isNotBlank()) {
                    appendLine("- **Intent:** ${doubt.intent}")
                }
                if (doubt.quickAnswer.isNotBlank()) {
                    appendLine("- **AI Answer:** ${doubt.quickAnswer}")
                }
                if (entry.clarificationQuestions.isNotEmpty()) {
                    appendLine("- **Suggested Clarifications:**")
                    entry.clarificationQuestions.take(3).forEach { q ->
                        appendLine("  - $q")
                    }
                }
                if (idx < doubts.lastIndex) {
                    appendLine()
                }
            }
        }
    }.trimEnd()
}
