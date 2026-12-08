package com.example.util

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration

enum class MarkerCategory(val displayLabel: String) {
    DOUBT_SPAN("Doubt Span"),
    HESITATION_MARKER("Uncertainty Marker"),
    QUESTION_TOKEN("Question Cue"),
    CLARIFICATION_NEEDED("Ambiguous")
}

data class DetectedMarker(
    val text: String,
    val range: IntRange,
    val category: MarkerCategory,
    val label: String = category.displayLabel
)

data class ProcessedTextAnalysis(
    val text: String,
    val flaggedSegments: List<String>,
    val flaggedRanges: List<IntRange>,
    val markers: List<DetectedMarker>,
    val hasUncertaintySignals: Boolean
)

/**
 * Extracts and visually highlights the exact segment(s) of a user's chat input
 * that the AI flagged as a doubt, confusion, or uncertainty marker.
 */
object DoubtSegmentHighlighter {

    private val speakerPrefixRegex = Regex("""^[A-Za-z][A-Za-z0-9 _-]{0,24}:\s+""")

    private val doubtMarkerPhrases = listOf(
        "don't understand",
        "do not understand",
        "dont understand",
        "doesn't make sense",
        "does not make sense",
        "makes no sense",
        "not completely sure",
        "not sure",
        "confused about",
        "confused why",
        "confused how",
        "i'm lost",
        "i am lost",
        "lost here",
        "hard to follow",
        "don't get",
        "dont get",
        "no idea",
        "stuck on",
        "isn't clear",
        "isnt clear",
        "what is the difference",
        "why does",
        "why do",
        "why can",
        "why is",
        "why are",
        "how does",
        "how do",
        "how can",
        "how come",
        "could you explain",
        "can you explain",
        "could it be",
        "what does",
        "what is",
        "what are",
        "which one",
        "i wonder",
        "wondering"
    )

    private val hesitationMarkerPhrases = listOf(
        "don't understand",
        "do not understand",
        "dont understand",
        "doesn't make sense",
        "does not make sense",
        "makes no sense",
        "not completely sure",
        "not sure",
        "confused about",
        "confused why",
        "confused how",
        "confused",
        "i'm lost",
        "i am lost",
        "lost here",
        "hard to follow",
        "don't get",
        "dont get",
        "no idea",
        "stuck on",
        "isn't clear",
        "isnt clear",
        "unclear",
        "unsure",
        "uncertain",
        "puzzled",
        "could you explain",
        "can you explain",
        "i wonder",
        "wondering",
        "maybe",
        "probably",
        "i guess",
        "wait"
    )

    private val questionWords = setOf(
        "why",
        "how",
        "what",
        "which",
        "where",
        "when",
        "explain",
        "clarify"
    )

    private val clauseSplitterRegex = Regex(
        pattern = """(?<=[.?;!])\s+|,\s+(?=(?:but|wait|however|although|except|why|how|what|when|where|which|who|not sure|confused|i don't|i do not)\b)|\s+(?=but\s+(?:why|how|what|i don't|i'm not|confused))""",
        option = RegexOption.IGNORE_CASE
    )

