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
        sensitivity: WakeSensitivityLevel = WakeSensitivityLevel.HIGH,
        alternateKeywords: List<String> = emptyList(),
        requireGreetingPrefix: Boolean = false
    ): WakeWordMatch {
        val rawTrimmed = transcript.trim()
        if (rawTrimmed.isBlank()) {
            return WakeWordMatch(matched = false, rawTranscript = rawTrimmed)
        }

        val primary = sanitizeNickname(configuredNickname)
        val keywordsToCheck = buildList {
            if (primary.isNotBlank()) add(primary)
            alternateKeywords.forEach { alt ->
                val cleanAlt = sanitizeNickname(alt)
                if (cleanAlt.isNotBlank() && none { it.equals(cleanAlt, ignoreCase = true) }) {
                    add(cleanAlt)
                }
            }
        }
        if (keywordsToCheck.isEmpty()) {
            return WakeWordMatch(matched = false, rawTranscript = rawTrimmed)
        }

        for (keyword in keywordsToCheck) {
            val match = detectSingleKeyword(
                rawTrimmed = rawTrimmed,
                cleanNickname = keyword,
                sensitivity = sensitivity,
                requireGreetingPrefix = requireGreetingPrefix
            )
            if (match.matched) return match
        }
        return WakeWordMatch(matched = false, rawTranscript = rawTrimmed)
    }

    private fun detectSingleKeyword(
        rawTrimmed: String,
        cleanNickname: String,
        sensitivity: WakeSensitivityLevel,
        requireGreetingPrefix: Boolean
    ): WakeWordMatch {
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

        // Build candidate sequences (honoring requireGreetingPrefix when strict mode is enabled)
        val candidateSequences = linkedSetOf<List<String>>()
        if (!requireGreetingPrefix) {
            candidateSequences.add(nickTokens)
            candidateSequences.add(baseTokens)
        } else if (nickTokens.first() in greetingPrefixes) {
            candidateSequences.add(nickTokens)
        }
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

            // In HIGH/BALANCED, allow matching anywhere in the utterance (requiring greeting prefix if enabled)
            val allowMidSentence = if (sensitivity == WakeSensitivityLevel.LOW_POWER || requireGreetingPrefix) {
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

        // Brand ASR homophone fallback for "DoubtSense" (frequently transcribed by Android STT
        // as "doubt since", "doubts sense", or "dot sense") in BALANCED / HIGH modes
        if (joinedBase == "doubtsense") {
            val brandHomophones = setOf("doubtsince", "doubtssense", "dotsense")
            for (startIdx in normWords.indices) {
                val hasGreetingAtStart = normWords[startIdx] in greetingPrefixes
                if ((requireGreetingPrefix || sensitivity == WakeSensitivityLevel.BALANCED) && !hasGreetingAtStart) continue
                val bodyStart = if (hasGreetingAtStart) startIdx + 1 else startIdx
                if (bodyStart >= normWords.size) continue
                var acc = ""
                val maxSpan = minOf(normWords.size - 1, bodyStart + 1)
                for (endIdx in bodyStart..maxSpan) {
                    acc += normWords[endIdx]
                    if (acc in brandHomophones) {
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
        }

        val allowFuzzy = sensitivity == WakeSensitivityLevel.HIGH

        // Compound-word / ASR split-join & near-phonetic fallback anywhere in the utterance (BALANCED/HIGH)
        for (startIdx in normWords.indices) {
            val hasGreetingAtStart = normWords[startIdx] in greetingPrefixes
            if (requireGreetingPrefix && !hasGreetingAtStart) continue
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

    private val bareWakePhrases = setOf(
        "hello", "hi", "hey", "yo", "wake up", "wakeup", "are you there",
        "are you listening", "listen", "listen to me", "i have a doubt",
        "i have a question", "can i ask a question", "can i ask a doubt",
        "help me", "please listen"
    )

    /**
     * Converts conversational wake-only phrases spoken after a nickname (e.g. "Hey DoubtSense,
     * wake up" or "Hey DoubtSense, I have a doubt") into an empty inline query so the app opens
     * voice capture for the user's real question instead of treating "wake up" as a query.
     */
    fun stripBareWakeFiller(inlineCommand: String): String {
        val clean = inlineCommand.trim()
        if (clean.isBlank()) return ""
        val normalized = normalizeTokens(clean).joinToString(" ")
        return if (normalized in bareWakePhrases) "" else clean
    }

    /**
     * Evaluates multiple SpeechRecognizer hypotheses and returns the first matching [WakeWordMatch].
     */
    fun detectInCandidates(
        candidates: List<String>,
        configuredNickname: String,
        sensitivity: WakeSensitivityLevel = WakeSensitivityLevel.HIGH,
        alternateKeywords: List<String> = emptyList(),
        requireGreetingPrefix: Boolean = false
    ): WakeWordMatch? {
        for (candidate in candidates) {
            val match = detectWakeNickname(
                transcript = candidate,
                configuredNickname = configuredNickname,
                sensitivity = sensitivity,
                alternateKeywords = alternateKeywords,
                requireGreetingPrefix = requireGreetingPrefix
            )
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
