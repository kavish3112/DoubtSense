package com.example.util

enum class VoiceCommand(val description: String) {
    EXPORT_HISTORY("Export history"),
    CLEAR_LIST("Clear saved history list"),
    SWITCH_TO_DARK_MODE("Switch to dark mode"),
    SWITCH_TO_LIGHT_MODE("Switch to light mode"),
    SWITCH_TO_HIGH_CONTRAST("Switch to high contrast mode"),
    OPEN_LIVE_SENSE("Switch to Live Sense"),
    OPEN_ANSWERS("Switch to Answers"),
    OPEN_HISTORY("Open conversation logs"),
    OPEN_SETTINGS("Open settings"),
    STOP_LISTENING("Stop listening")
}

data class SectionQueryDirective(
    val section: VoiceTargetSection,
    val query: String
)

/**
 * Lightweight voice command recognizer allowing spoken shortcuts such as
 * "Export history", "Switch to dark mode", "Open answers", or "Open live sense".
 */
object VoiceCommandProcessor {

    fun parseCommand(transcript: String): VoiceCommand? {
        val normalized = transcript.trim().lowercase()
            .replace(Regex("[^a-z0-9\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        if (normalized.isBlank()) return null

        return when {
            normalized.contains("export history") ||
                normalized.contains("export doubts") ||
                normalized.contains("export my history") ||
                normalized.contains("download history") -> VoiceCommand.EXPORT_HISTORY

            normalized.contains("clear list") ||
                normalized.contains("clear history") ||
                normalized.contains("clear saved list") ||
                normalized.contains("delete history") -> VoiceCommand.CLEAR_LIST

            normalized.contains("switch to dark mode") ||
                normalized.contains("enable dark mode") ||
                normalized == "dark mode" -> VoiceCommand.SWITCH_TO_DARK_MODE

            normalized.contains("switch to light mode") ||
                normalized.contains("enable light mode") ||
                normalized == "light mode" -> VoiceCommand.SWITCH_TO_LIGHT_MODE

            normalized.contains("high contrast") -> VoiceCommand.SWITCH_TO_HIGH_CONTRAST

            normalized == "live sense" ||
                normalized.contains("open live sense") ||
                normalized.contains("switch to live sense") ||
                normalized.contains("go to live sense") ||
                normalized.contains("live sense mode") ||
                normalized.contains("use live sense") ||
                normalized.contains("start live sense") -> VoiceCommand.OPEN_LIVE_SENSE

            normalized == "answers" ||
                normalized == "answer" ||
                normalized == "answer engine" ||
                normalized == "answer section" ||
                normalized.contains("open answers") ||
                normalized.contains("open answer") ||
                normalized.contains("switch to answers") ||
                normalized.contains("switch to answer") ||
                normalized.contains("go to answers") ||
                normalized.contains("go to answer") ||
                normalized.contains("answer mode") ||
                normalized.contains("answers mode") ||
                normalized.contains("use answers") ||
                normalized.contains("use answer section") ||
                normalized.contains("start answers") -> VoiceCommand.OPEN_ANSWERS

            normalized == "history" ||
                normalized == "logs" ||
                normalized.contains("open history") ||
                normalized.contains("open logs") ||
                normalized.contains("show history") ||
                normalized.contains("view history") -> VoiceCommand.OPEN_HISTORY

            normalized == "settings" ||
                normalized.contains("open settings") ||
                normalized.contains("go to settings") -> VoiceCommand.OPEN_SETTINGS

            normalized.contains("stop listening") ||
                normalized.contains("turn off mic") ||
                normalized.contains("turn off microphone") ||
                normalized.contains("stop mic") ||
                normalized.contains("pause listening") -> VoiceCommand.STOP_LISTENING

            else -> null
        }
    }

    /**
     * Parses inline section + question phrases such as:
     * - "in answers why does warm air rise"
     * - "ask in answers what is entropy"
     * - "open answers and ask how does TCP work"
     * - "in live sense check this doubt"
     */
    fun parseSectionQueryDirective(transcript: String): SectionQueryDirective? {
        val trimmed = transcript.trim()
        if (trimmed.isBlank()) return null

        val answerPatterns = listOf(
            Regex("^(?:please\\s+)?(?:open|switch\\s+to|go\\s+to|use)\\s+(?:the\\s+)?answers?(?:\\s+(?:section|mode|engine))?(?:\\s+(?:and\\s+)?(?:ask|answer|search))?[,:\\s]+(.+)$", RegexOption.IGNORE_CASE),
            Regex("^(?:please\\s+)?(?:ask\\s+)?in\\s+(?:the\\s+)?answers?(?:\\s+(?:section|mode|engine))?[,:\\s]+(.+)$", RegexOption.IGNORE_CASE)
        )
        for (pattern in answerPatterns) {
            val match = pattern.matchEntire(trimmed)
            val query = match?.groupValues?.getOrNull(1)?.trim().orEmpty()
            if (query.isNotBlank()) {
                return SectionQueryDirective(VoiceTargetSection.ANSWERS, query)
            }
        }

        val liveSensePatterns = listOf(
            Regex("^(?:please\\s+)?(?:open|switch\\s+to|go\\s+to|use)\\s+live\\s+sense(?:\\s+mode)?(?:\\s+(?:and\\s+)?(?:ask|listen|check))?[,:\\s]+(.+)$", RegexOption.IGNORE_CASE),
            Regex("^(?:please\\s+)?(?:ask\\s+)?in\\s+live\\s+sense[,:\\s]+(.+)$", RegexOption.IGNORE_CASE)
        )
        for (pattern in liveSensePatterns) {
            val match = pattern.matchEntire(trimmed)
            val query = match?.groupValues?.getOrNull(1)?.trim().orEmpty()
            if (query.isNotBlank()) {
                return SectionQueryDirective(VoiceTargetSection.LIVE_SENSE, query)
            }
        }

        return null
    }
}