    /**
     * Resolves concrete substrings within [inputText] representing the flagged doubt segment(s).
     * Never returns strings that cannot be anchored or meaningfully displayed for [inputText].
     */
    fun extractFlaggedSegments(
        inputText: String,
        aiSegments: List<String> = emptyList(),
        doubtSnippet: String = "",
        keyConcepts: String = ""
    ): List<String> {
        val cleanInput = inputText.trim()
        if (cleanInput.isBlank()) return emptyList()

        // 1. Prefer valid AI-extracted segments that appear inside inputText (case-insensitive)
        val matchedAiSegments = aiSegments
            .map { it.trim().trim('"', '\'') }
            .filter { it.length >= 4 }
            .mapNotNull { candidate -> findExactSubstringPreservingCase(cleanInput, candidate) }
            .distinctBy { it.lowercase() }
            .take(3)
        if (matchedAiSegments.isNotEmpty()) {
            return matchedAiSegments
        }

        // 2. Check clauses within the user's message after stripping optional "Speaker: " prefix
        val prefixMatch = speakerPrefixRegex.find(cleanInput)
        val body = if (prefixMatch != null) cleanInput.substring(prefixMatch.range.last + 1).trim() else cleanInput

        val clauses = body
            .split(clauseSplitterRegex)
            .map { it.trim() }
            .filter { it.length >= 4 }

        if (clauses.size > 1) {
            val flaggedClauses = clauses.filter { clause -> isDoubtClause(clause) }
            if (flaggedClauses.isNotEmpty()) {
                return flaggedClauses
                    .mapNotNull { findExactSubstringPreservingCase(cleanInput, it) ?: it }
                    .distinctBy { it.lowercase() }
                    .take(3)
            }
        }

        // 3. Check if doubtSnippet is a narrower exact span inside cleanInput
        val strippedSnippet = stripSpeakerPrefix(doubtSnippet).trim().trim('"', '\'')
        if (strippedSnippet.length in 4 until body.length) {
            findExactSubstringPreservingCase(cleanInput, strippedSnippet)?.let { exact ->
                return listOf(exact)
            }
        }

        // 4. Trim leading discourse filler ("Wait, ", "So ", "Okay, ") when isolating the core question span
        val trimmedStarter = body.replaceFirst(
            Regex("""^(?:wait|so|well|okay|ok|um|uh|actually)[,\s]+""", RegexOption.IGNORE_CASE),
            ""
        ).trim()
        if (trimmedStarter.length >= 4 && trimmedStarter.length < body.length && isDoubtClause(trimmedStarter)) {
            findExactSubstringPreservingCase(cleanInput, trimmedStarter)?.let { exact ->
                return listOf(exact)
            }
        }

        // 5. Fallback: highlight the full utterance body (excluding speaker label) or concept mentions
        if (body.isNotBlank()) {
            return listOf(body)
        }

        val concepts = keyConcepts.split(",").map { it.trim() }.filter { it.length >= 3 }
        val conceptMatches = concepts.mapNotNull { findExactSubstringPreservingCase(cleanInput, it) }.take(2)
        return if (conceptMatches.isNotEmpty()) conceptMatches else listOf(cleanInput)
    }

    /**
     * Lightweight real-time extraction for partial transcripts while the user is speaking/typing.
     */
    fun detectLivePartialSegments(partialText: String): List<String> {
        val clean = partialText.trim()
        if (clean.length < 6) return emptyList()
        val clauses = clean
            .split(clauseSplitterRegex)
            .map { it.trim() }
            .filter { it.length >= 4 }
        val flagged = clauses.filter { isDoubtClause(it) }
        return if (flagged.isNotEmpty()) {
            flagged.distinctBy { it.lowercase() }.take(2)
        } else if (isDoubtClause(clean)) {
            listOf(stripSpeakerPrefix(clean))
        } else {
            emptyList()
        }
    }

    fun isDoubtClause(clause: String): Boolean {
        val lower = clause.lowercase().trim()
        if (lower.isBlank()) return false
        if (lower.endsWith("?") || lower.contains("?")) return true
        if (doubtMarkerPhrases.any { lower.contains(it) }) return true
        val tokens = lower.split(Regex("[\\s,.!?;:]+")).filter { it.isNotBlank() }
        return tokens.any { it in setOf("why", "how", "what", "which", "confused", "explain", "clarify", "unsure", "unclear") }
    }

