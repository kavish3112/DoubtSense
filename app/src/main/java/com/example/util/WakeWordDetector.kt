package com.example.util

/**
 * Result of matching a spoken utterance or transcript against the user's configured app nickname.
 */
data class WakeWordMatch(
    val matched: Boolean,
    val nicknameUsed: String = "",
    val inlineCommand: String = "",
    val rawTranscript: String = ""
)

/**
 * Pure-Kotlin wake-word / nickname detector enabling Siri / Hey Google style voice activation.
 * Recognizes the user's custom app nickname (with optional greeting prefixes like "Hey", "Ok",
 * "Hi"), handles STT split/joined compound words (e.g., "doubt sense" vs "DoubtSense"),
 * tolerates minor 1-character ASR misspellings on longer names after a greeting, and extracts
 * any follow-up question spoken in the same breath.
 */
object WakeWordDetector {

    private val greetingPrefixes = listOf("hey", "ok", "okay", "hi", "hello", "yo")
    private val leadingFillers = listOf("um", "uh", "well", "please")

    fun sanitizeNickname(raw: String): String {
        return raw.replace(Regex("[^a-zA-Z0-9\\s'-]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(32)
    }

    fun normalizeTokens(text: String): List<String> {
        return text.lowercase()
            .replace(Regex("[^a-z0-9\\s]"), " ")
            .split(Regex("\\s+"))
            .filter { it.isNotBlank() }
    }

    fun detectWakeNickname(
        transcript: String,
        configuredNickname: String,
        sensitivity: WakeSensitivityLevel = WakeSensitivityLevel.HIGH
    ): WakeWordMatch {
        val rawTrimmed = transcript.trim()
        val cleanNickname = sanitizeNickname(configuredNickname)
        if (rawTrimmed.isBlank() || cleanNickname.isBlank()) {
            return WakeWordMatch(matched = false, rawTranscript = rawTrimmed)
        }

        val nickTokens = normalizeTokens(cleanNickname)
        if (nickTokens.isEmpty()) {
            return WakeWordMatch(matched = false, rawTranscript = rawTrimmed)
        }

        val rawWordsWithBounds = extractWordsWithBounds(rawTrimmed)
        val normWords = rawWordsWithBounds.map { it.normalized }
        if (normWords.isEmpty()) {
            return WakeWordMatch(matched = false, rawTranscript = rawTrimmed)
        }

        val baseTokens = if (nickTokens.size > 1 && nickTokens.first() in greetingPrefixes) {
            nickTokens.drop(1)
        } else {
            nickTokens
        }
        val joinedBase = baseTokens.joinToString("")

        // Build exact & greeting-prefixed candidate sequences
        val candidateSequences = linkedSetOf<List<String>>()
        candidateSequences.add(nickTokens)
        candidateSequences.add(baseTokens)
        for (greeting in greetingPrefixes) {
            candidateSequences.add(listOf(greeting) + baseTokens)
        }
        val orderedCandidates = candidateSequences
            .filter { it.isNotEmpty() }
            .sortedByDescending { it.size }

        // Allow conversational lead-in words at the start only when not in strict LOW_POWER mode
        val maxStartOffset = if (
            sensitivity != WakeSensitivityLevel.LOW_POWER &&
            normWords.first() in leadingFillers
        ) 1 else 0

        for (candidate in orderedCandidates) {
            for (startIdx in 0..minOf(maxStartOffset, (normWords.size - candidate.size).coerceAtLeast(0))) {
                if (startIdx + candidate.size <= normWords.size &&
                    matchesSlice(normWords, startIdx, candidate)
                ) {
                    val endWordIdx = startIdx + candidate.size - 1
                    val inline = extractRemainingText(rawTrimmed, rawWordsWithBounds[endWordIdx].endExclusive)
                    return WakeWordMatch(
                        matched = true,
                        nicknameUsed = cleanNickname,
                        inlineCommand = inline,
                        rawTranscript = rawTrimmed
                    )
                }
            }

            // In HIGH/BALANCED, allow matching greeting+nickname anywhere, and also exact baseTokens anywhere
            val allowMidSentence = if (sensitivity == WakeSensitivityLevel.LOW_POWER) {
                candidate.size >= 2 && candidate.first() in greetingPrefixes
            } else {
                candidate.isNotEmpty()
            }
            if (allowMidSentence) {
                for (startIdx in 0..(normWords.size - candidate.size)) {
                    if (matchesSlice(normWords, startIdx, candidate)) {
                        val endWordIdx = startIdx + candidate.size - 1
                        val inline = extractRemainingText(rawTrimmed, rawWordsWithBounds[endWordIdx].endExclusive)
                        return WakeWordMatch(
                            matched = true,
                            nicknameUsed = cleanNickname,
                            inlineCommand = inline,
                            rawTranscript = rawTrimmed
                        )
                    }
                }
            }
        }

        // Strict Power Saver (LOW_POWER) skips expensive fuzzy/compound guessing to prevent false wakes while idle.
        if (sensitivity == WakeSensitivityLevel.LOW_POWER) {
            return WakeWordMatch(matched = false, rawTranscript = rawTrimmed)
        }

        val allowFuzzy = sensitivity == WakeSensitivityLevel.HIGH

        // Compound-word / ASR split-join & near-phonetic fallback anywhere in the utterance (BALANCED/HIGH)
        // Example: nickname "Hey DoubtSense" recognized by Android STT as "hey doubt sense ..."
        // or "Hey Jarvis" recognized as "hey jarvas ..."
        for (startIdx in normWords.indices) {
            val hasGreetingAtStart = normWords[startIdx] in greetingPrefixes
            val bodyStart = if (hasGreetingAtStart) startIdx + 1 else startIdx
            if (bodyStart >= normWords.size) continue

            // Check multi-word collapse (e.g. ["doubt", "sense"] == "doubtsense")
            var acc = ""
            val maxSpan = minOf(normWords.size - 1, bodyStart + 2)
            for (endIdx in bodyStart..maxSpan) {
                acc += normWords[endIdx]
                val matchesCompound = acc == joinedBase
                val matchesFuzzyGreeting = allowFuzzy &&
                    hasGreetingAtStart &&
                    joinedBase.length >= 5 &&
                    acc.length >= 4 &&
                    levenshteinDistance(acc, joinedBase) <= 1
                if (matchesCompound || matchesFuzzyGreeting) {
                    val inline = extractRemainingText(rawTrimmed, rawWordsWithBounds[endIdx].endExclusive)
                    return WakeWordMatch(
                        matched = true,
                        nicknameUsed = cleanNickname,
                        inlineCommand = inline,
                        rawTranscript = rawTrimmed
                    )
                }
            }
        }

        return WakeWordMatch(matched = false, rawTranscript = rawTrimmed)
    }

    /**
     * Evaluates multiple SpeechRecognizer hypotheses and returns the first matching [WakeWordMatch].
     */
    fun detectInCandidates(
        candidates: List<String>,
        configuredNickname: String,
        sensitivity: WakeSensitivityLevel = WakeSensitivityLevel.HIGH
    ): WakeWordMatch? {
        for (candidate in candidates) {
            val match = detectWakeNickname(candidate, configuredNickname, sensitivity)
            if (match.matched) return match
        }
        return null
    }

    private data class WordSpan(
        val normalized: String,
        val start: Int,
        val endExclusive: Int
    )

    private fun extractWordsWithBounds(raw: String): List<WordSpan> {
        val result = mutableListOf<WordSpan>()
        val matcher = Regex("[a-zA-Z0-9]+(?:['’][a-zA-Z]+)?")
        matcher.findAll(raw).forEach { match ->
            val lower = match.value.lowercase()
            val normalized = when {
                lower.endsWith("'s") && lower.length > 2 -> lower.dropLast(2)
                lower.endsWith("’s") && lower.length > 2 -> lower.dropLast(2)
                else -> lower.replace("'", "").replace("’", "")
            }
            if (normalized.isNotBlank()) {
                result.add(
                    WordSpan(
                        normalized = normalized,
                        start = match.range.first,
                        endExclusive = match.range.last + 1
                    )
                )
            }
        }
        return result
    }

    private fun matchesSlice(words: List<String>, startIndex: Int, pattern: List<String>): Boolean {
        if (startIndex + pattern.size > words.size) return false
        for (i in pattern.indices) {
            if (words[startIndex + i] != pattern[i]) return false
        }
        return true
    }

    private fun levenshteinDistance(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        val prev = IntArray(b.length + 1) { it }
        val curr = IntArray(b.length + 1)
        for (i in a.indices) {
            curr[0] = i + 1
            for (j in b.indices) {
                val cost = if (a[i] == b[j]) 0 else 1
                curr[j + 1] = minOf(
                    curr[j] + 1,
                    prev[j + 1] + 1,
                    prev[j] + cost
                )
            }
            curr.copyInto(prev)
        }
        return prev[b.length]
    }

    private fun extractRemainingText(raw: String, afterCharIndex: Int): String {
        if (afterCharIndex >= raw.length) return ""
        return raw.substring(afterCharIndex)
            .trimStart(',', ':', ';', '.', '!', '?', '-', '—', ' ')
            .trim()
    }
}