    /**
     * Extracts fine-grained uncertainty markers, question cues, and flagged doubt spans
     * for real-time highlighting inside the Doubt Highlighter UI.
     */
    fun extractUncertaintyMarkers(
        text: String,
        aiSegments: List<String> = emptyList(),
        isAmbiguous: Boolean = false
    ): List<DetectedMarker> {
        if (text.isBlank()) return emptyList()

        val collected = mutableListOf<DetectedMarker>()

        // 1. Phrase-level hesitation & uncertainty markers
        hesitationMarkerPhrases.forEach { phrase ->
            val pattern = Regex("""(?<!\w)${Regex.escape(phrase)}(?!\w)""", RegexOption.IGNORE_CASE)
            pattern.findAll(text).forEach { match ->
                collected.add(
                    DetectedMarker(
                        text = match.value,
                        range = match.range,
                        category = MarkerCategory.HESITATION_MARKER,
                        label = "Uncertainty"
                    )
                )
            }
        }

        // 2. Interrogative & clarification tokens
        val wordPattern = Regex("""\b(${questionWords.joinToString("|")})\b""", RegexOption.IGNORE_CASE)
        wordPattern.findAll(text).forEach { match ->
            val alreadyCovered = collected.any { existing ->
                match.range.first >= existing.range.first && match.range.last <= existing.range.last
            }
            if (!alreadyCovered) {
                collected.add(
                    DetectedMarker(
                        text = match.value,
                        range = match.range,
                        category = MarkerCategory.QUESTION_TOKEN,
                        label = "Question Cue"
                    )
                )
            }
        }

        // 3. Explicit question marks
        text.forEachIndexed { idx, ch ->
            if (ch == '?') {
                collected.add(
                    DetectedMarker(
                        text = "?",
                        range = idx..idx,
                        category = MarkerCategory.QUESTION_TOKEN,
                        label = "Question Mark"
                    )
                )
            }
        }

        // 4. Deduplicate overlapping spans (prefer earlier & longer matches)
        val sortedMarkers = collected.sortedWith(
            compareBy<DetectedMarker> { it.range.first }
                .thenByDescending { it.range.last - it.range.first }
        )
        val nonOverlapping = mutableListOf<DetectedMarker>()
        sortedMarkers.forEach { candidate ->
            val overlaps = nonOverlapping.any { existing ->
                candidate.range.first <= existing.range.last && candidate.range.last >= existing.range.first
            }
            if (!overlaps) {
                nonOverlapping.add(candidate)
            }
        }

        // 5. Attach broader flagged doubt segments when provided or detected inline
        val resolvedDoubtSegments = if (aiSegments.isNotEmpty()) {
            aiSegments
        } else {
            detectLivePartialSegments(text)
        }
        val doubtCategory = if (isAmbiguous) MarkerCategory.CLARIFICATION_NEEDED else MarkerCategory.DOUBT_SPAN
        val doubtRanges = findHighlightRanges(text, resolvedDoubtSegments)
        doubtRanges.forEach { range ->
            val segmentText = text.substring(range.first, range.last + 1)
            if (nonOverlapping.none { it.range == range }) {
                nonOverlapping.add(
                    DetectedMarker(
                        text = segmentText,
                        range = range,
                        category = doubtCategory,
                        label = if (isAmbiguous) "Ambiguous Doubt" else "Doubt Span"
                    )
                )
            }
        }

        return nonOverlapping.sortedBy { it.range.first }
    }

    fun analyzeProcessedText(
        text: String,
        aiSegments: List<String> = emptyList(),
        isAmbiguous: Boolean = false
    ): ProcessedTextAnalysis {
        if (text.isBlank()) {
            return ProcessedTextAnalysis(
                text = text,
                flaggedSegments = emptyList(),
                flaggedRanges = emptyList(),
                markers = emptyList(),
                hasUncertaintySignals = false
            )
        }
        val resolvedSegments = if (aiSegments.isNotEmpty()) aiSegments else detectLivePartialSegments(text)
        val flaggedRanges = findHighlightRanges(text, resolvedSegments)
        val markers = extractUncertaintyMarkers(text, resolvedSegments, isAmbiguous)
        val hasSignals = flaggedRanges.isNotEmpty() || markers.isNotEmpty() || isDoubtClause(text)
        return ProcessedTextAnalysis(
            text = text,
            flaggedSegments = resolvedSegments,
            flaggedRanges = flaggedRanges,
            markers = markers,
            hasUncertaintySignals = hasSignals
        )
    }

    fun findHighlightRanges(fullText: String, flaggedSegments: List<String>): List<IntRange> {
        if (fullText.isBlank() || flaggedSegments.isEmpty()) return emptyList()
        val rawRanges = mutableListOf<IntRange>()
        flaggedSegments.forEach { segment ->
            val needle = segment.trim()
            if (needle.isBlank()) return@forEach
            var searchStart = 0
            while (searchStart < fullText.length) {
                val idx = fullText.indexOf(needle, startIndex = searchStart, ignoreCase = true)
                if (idx < 0) break
                val endInclusive = (idx + needle.length - 1).coerceAtMost(fullText.lastIndex)
                if (endInclusive >= idx) {
                    rawRanges.add(idx..endInclusive)
                }
                searchStart = idx + needle.length
            }
        }
        if (rawRanges.isEmpty()) return emptyList()

        // Merge overlapping or adjacent ranges
        val sorted = rawRanges.sortedBy { it.first }
        val merged = mutableListOf<IntRange>()
        var current = sorted.first()
        for (i in 1 until sorted.size) {
            val next = sorted[i]
            if (next.first <= current.last + 1) {
                current = current.first..maxOf(current.last, next.last)
            } else {
                merged.add(current)
                current = next
            }
        }
        merged.add(current)
        return merged
    }

    fun buildHighlightedDoubtAnnotatedString(
        text: String,
        flaggedSegments: List<String>,
        highlightBackground: Color,
        highlightForeground: Color
    ): AnnotatedString {
        val ranges = findHighlightRanges(text, flaggedSegments)
        if (ranges.isEmpty()) return AnnotatedString(text)

        return buildAnnotatedString {
            var cursor = 0
            ranges.forEach { range ->
                if (range.first > cursor) {
                    append(text.substring(cursor, range.first))
                }
                val startOffset = length
                val segmentText = text.substring(range.first, range.last + 1)
                append(segmentText)
                addStyle(
                    style = SpanStyle(
                        background = highlightBackground,
                        color = highlightForeground,
                        fontWeight = FontWeight.Bold,
                        textDecoration = TextDecoration.Underline
                    ),
                    start = startOffset,
                    end = length
                )
                cursor = range.last + 1
            }
            if (cursor < text.length) {
                append(text.substring(cursor))
            }
        }
    }

    /**
     * Renders both broad doubt spans AND fine-grained inline uncertainty/question markers
     * as layered [SpanStyle] spans for real-time highlight inspection.
     */
    fun buildMultiMarkerAnnotatedString(
        text: String,
        analysis: ProcessedTextAnalysis,
        doubtBackground: Color,
        doubtForeground: Color,
        uncertaintyBackground: Color,
        uncertaintyForeground: Color,
        questionCueBackground: Color,
        questionCueForeground: Color
    ): AnnotatedString {
        if (text.isBlank()) return AnnotatedString(text)
        if (analysis.flaggedRanges.isEmpty() && analysis.markers.isEmpty()) {
            return AnnotatedString(text)
        }

        return buildAnnotatedString {
            append(text)
            analysis.flaggedRanges.forEach { range ->
                val start = range.first.coerceIn(0, text.length)
                val end = (range.last + 1).coerceIn(start, text.length)
                if (end > start) {
                    addStyle(
                        style = SpanStyle(
                            background = doubtBackground,
                            color = doubtForeground,
                            fontWeight = FontWeight.SemiBold,
                            textDecoration = TextDecoration.Underline
                        ),
                        start = start,
                        end = end
                    )
                }
            }
            analysis.markers.forEach { marker ->
                if (marker.category == MarkerCategory.DOUBT_SPAN || marker.category == MarkerCategory.CLARIFICATION_NEEDED) {
                    return@forEach
                }
                val start = marker.range.first.coerceIn(0, text.length)
                val end = (marker.range.last + 1).coerceIn(start, text.length)
                if (end > start) {
                    val isQuestion = marker.category == MarkerCategory.QUESTION_TOKEN
                    addStyle(
                        style = SpanStyle(
                            background = if (isQuestion) questionCueBackground else uncertaintyBackground,
                            color = if (isQuestion) questionCueForeground else uncertaintyForeground,
                            fontWeight = FontWeight.Bold,
                            textDecoration = TextDecoration.Underline
                        ),
                        start = start,
                        end = end
                    )
                }
            }
        }
    }

    private fun stripSpeakerPrefix(text: String): String {
        val match = speakerPrefixRegex.find(text.trimStart()) ?: return text
        return text.trimStart().substring(match.range.last + 1)
    }

    private fun findExactSubstringPreservingCase(haystack: String, needle: String): String? {
        val cleanNeedle = needle.trim()
        if (cleanNeedle.isBlank()) return null
        val idx = haystack.indexOf(cleanNeedle, ignoreCase = true)
        if (idx < 0) return null
        return haystack.substring(idx, (idx + cleanNeedle.length).coerceAtMost(haystack.length))
    }
}
